package com.eclipsevault.droplet.core.torrent

import android.content.Context
import android.os.Build
import android.util.AtomicFile
import android.util.Log
import com.eclipsevault.droplet.core.AppIdentity
import com.eclipsevault.droplet.core.network.NetworkDiagnostics
import com.eclipsevault.droplet.core.storage.StorageUtils
import com.eclipsevault.droplet.core.storage.StorageTransfer
import com.eclipsevault.droplet.core.storage.StorageReport
import com.eclipsevault.droplet.core.storage.StorageCleanupFile
import com.eclipsevault.droplet.core.storage.StorageCleanupResult
import com.eclipsevault.droplet.core.storage.cleanupFiles
import com.eclipsevault.droplet.data.db.TorrentMetaEntity
import com.eclipsevault.droplet.data.repository.TorrentRepository
import com.eclipsevault.droplet.data.settings.DropletSettings
import com.eclipsevault.droplet.data.settings.EncryptionMode
import com.eclipsevault.droplet.data.settings.ProxyTypeOption
import com.eclipsevault.droplet.data.settings.SettingsRepository
import com.eclipsevault.droplet.data.settings.effectiveTransferSettings
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.libtorrent4j.AddTorrentParams
import org.libtorrent4j.Address
import org.libtorrent4j.AlertListener
import org.libtorrent4j.AnnounceEntry
import org.libtorrent4j.Entry
import org.libtorrent4j.MoveFlags
import org.libtorrent4j.PeerInfo
import org.libtorrent4j.Priority
import org.libtorrent4j.SessionManager
import org.libtorrent4j.SessionParams
import org.libtorrent4j.SettingsPack
import org.libtorrent4j.Sha1Hash
import org.libtorrent4j.Sha256Hash
import org.libtorrent4j.TcpEndpoint
import org.libtorrent4j.TorrentBuilder
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.TorrentInfo
import org.libtorrent4j.TorrentStatus
import org.libtorrent4j.Vectors
import org.libtorrent4j.alerts.AddTorrentAlert
import org.libtorrent4j.alerts.Alert
import org.libtorrent4j.alerts.AlertType
import org.libtorrent4j.alerts.ListenSucceededAlert
import org.libtorrent4j.alerts.MetadataReceivedAlert
import org.libtorrent4j.alerts.SaveResumeDataAlert
import org.libtorrent4j.alerts.StorageMovedAlert
import org.libtorrent4j.alerts.StorageMovedFailedAlert
import org.libtorrent4j.alerts.TorrentErrorAlert
import org.libtorrent4j.alerts.TorrentFinishedAlert
import org.libtorrent4j.swig.error_code
import org.libtorrent4j.swig.info_hash_t
import org.libtorrent4j.swig.libtorrent
import org.libtorrent4j.swig.int64_vector
import org.libtorrent4j.swig.int_vector
import org.libtorrent4j.swig.ip_filter
import org.libtorrent4j.swig.peer_info_vector
import org.libtorrent4j.swig.session_handle
import org.libtorrent4j.swig.settings_pack
import org.libtorrent4j.swig.torrent_flags_t
import java.io.File
import java.lang.ref.Reference
import java.net.InetAddress
import java.net.URLDecoder
import java.util.concurrent.ConcurrentHashMap

sealed interface TorrentNotificationEvent {
    data class Finished(val infoHash: String, val name: String?) : TorrentNotificationEvent
    data class Error(val infoHash: String, val name: String?, val message: String) : TorrentNotificationEvent
}

data class AddTorrentOutcome(
    val infoHash: String,
    val mergedExisting: Boolean = false,
    val mergedTrackerCount: Int = 0
)

class TorrentEngine(
    private val context: Context,
    private val repository: TorrentRepository,
    private val settingsRepository: SettingsRepository
) {
    private val engineExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e(TAG, "Unhandled TorrentEngine coroutine exception", throwable)
    }

    /**
     * All SessionManager / SWIG / TorrentHandle JNI operations are confined to this single-thread
     * dispatcher so native objects and non-owning SWIG vector elements cannot race across threads
     * or be accessed concurrently during session start/stop/reconfiguration.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val engineDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + engineDispatcher + engineExceptionHandler)

    private var sessionManager: SessionManager? = null

    @Volatile
    private var engineInitError: String? = null

    private val resumeDir: File by lazy {
        File(context.filesDir, "torrents_state").apply { runCatching { if (!exists()) mkdirs() } }
    }

    private val _torrents = MutableStateFlow<List<TorrentItemUi>>(emptyList())
    val torrents: StateFlow<List<TorrentItemUi>> = _torrents.asStateFlow()

    private val _sessionStats = MutableStateFlow(SessionStatsUi())
    val sessionStats: StateFlow<SessionStatsUi> = _sessionStats.asStateFlow()

    private val _events = MutableSharedFlow<TorrentNotificationEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<TorrentNotificationEvent> = _events.asSharedFlow()

    private val _storageMessages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val storageMessages: SharedFlow<String> = _storageMessages.asSharedFlow()
    private val _storageOperations = MutableStateFlow<Map<String, StorageOperationUi>>(emptyMap())
    val storageOperations = _storageOperations.asStateFlow()

    private fun setStorageOperation(hash: String, operation: StorageOperationUi?) {
        _storageOperations.update { if (operation == null) it - hash else it + (hash to operation) }
    }
    private data class PendingStorageMove(val exportAfterMove: Boolean, val relink: Boolean)
    private val pendingMoves = mutableMapOf<String, PendingStorageMove>()
    private val exportingTorrents = mutableSetOf<String>()

    private val _selectedHashForDetails = MutableStateFlow<String?>(null)
    private val _selectedDetails = MutableStateFlow<TorrentDetailsUi?>(null)
    val selectedDetails: StateFlow<TorrentDetailsUi?> = _selectedDetails.asStateFlow()

    private data class BencodedTorrentMeta(
        val comment: String = "",
        val createdBy: String = "",
        val creationDateMillis: Long = 0L
    )

    private val speedHistoryMap = ConcurrentHashMap<String, MutableList<SpeedSample>>()
    private val errorMessages = ConcurrentHashMap<String, String>()
    private val bencodedMetaCache = ConcurrentHashMap<String, BencodedTorrentMeta>()
    private val desiredPausedMap = ConcurrentHashMap<String, Boolean>()
    private val forceStartMap = ConcurrentHashMap<String, Boolean>()
    private val storedHashAliases = ConcurrentHashMap<String, String>()
    private val stagedMetadataHashes = ConcurrentHashMap.newKeySet<String>()

    private val _stagedMagnetPreview = MutableStateFlow<ParsedTorrentFilePreview?>(null)
    val stagedMagnetPreview: StateFlow<ParsedTorrentFilePreview?> = _stagedMagnetPreview.asStateFlow()

    @Volatile
    private var reachabilitySink: Any? = null

    @Volatile
    private var lastAppliedSettings: DropletSettings? = null

    @Volatile
    private var pausedByRuleReason: String? = null

    @Volatile
    private var enforcePauseForForcedTorrents = false
    private var sessionGeneration = 0L

    @Volatile
    private var listenPortActual: Int = 0

    @Volatile
    private var pollingJob: Job? = null

    @Volatile
    private var initialized = false

    private var ipFilterApplied = false

    @Volatile
    private var vpnBlocked = false
    private var boundVpnInterface: String? = null
    private var startInProgress = false

    private fun getOrCreateSessionManager(): SessionManager? {
        sessionManager?.let { return it }
        return try {
            SessionManager().also {
                sessionManager = it
                engineInitError = null
            }
        } catch (t: Throwable) {
            val msg = t.message?.takeIf { it.isNotBlank() } ?: t::class.java.simpleName
            engineInitError = "Torrent engine unavailable: $msg"
            Log.e(TAG, "Failed initializing libtorrent4j SessionManager", t)
            null
        }
    }

    fun isSessionRunning(): Boolean = runCatching { sessionManager?.isRunning == true }.getOrDefault(false)

    private val alertListener = object : AlertListener {
        override fun types(): IntArray? = null

        override fun alert(alert: Alert<*>) {
            try {
                when (alert.type()) {
                    AlertType.ADD_TORRENT -> {
                        val a = alert as AddTorrentAlert
                        val hash = runCatching {
                            a.handle().takeIf { it.isValid }?.let(::currentInfoHash)
                        }.getOrNull() ?: return
                        errorMessages.remove(hash)
                        scope.launch {
                            runCatching {
                                val handle = findHandle(hash) ?: return@runCatching
                                if (stagedMetadataHashes.contains(hash)) {
                                    if (handle.isValid) {
                                        injectDiscoveryTrackersIfEnabled(handle)
                                        val st = runCatching { handle.status() }.getOrNull()
                                        if (st != null && runCatching { st.hasMetadata() }.getOrDefault(false)) {
                                            publishStagedMagnetPreview(hash, handle)
                                        }
                                        keepAlive(st)
                                    }
                                    return@runCatching
                                }
                                val existing = repository.getTorrent(hash)
                                if (handle.isValid) {
                                    if (existing != null) {
                                        if (existing.sequentialDownload) {
                                            handle.setFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD)
                                        }
                                        if (existing.superSeeding) {
                                            handle.setFlags(TorrentFlags.SUPER_SEEDING)
                                        }
                                        if (lastAppliedSettings?.enablePex == false) {
                                            handle.setFlags(TorrentFlags.DISABLE_PEX)
                                        } else {
                                            handle.unsetFlags(TorrentFlags.DISABLE_PEX)
                                        }
                                        handle.setDownloadLimit(existing.downloadLimitKiB * 1024)
                                        handle.setUploadLimit(existing.uploadLimitKiB * 1024)
                                    }
                                    injectDiscoveryTrackersIfEnabled(handle)
                                    val isForced = forceStartMap[hash] ?: existing?.forceStart ?: false
                                    val userPaused = desiredPausedMap[hash] ?: existing?.isPaused ?: false
                                    if (userPaused || isRulePaused(isForced)) {
                                        pauseHandlePersistently(handle)
                                    } else {
                                        resumeHandleActive(handle, isForced)
                                    }
                                    if (handle.isValid) handle.saveResumeData()
                                }
                                pollSessionSnapshot(1)
                            }
                        }
                    }

                    AlertType.METADATA_RECEIVED -> {
                        val a = alert as MetadataReceivedAlert
                        val handle = a.handle()
                        if (handle.isValid) {
                            val hash = currentInfoHash(handle)
                            val metaName = runCatching {
                                handle.torrentFile()?.takeIf { it.isValid }?.name()
                            }.getOrNull()
                            bencodedMetaCache.remove(hash)
                            scope.launch {
                                if (stagedMetadataHashes.contains(hash)) {
                                    findHandle(hash)?.let { h ->
                                        publishStagedMagnetPreview(hash, h)
                                    }
                                    return@launch
                                }
                                if (!metaName.isNullOrBlank()) {
                                    runCatching { repository.updateName(hash, metaName) }
                                }
                                val existing = runCatching { repository.getTorrent(hash) }.getOrNull()
                                val isForced = forceStartMap[hash] ?: existing?.forceStart ?: false
                                val userPaused = desiredPausedMap[hash] ?: existing?.isPaused ?: false
                                findHandle(hash)?.let { h ->
                                    if (userPaused || isRulePaused(isForced)) {
                                        pauseHandlePersistently(h)
                                    } else if (isForced) {
                                        resumeHandleActive(h, forceStart = true)
                                    }
                                    runCatching { h.saveResumeData() }
                                }
                                pollSessionSnapshot(1)
                            }
                        }
                    }

                    AlertType.TORRENT_FINISHED -> {
                        val a = alert as TorrentFinishedAlert
                        val handle = a.handle()
                        if (handle.isValid) {
                            val hash = currentInfoHash(handle)
                            if (hash in stagedMetadataHashes) return
                            val status = handle.status()
                            val receivedDownload = isTransferCompletion(
                                status.hasMetadata(), status.isFinished, status.totalWanted(),
                                status.totalWantedDone(), status.totalPayloadDownload()
                            )
                            val name = status.name().orEmpty()
                            keepAlive(status)
                            val pauseAfterComplete = lastAppliedSettings?.keepSeedingOnComplete == false
                            scope.launch {
                                val transfer = repository.getTorrent(hash) ?: return@launch
                                if (receivedDownload &&
                                    repository.claimCompletion(hash, transfer.addedAtMillis)
                                ) {
                                    _events.emit(TorrentNotificationEvent.Finished(
                                        hash, transferAlertName(hash, name, transfer.name)
                                    ))
                                }
                                handleTorrentFinishedPostActions(hash, pauseAfterComplete)
                                pollSessionSnapshot(1)
                            }
                        }
                    }

                    AlertType.TORRENT_ERROR -> {
                        val a = alert as TorrentErrorAlert
                        val handle = a.handle()
                        if (handle.isValid) {
                            val hash = currentInfoHash(handle)
                            val name = runCatching { handle.status().name() }.getOrNull()
                            val msg = runCatching { a.error().message }.getOrNull().orEmpty()
                                .ifBlank { "Torrent I/O error" }
                            errorMessages[hash] = msg
                            if (hash !in stagedMetadataHashes) {
                                scope.launch {
                                    val transfer = repository.getTorrent(hash) ?: return@launch
                                    _events.emit(TorrentNotificationEvent.Error(
                                        hash, transferAlertName(hash, name, transfer.name), msg
                                    ))
                                }
                            }
                        }
                    }

                    AlertType.SAVE_RESUME_DATA -> {
                        val a = alert as SaveResumeDataAlert
                        val handle = a.handle()
                        if (handle.isValid) {
                            val hash = currentInfoHash(handle)
                            val bytes = runCatching { AddTorrentParams.writeResumeDataBuf(a.params()) }.getOrNull()
                            if (bytes != null) {
                                scope.launch {
                                    runCatching { if (isSessionRunning()) writeResumeData(hash, bytes) }
                                }
                            }
                        }
                    }

                    AlertType.STORAGE_MOVED -> {
                        val moved = alert as StorageMovedAlert
                        val hash = currentInfoHash(moved.handle())
                        val path = moved.storagePath()
                        scope.launch { onStorageMoved(hash, path) }
                    }

                    AlertType.STORAGE_MOVED_FAILED -> {
                        val failed = alert as StorageMovedFailedAlert
                        val hash = currentInfoHash(failed.handle())
                        val message = failed.error().message
                        scope.launch {
                            val pending = pendingMoves.remove(hash)
                            if (pending != null) {
                                setStorageOperation(hash, null)
                                reportStorageError(hash, "Could not move storage: $message")
                                if (pending.exportAfterMove) exportCompletedFiles(hash)
                            }
                        }
                    }

                    AlertType.LISTEN_SUCCEEDED -> {
                        val a = alert as ListenSucceededAlert
                        listenPortActual = a.port()
                    }

                    else -> Unit
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Error processing libtorrent alert", t)
            }
        }
    }

    private suspend fun handleTorrentFinishedPostActions(hash: String, pauseAfterComplete: Boolean) {
        val meta = runCatching { repository.getTorrent(hash) }.getOrNull()
        val handle = findHandle(hash)

        val targetPath = meta?.targetSavePath.orEmpty()
        val moveStarted = targetPath.isNotBlank() && targetPath != meta?.savePath && handle != null &&
            requestStorageMove(hash, handle, File(targetPath), exportAfterMove = true)

        val isForced = forceStartMap[hash] ?: meta?.forceStart ?: false
        if (pauseAfterComplete && !isForced) {
            desiredPausedMap[hash] = true
            runCatching { repository.updatePaused(hash, true) }
        }
        findHandle(hash)?.let { h ->
            if (pauseAfterComplete && !isForced) {
                pauseHandlePersistently(h)
            }
            runCatching { h.saveResumeData() }
        }
        if (!moveStarted) exportCompletedFiles(hash)
    }

    fun retryStorageExport(infoHash: String) {
        scope.launch { exportCompletedFiles(infoHash) }
    }

    private suspend fun exportCompletedFiles(hash: String) {
        if (!exportingTorrents.add(hash)) return
        try {
            val meta = repository.getTorrent(hash) ?: return
            if (meta.safExportTreeUri.isBlank() || meta.safExported) return
            check(hash !in pendingMoves) { "A storage move is in progress" }
            val handle = checkNotNull(findHandle(hash)) { "Torrent is unavailable" }
            check(handle.status().isFinished) { "Selected files are still downloading" }
            val info = checkNotNull(handle.torrentFile()) { "Torrent metadata is unavailable" }
            val storage = info.files()
            val root = File(meta.savePath).canonicalFile
            val selected = try {
                (0 until info.numFiles()).filter { index ->
                    !storage.padFileAt(index) && handle.filePriority(index) != Priority.IGNORE
                }.map { index -> storage.filePath(index) to storage.fileSize(index) }
            } finally {
                keepAlive(storage)
                keepAlive(info)
            }
            check(selected.isNotEmpty()) { "No selected files are available to export" }
            setStorageOperation(hash, StorageOperationUi("Exporting 0 of ${selected.size} files", 0f))
            withContext(Dispatchers.IO) {
                for ((index, file) in selected.withIndex()) {
                    val (relativePath, size) = file
                    val source = File(root, relativePath).canonicalFile
                    check(StorageUtils.isInsideDirectory(source, root) && source.isFile && source.length() == size) {
                        "Missing or incomplete file: ${File(relativePath).name}"
                    }
                    check(StorageUtils.copyFileToSafTree(context, source, relativePath, meta.safExportTreeUri)) {
                        "Could not copy ${source.name}. Check folder access and existing files."
                    }
                    val copied = index + 1
                    setStorageOperation(hash, StorageOperationUi("Exporting $copied of ${selected.size} files", copied.toFloat() / selected.size))
                }
            }
            repository.updateSafExported(hash, true)
            _storageMessages.tryEmit("Files copied to the selected folder")
            refreshDetailsSnapshot(hash)
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (error: Exception) {
            reportStorageError(hash, "Export failed: ${error.message ?: "Unknown error"}")
            refreshDetailsSnapshot(hash)
        } finally {
            if (hash !in pendingMoves) setStorageOperation(hash, null)
            exportingTorrents.remove(hash)
        }
    }

    private suspend fun reportStorageError(hash: String, message: String) {
        _storageMessages.tryEmit(message)
        val transfer = repository.getTorrent(hash) ?: return
        _events.emit(TorrentNotificationEvent.Error(hash, transferAlertName(hash, transfer.name), message))
    }

    fun start(
        settings: DropletSettings,
        vpnBlocked: Boolean = settings.vpnKillSwitch && NetworkDiagnostics.defaultVpnInterface(context) == null
    ) {
        this.vpnBlocked = vpnBlocked
        scope.launch { startInternal(settings) }
    }

    private suspend fun startInternal(storedSettings: DropletSettings) {
        val settings = storedSettings.effectiveTransferSettings()
        val vpnInterface = if (settings.vpnKillSwitch) NetworkDiagnostics.defaultVpnInterface(context) else null
        if (settings.vpnKillSwitch && vpnInterface == null) {
            vpnBlocked = true
            lastAppliedSettings = settings
            if (isSessionRunning()) stopInternal(checkpoint = false)
            _sessionStats.value = _sessionStats.value.copy(pausedByRuleReason = VPN_PAUSE_REASON)
            return
        }
        if (startInProgress) return
        vpnBlocked = false
        if (isSessionRunning() && boundVpnInterface != vpnInterface) {
            stopInternal(checkpoint = false)
        }
        boundVpnInterface = vpnInterface
        startInProgress = true
        try {
            startSession(settings)
        } finally {
            startInProgress = false
        }
    }

    private suspend fun startSession(settings: DropletSettings) {
        runCatching {
            val persisted = repository.getAllTorrents()
            if (_torrents.value.isEmpty() && persisted.isNotEmpty()) {
                _torrents.value = persisted.map { repository.toFallbackUiItem(it) }
            }
        }
        if (initialized && isSessionRunning()) {
            applySettingsInternal(settings)
            return
        }
        val sm = getOrCreateSessionManager()
        if (sm == null) {
            _sessionStats.value = SessionStatsUi(
                isRunning = false,
                downloadLimitKiB = settings.maxDownloadSpeedKiB,
                uploadLimitKiB = settings.maxUploadSpeedKiB,
                pausedByRuleReason = pausedByRuleReason,
                engineError = engineInitError
            )
            return
        }
        try {
            val sp = buildSettingsPack(settings)
            sm.removeListener(alertListener)
            sm.addListener(alertListener)
            val params = SessionParams(sp).apply {
                setPosixDiskIO()
            }
            if (vpnBlocked || (settings.vpnKillSwitch &&
                    NetworkDiagnostics.defaultVpnInterface(context) != boundVpnInterface)) return
            sm.start(params)
            sessionGeneration += 1L
            lastAppliedSettings = settings
            initialized = true
            engineInitError = null
            applyCombinedIpFilterInternal(settings)
            restorePersistedTorrentsInternal()
            startPollingLoop()
        } catch (e: Throwable) {
            val msg = e.message?.takeIf { it.isNotBlank() } ?: e::class.java.simpleName
            engineInitError = "Failed to start torrent engine: $msg"
            initialized = false
            _sessionStats.value = SessionStatsUi(
                isRunning = false,
                downloadLimitKiB = settings.maxDownloadSpeedKiB,
                uploadLimitKiB = settings.maxUploadSpeedKiB,
                pausedByRuleReason = pausedByRuleReason,
                engineError = engineInitError
            )
            Log.e(TAG, "Failed to start libtorrent4j session", e)
        }
    }

    fun stop() {
        scope.launch {
            stopInternal()
        }
    }

    private fun stopInternal(checkpoint: Boolean = true) {
        pollingJob?.cancel()
        pollingJob = null
        val sm = sessionManager
        if (sm != null && runCatching { sm.isRunning }.getOrDefault(false)) {
            runCatching {
                if (checkpoint) {
                    forEachLiveHandle(sm) { handle ->
                        runCatching {
                            val hash = currentInfoHash(handle)
                            val params = AddTorrentParams(handle.swig().get_resume_data(TorrentHandle.SAVE_INFO_DICT))
                            writeResumeData(hash, AddTorrentParams.writeResumeDataBuf(params))
                        }.onFailure { Log.w(TAG, "Unable to checkpoint torrent before shutdown", it) }
                    }
                }
                sm.removeListener(alertListener)
                sm.stop()
            }.onFailure { Log.e(TAG, "Error stopping session", it) }
        }
        initialized = false
        ipFilterApplied = false
        _sessionStats.value = SessionStatsUi(isRunning = false, engineError = engineInitError)
    }

    fun applySettings(settings: DropletSettings) {
        scope.launch {
            applySettingsInternal(settings)
        }
    }

    private suspend fun applySettingsInternal(settings: DropletSettings) {
        if (lastAppliedSettings == settings) return
        val previous = lastAppliedSettings
        lastAppliedSettings = settings
        val sm = sessionManager ?: return
        if (!runCatching { sm.isRunning }.getOrDefault(false)) return
        try {
            val sp = buildSettingsPack(settings)
            sm.applySettings(sp)
            if (previous?.enablePex != settings.enablePex) {
                forEachLiveHandle(sm) { h ->
                    if (settings.enablePex) {
                        h.unsetFlags(TorrentFlags.DISABLE_PEX)
                    } else {
                        h.setFlags(TorrentFlags.DISABLE_PEX)
                    }
                }
            }
            if (previous?.ipFilterEnabled != settings.ipFilterEnabled ||
                previous?.ipFilterFilePath != settings.ipFilterFilePath
            ) {
                applyCombinedIpFilterInternal(settings)
            }
        } catch (e: Throwable) {
            Log.e(TAG, "Error applying settings", e)
        }
    }

    private fun isRulePaused(forceStart: Boolean = false): Boolean =
        vpnBlocked || (pausedByRuleReason != null && (!forceStart || enforcePauseForForcedTorrents))

    fun setRulePauseReason(reason: String?, enforceForForcedTorrents: Boolean = false) {
        if (pausedByRuleReason == reason && enforcePauseForForcedTorrents == enforceForForcedTorrents) return
        enforcePauseForForcedTorrents = enforceForForcedTorrents
        pausedByRuleReason = reason
        scope.launch {
            val sm = sessionManager
            if (sm != null && isSessionRunning()) {
                runCatching {
                    val persisted = repository.getAllTorrents().associateBy { it.infoHash }
                    forEachLiveHandle(sm) { h ->
                        val hash = runCatching { currentInfoHash(h) }.getOrNull() ?: return@forEachLiveHandle
                        val meta = persisted[hash]
                        val isForced = forceStartMap[hash] ?: meta?.forceStart ?: false
                        val userPaused = desiredPausedMap[hash] ?: meta?.isPaused ?: false
                        if (isRulePaused(isForced) || userPaused) {
                            pauseHandlePersistently(h)
                        } else {
                            if (runCatching { sm.isPaused }.getOrDefault(false)) {
                                runCatching { sm.resume() }
                            }
                            resumeHandleActive(h, isForced)
                        }
                    }
                    pollSessionSnapshot(1)
                }
            } else {
                _sessionStats.value = _sessionStats.value.copy(pausedByRuleReason = reason)
            }
        }
    }

    fun watchTorrentDetails(infoHash: String?) {
        _selectedHashForDetails.value = infoHash
        if (infoHash == null) {
            _selectedDetails.value = null
        } else {
            scope.launch { refreshDetailsSnapshot(infoHash) }
        }
    }

    fun stopWatchingTorrentDetails(infoHash: String) {
        if (_selectedHashForDetails.value == infoHash) {
            _selectedHashForDetails.value = null
            _selectedDetails.value = null
        }
    }

    suspend fun addMagnet(
        magnetUri: String,
        saveDir: File,
        sequential: Boolean,
        startImmediately: Boolean,
        customName: String? = null,
        category: String = "",
        skipHashCheck: Boolean = false,
        safExportTreeUri: String = "",
        finalTargetDir: File? = null
    ): Result<AddTorrentOutcome> = withContext(engineDispatcher) {
        runCatching {
            if (!saveDir.exists()) saveDir.mkdirs()
            val inputHash = extractHashFromMagnet(magnetUri)
                ?: throw IllegalArgumentException("Magnet URI missing valid btih/btmh infohash")
            val hashHex = storedHashAliases[inputHash] ?: findHandle(inputHash)?.let(::currentInfoHash) ?: inputHash

            val existingHandle = findHandle(hashHex)
            val existingMeta = repository.getTorrent(hashHex)
            if ((existingHandle != null || existingMeta != null) && !stagedMetadataHashes.contains(hashHex)) {
                val incomingTrackers = extractTrackersFromMagnet(magnetUri)
                var mergedCount = 0
                if (existingHandle != null && existingHandle.isValid) {
                    val currentUrls = readTrackersSafe(existingHandle).mapTo(HashSet()) { it.url }
                    incomingTrackers.forEach { tr ->
                        if (!currentUrls.contains(tr)) {
                            existingHandle.addTracker(AnnounceEntry(tr))
                            mergedCount++
                        }
                    }
                    if (mergedCount > 0) existingHandle.forceReannounce()
                }
                return@runCatching AddTorrentOutcome(
                    infoHash = existingHandle?.let(::currentInfoHash) ?: hashHex,
                    mergedExisting = true,
                    mergedTrackerCount = mergedCount
                )
            }

            val dnParam = extractDisplayNameFromMagnet(magnetUri)
            val displayName = customName?.takeIf { it.isNotBlank() } ?: dnParam ?: hashHex
            val shouldPause = !startImmediately || isRulePaused()
            desiredPausedMap[hashHex] = !startImmediately
            forceStartMap[hashHex] = false

            val effectiveSaveDir = resolveInitialSaveDirectory(saveDir, finalTargetDir)
            val resolvedFinalTarget = if (finalTargetDir != null && finalTargetDir.absolutePath != effectiveSaveDir.absolutePath) {
                finalTargetDir.absolutePath
            } else ""

            repository.saveTorrent(
                TorrentMetaEntity(
                    infoHash = hashHex,
                    name = displayName,
                    savePath = effectiveSaveDir.absolutePath,
                    magnetOrSourceUri = magnetUri,
                    addedAtMillis = System.currentTimeMillis(),
                    isPaused = !startImmediately,
                    sequentialDownload = sequential,
                    firstLastPiecePriority = false,
                    stateName = if (shouldPause) TorrentState.PAUSED.name else TorrentState.METADATA.name,
                    category = category,
                    targetSavePath = resolvedFinalTarget,
                    safExportTreeUri = safExportTreeUri
                )
            )
            if (!isSessionRunning()) {
                startInternal(settingsRepository.settingsFlow.first())
            }
            val sm = getOrCreateSessionManager()
                ?: error(engineInitError ?: "Torrent engine not initialized")
            if (!isSessionRunning()) {
                error(if (vpnBlocked) VPN_PAUSE_REASON else engineInitError ?: "Torrent engine not running")
            }

            val disablePex = lastAppliedSettings?.enablePex == false
            val params = AddTorrentParams.parseMagnetUri(magnetUri)
            registerStoredHash(params.infoHashes.swig(), hashHex)
            params.savePath = effectiveSaveDir.absolutePath
            params.flags = applyPausedFlagsToParams(
                baseFlags = params.flags,
                sequential = sequential,
                disablePex = disablePex,
                shouldPause = shouldPause,
                skipHashCheck = skipHashCheck
            )
            val swigSession = sm.swig()
            if (swigSession != null) {
                if (!shouldPause && runCatching { sm.isPaused }.getOrDefault(false)) {
                    runCatching { sm.resume() }
                }
                swigSession.async_add_torrent(params.swig())
            } else {
                val fallbackFlags = applyPausedFlagsToParams(
                    baseFlags = torrent_flags_t(),
                    sequential = sequential,
                    disablePex = disablePex,
                    shouldPause = shouldPause,
                    skipHashCheck = skipHashCheck
                )
                sm.download(magnetUri, effectiveSaveDir, fallbackFlags)
            }
            keepAlive(params)

            delay(150)
            findHandle(hashHex)?.let { h ->
                injectDiscoveryTrackersIfEnabled(h)
                if (shouldPause) pauseHandlePersistently(h) else resumeHandleActive(h)
                runCatching { h.saveResumeData() }
            }
            pollSessionSnapshot(1)
            AddTorrentOutcome(infoHash = hashHex, mergedExisting = false)
        }
    }

    suspend fun stageMagnetForFileSelection(
        magnetUri: String,
        saveDir: File
    ): Result<String> = withContext(engineDispatcher) {
        runCatching {
            if (!saveDir.exists()) saveDir.mkdirs()
            val inputHash = extractHashFromMagnet(magnetUri)
                ?: throw IllegalArgumentException("Magnet URI missing valid btih/btmh infohash")
            val hashHex = storedHashAliases[inputHash] ?: findHandle(inputHash)?.let(::currentInfoHash) ?: inputHash
            if (!isSessionRunning()) {
                startInternal(settingsRepository.settingsFlow.first())
            }
            val sm = getOrCreateSessionManager()
                ?: error(engineInitError ?: "Torrent engine not initialized")
            if (!isSessionRunning()) {
                error(if (vpnBlocked) VPN_PAUSE_REASON else engineInitError ?: "Torrent engine not running")
            }

            val existingHandle = findHandle(hashHex)
            if (existingHandle != null && !stagedMetadataHashes.contains(hashHex)) {
                val incomingTrackers = extractTrackersFromMagnet(magnetUri)
                val currentUrls = readTrackersSafe(existingHandle).mapTo(HashSet()) { it.url }
                var added = 0
                incomingTrackers.forEach { tr ->
                    if (!currentUrls.contains(tr)) {
                        existingHandle.addTracker(AnnounceEntry(tr))
                        added++
                    }
                }
                if (added > 0) existingHandle.forceReannounce()
                error("Already in queue ($added new trackers merged)")
            }

            stagedMetadataHashes.add(hashHex)
            if (_stagedMagnetPreview.value?.infoHash == hashHex) {
                _stagedMagnetPreview.value = null
            }

            if (existingHandle != null) {
                val st = runCatching { existingHandle.status() }.getOrNull()
                if (st != null && runCatching { st.hasMetadata() }.getOrDefault(false)) {
                    publishStagedMagnetPreview(hashHex, existingHandle, magnetUri)
                }
                keepAlive(st)
                return@runCatching hashHex
            }

            val disablePex = lastAppliedSettings?.enablePex == false
            val params = AddTorrentParams.parseMagnetUri(magnetUri)
            registerStoredHash(params.infoHashes.swig(), hashHex)
            params.savePath = saveDir.absolutePath
            var flags = params.flags
                .or_(TorrentFlags.DEFAULT_DONT_DOWNLOAD)
                .and_(TorrentFlags.PAUSED.inv())
                .or_(TorrentFlags.AUTO_MANAGED)
            flags = if (disablePex) flags.or_(TorrentFlags.DISABLE_PEX) else flags.and_(TorrentFlags.DISABLE_PEX.inv())
            params.flags = flags

            if (runCatching { sm.isPaused }.getOrDefault(false)) {
                runCatching { sm.resume() }
            }
            val swigSession = sm.swig()
            if (swigSession != null) {
                swigSession.async_add_torrent(params.swig())
            } else {
                sm.download(magnetUri, saveDir, flags)
            }
            keepAlive(params)

            delay(150)
            findHandle(hashHex)?.let { h ->
                injectDiscoveryTrackersIfEnabled(h)
                val st = runCatching { h.status() }.getOrNull()
                if (st != null && runCatching { st.hasMetadata() }.getOrDefault(false)) {
                    publishStagedMagnetPreview(hashHex, h, magnetUri)
                }
                keepAlive(st)
            }
            hashHex
        }
    }

    suspend fun finalizeStagedMagnetSelection(
        infoHash: String,
        magnetUri: String,
        saveDir: File,
        selectedFileIndices: Set<Int>,
        sequential: Boolean,
        startImmediately: Boolean,
        customName: String? = null,
        category: String = "",
        skipHashCheck: Boolean = false,
        safExportTreeUri: String = ""
    ): Result<String> = withContext(engineDispatcher) {
        runCatching {
            if (!saveDir.exists()) saveDir.mkdirs()
            stagedMetadataHashes.remove(infoHash)
            if (_stagedMagnetPreview.value?.infoHash == infoHash) {
                _stagedMagnetPreview.value = null
            }
            val handle = findHandle(infoHash)
            if (handle == null || !handle.isValid) {
                return@runCatching addMagnet(
                    magnetUri = magnetUri,
                    saveDir = saveDir,
                    sequential = sequential,
                    startImmediately = startImmediately,
                    customName = customName,
                    category = category,
                    skipHashCheck = skipHashCheck,
                    safExportTreeUri = safExportTreeUri
                ).getOrThrow().infoHash
            }

            val ti = runCatching { handle.torrentFile() }.getOrNull()
            val resolvedName = customName?.takeIf { it.isNotBlank() }
                ?: runCatching { ti?.takeIf { it.isValid }?.name() }.getOrNull()?.takeIf { it.isNotBlank() }
                ?: extractDisplayNameFromMagnet(magnetUri)
                ?: infoHash
            var selectedTotalBytes = 0L
            try {
                if (ti != null && runCatching { ti.isValid }.getOrDefault(false)) {
                    val fs = runCatching { ti.files() }.getOrNull()
                    val numFiles = runCatching { ti.numFiles() }.getOrDefault(0).coerceAtLeast(0)
                    for (idx in 0 until numFiles) {
                        val isSelected = selectedFileIndices.contains(idx)
                        handle.filePriority(idx, if (isSelected) Priority.DEFAULT else Priority.IGNORE)
                        if (isSelected && fs != null && runCatching { fs.isValid }.getOrDefault(false)) {
                            selectedTotalBytes += runCatching { fs.fileSize(idx) }.getOrDefault(0L).coerceAtLeast(0L)
                        }
                    }
                    keepAlive(fs)
                }
            } finally {
                keepAlive(ti)
            }

            if (sequential) {
                handle.setFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD)
            } else {
                handle.unsetFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD)
            }
            if (skipHashCheck) {
                handle.setFlags(TorrentFlags.SEED_MODE)
            }
            if (lastAppliedSettings?.enablePex == false) {
                handle.setFlags(TorrentFlags.DISABLE_PEX)
            } else {
                handle.unsetFlags(TorrentFlags.DISABLE_PEX)
            }

            val shouldPause = !startImmediately || isRulePaused()
            desiredPausedMap[infoHash] = !startImmediately
            forceStartMap[infoHash] = false

            repository.saveTorrent(
                TorrentMetaEntity(
                    infoHash = infoHash,
                    name = resolvedName,
                    savePath = saveDir.absolutePath,
                    magnetOrSourceUri = magnetUri,
                    addedAtMillis = System.currentTimeMillis(),
                    isPaused = !startImmediately,
                    sequentialDownload = sequential,
                    firstLastPiecePriority = false,
                    totalSizeBytes = selectedTotalBytes,
                    stateName = if (shouldPause) TorrentState.PAUSED.name else TorrentState.DOWNLOADING.name,
                    category = category,
                    safExportTreeUri = safExportTreeUri
                )
            )

            if (shouldPause) {
                pauseHandlePersistently(handle)
            } else {
                sessionManager?.takeIf { runCatching { it.isRunning && it.isPaused }.getOrDefault(false) }?.let {
                    runCatching { it.resume() }
                }
                resumeHandleActive(handle)
            }
            runCatching { handle.saveResumeData() }
            pollSessionSnapshot(1)
            infoHash
        }
    }

    suspend fun promoteStagedMagnetToNormal(
        infoHash: String,
        magnetUri: String,
        saveDir: File,
        sequential: Boolean,
        startImmediately: Boolean,
        customName: String? = null,
        category: String = ""
    ): Result<AddTorrentOutcome> = withContext(engineDispatcher) {
        stagedMetadataHashes.remove(infoHash)
        if (_stagedMagnetPreview.value?.infoHash == infoHash) {
            _stagedMagnetPreview.value = null
        }
        val sm = sessionManager
        val handle = findHandle(infoHash)
        if (sm != null && handle != null && handle.isValid) {
            runCatching { sm.remove(handle) }
            delay(100)
        }
        addMagnet(
            magnetUri = magnetUri,
            saveDir = saveDir,
            sequential = sequential,
            startImmediately = startImmediately,
            customName = customName,
            category = category
        )
    }

    fun cancelStagedMagnet(infoHash: String) {
        stagedMetadataHashes.remove(infoHash)
        if (_stagedMagnetPreview.value?.infoHash == infoHash) {
            _stagedMagnetPreview.value = null
        }
        scope.launch {
            val sm = sessionManager
            val handle = findHandle(infoHash)
            if (sm != null && handle != null && handle.isValid) {
                runCatching { sm.remove(handle) }
            }
        }
    }

    private fun publishStagedMagnetPreview(
        hash: String,
        handle: TorrentHandle,
        fallbackMagnet: String = ""
    ) {
        if (!stagedMetadataHashes.contains(hash)) return
        if (_stagedMagnetPreview.value?.infoHash == hash) return
        val ti = runCatching { handle.torrentFile() }.getOrNull() ?: return
        try {
            if (!runCatching { ti.isValid }.getOrDefault(false)) return
            val files = readFilesSafe(handle, ti)
            if (files.isEmpty()) return
            val totalSize = runCatching { ti.totalSize() }.getOrDefault(files.sumOf { it.sizeBytes })
            val name = runCatching { ti.name() }.getOrNull()?.takeIf { it.isNotBlank() } ?: hash
            val pieceLen = runCatching { ti.pieceLength() }.getOrDefault(0)
            val magnet = runCatching { handle.makeMagnetUri() }.getOrNull()?.takeIf { it.isNotBlank() } ?: fallbackMagnet
            pauseHandlePersistently(handle)
            _stagedMagnetPreview.value = ParsedTorrentFilePreview(
                name = name,
                infoHash = hash,
                totalSizeBytes = totalSize,
                comment = "",
                creator = "",
                pieceSizeBytes = pieceLen,
                files = files,
                rawBytes = ByteArray(0),
                isStagedMagnet = true,
                magnetUri = magnet
            )
        } finally {
            keepAlive(ti)
        }
    }

    fun parseTorrentBytes(bytes: ByteArray): Result<ParsedTorrentFilePreview> = runCatching {
        val ti = TorrentInfo.bdecode(bytes)
        val bencodedMeta = extractBencodedMetaSafe(bytes)
        val fs = ti.files()
        val files = try {
            (0 until fs.numFiles()).map { idx ->
                val path = fs.filePath(idx)
                TorrentFileItem(
                    index = idx,
                    path = path,
                    name = fs.fileName(idx),
                    sizeBytes = fs.fileSize(idx),
                    downloadedBytes = 0L,
                    priority = FilePriorityLevel.NORMAL
                )
            }
        } finally {
            keepAlive(fs)
            keepAlive(ti)
        }
        ParsedTorrentFilePreview(
            name = ti.name(),
            infoHash = resolveInfoHash(ti.infoHashes().swig()),
            totalSizeBytes = ti.totalSize(),
            comment = bencodedMeta.comment,
            creator = bencodedMeta.createdBy,
            pieceSizeBytes = ti.pieceLength(),
            files = files,
            rawBytes = bytes
        )
    }

    suspend fun addTorrentBytes(
        bytes: ByteArray,
        saveDir: File,
        selectedFileIndices: Set<Int>?,
        sequential: Boolean,
        startImmediately: Boolean,
        category: String = "",
        skipHashCheck: Boolean = false,
        safExportTreeUri: String = "",
        finalTargetDir: File? = null,
        filePriorityValues: List<Int> = emptyList()
    ): Result<AddTorrentOutcome> = withContext(engineDispatcher) {
        runCatching {
            if (!saveDir.exists()) saveDir.mkdirs()
            val ti = TorrentInfo.bdecode(bytes)
            val hashes = ti.infoHashes().swig()
            val hashHex = resolveInfoHash(hashes)
            val existingHandle = findHandle(hashHex)
                ?: if (hashes.has_v2()) findHandle(Sha256Hash(hashes.getV2()).toHex()) else null
            val existingMeta = repository.getTorrent(hashHex)
            if (existingHandle != null || existingMeta != null) {
                var mergedCount = 0
                if (existingHandle != null && existingHandle.isValid) {
                    val existingTrackers = readTrackersSafe(existingHandle).mapTo(HashSet()) { it.url }
                    val incomingTrackers = extractTrackersFromBencodedBytes(bytes)
                    incomingTrackers.forEach { tr ->
                        if (!existingTrackers.contains(tr)) {
                            existingHandle.addTracker(AnnounceEntry(tr))
                            mergedCount++
                        }
                    }
                    if (mergedCount > 0) existingHandle.forceReannounce()
                }
                keepAlive(ti)
                return@runCatching AddTorrentOutcome(
                    infoHash = existingHandle?.let(::currentInfoHash) ?: hashHex,
                    mergedExisting = true,
                    mergedTrackerCount = mergedCount
                )
            }

            val shouldPause = !startImmediately || isRulePaused()
            desiredPausedMap[hashHex] = !startImmediately
            forceStartMap[hashHex] = false

            if (lastAppliedSettings?.keepTorrentFiles != false) {
                File(resumeDir, "$hashHex.torrent").writeBytes(bytes)
            }

            val numFiles = ti.numFiles()
            val priorities = when {
                filePriorityValues.size == numFiles && filePriorityValues.all { it in 0..7 } ->
                    Array(numFiles) { idx -> Priority.fromSwig(filePriorityValues[idx]) }
                selectedFileIndices != null -> Array(numFiles) { idx ->
                    if (selectedFileIndices.contains(idx)) Priority.DEFAULT else Priority.IGNORE
                }
                else -> null
            }

            val effectiveSaveDir = resolveInitialSaveDirectory(saveDir, finalTargetDir)
            val resolvedFinalTarget = if (finalTargetDir != null && finalTargetDir.absolutePath != effectiveSaveDir.absolutePath) {
                finalTargetDir.absolutePath
            } else ""

            repository.saveTorrent(
                TorrentMetaEntity(
                    infoHash = hashHex,
                    name = ti.name(),
                    savePath = effectiveSaveDir.absolutePath,
                    magnetOrSourceUri = "",
                    addedAtMillis = System.currentTimeMillis(),
                    isPaused = !startImmediately,
                    sequentialDownload = sequential,
                    firstLastPiecePriority = false,
                    totalSizeBytes = ti.totalSize(),
                    stateName = if (shouldPause) TorrentState.PAUSED.name else TorrentState.CHECKING.name,
                    category = category,
                    targetSavePath = resolvedFinalTarget,
                    safExportTreeUri = safExportTreeUri
                )
            )

            if (!isSessionRunning()) {
                startInternal(settingsRepository.settingsFlow.first())
            }
            val sm = getOrCreateSessionManager()
                ?: error(engineInitError ?: "Torrent engine not initialized")
            if (!isSessionRunning()) {
                error(if (vpnBlocked) VPN_PAUSE_REASON else engineInitError ?: "Torrent engine not running")
            }

            val disablePex = lastAppliedSettings?.enablePex == false
            val params = AddTorrentParams().apply {
                torrentInfo = ti
                savePath = effectiveSaveDir.absolutePath
                if (priorities != null) {
                    filePriorities(priorities)
                }
                flags = applyPausedFlagsToParams(
                    baseFlags = flags,
                    sequential = sequential,
                    disablePex = disablePex,
                    shouldPause = shouldPause,
                    skipHashCheck = skipHashCheck
                )
            }
            val swigSession = sm.swig()
            if (swigSession != null) {
                if (!shouldPause && runCatching { sm.isPaused }.getOrDefault(false)) {
                    runCatching { sm.resume() }
                }
                swigSession.async_add_torrent(params.swig())
            } else {
                val fallbackFlags = applyPausedFlagsToParams(
                    baseFlags = torrent_flags_t(),
                    sequential = sequential,
                    disablePex = disablePex,
                    shouldPause = shouldPause,
                    skipHashCheck = skipHashCheck
                )
                sm.download(ti, effectiveSaveDir, null, priorities, null, fallbackFlags)
            }
            keepAlive(params)
            keepAlive(ti)

            delay(150)
            findHandle(hashHex)?.let { h ->
                injectDiscoveryTrackersIfEnabled(h)
                if (shouldPause) pauseHandlePersistently(h) else resumeHandleActive(h)
                runCatching { h.saveResumeData() }
            }
            pollSessionSnapshot(1)
            AddTorrentOutcome(infoHash = hashHex, mergedExisting = false)
        }
    }

    suspend fun createTorrent(request: CreateTorrentRequest): Result<File> = runCatching {
        val bytes = withContext(Dispatchers.IO) {
            val builder = TorrentBuilder()
                .path(request.sourceDirOrFile)
                .setPrivate(request.isPrivate)
                .creator("${AppIdentity.APP_NAME} ${AppIdentity.VERSION_NAME}")
            if (request.pieceSizeBytes > 0) {
                builder.pieceSize(request.pieceSizeBytes)
            }
            if (request.comment.isNotBlank()) {
                builder.comment(request.comment)
            }
            request.trackers.forEachIndexed { idx, tracker ->
                val clean = tracker.trim()
                if (clean.isNotEmpty()) builder.addTracker(clean, idx)
            }
            request.webSeeds.forEach { seed ->
                val clean = seed.trim()
                if (clean.isNotEmpty()) builder.addUrlSeed(clean)
            }
            val result = builder.generate()
            val generated = result.entry().bencode()
            request.outputTorrentFile.parentFile?.mkdirs()
            request.outputTorrentFile.writeBytes(generated)
            generated
        }

        if (request.seedAfterCreate) {
            val saveParent = request.sourceDirOrFile.parentFile ?: context.filesDir
            addTorrentBytes(
                bytes = bytes,
                saveDir = saveParent,
                selectedFileIndices = null,
                sequential = false,
                startImmediately = true
            )
        }
        request.outputTorrentFile
    }

    fun pauseTorrent(infoHash: String) { pauseTorrentJob(infoHash) }

    private fun pauseTorrentJob(infoHash: String): kotlinx.coroutines.Job {
        desiredPausedMap[infoHash] = true
        forceStartMap[infoHash] = false
        return scope.launch {
            repository.updatePaused(infoHash, true)
            repository.updateForceStart(infoHash, false)
            findHandle(infoHash)?.let { h ->
                pauseHandlePersistently(h)
                runCatching { h.saveResumeData() }
            }
            pollSessionSnapshot(1)
        }
    }

    fun resumeTorrent(infoHash: String) { resumeTorrentJob(infoHash) }

    private fun resumeTorrentJob(infoHash: String): kotlinx.coroutines.Job {
        desiredPausedMap[infoHash] = false
        return scope.launch {
            repository.updatePaused(infoHash, false)
            val isForced = forceStartMap[infoHash] ?: repository.getTorrent(infoHash)?.forceStart ?: false
            if (!isRulePaused(isForced)) {
                sessionManager?.takeIf { runCatching { it.isRunning && it.isPaused }.getOrDefault(false) }?.let {
                    runCatching { it.resume() }
                }
                findHandle(infoHash)?.let { h ->
                    resumeHandleActive(h, isForced)
                    runCatching { h.saveResumeData() }
                }
            }
            pollSessionSnapshot(1)
        }
    }

    fun setForceStart(infoHash: String, forceStart: Boolean) {
        forceStartMap[infoHash] = forceStart
        if (forceStart) {
            desiredPausedMap[infoHash] = false
        }
        scope.launch {
            repository.updateForceStart(infoHash, forceStart)
            if (forceStart) repository.updatePaused(infoHash, false)
            if (forceStart && !isRulePaused(forceStart)) {
                sessionManager?.takeIf { runCatching { it.isRunning && it.isPaused }.getOrDefault(false) }?.let {
                    runCatching { it.resume() }
                }
            }
            findHandle(infoHash)?.let { h ->
                val userPaused = desiredPausedMap[infoHash] ?: repository.getTorrent(infoHash)?.isPaused ?: false
                if (userPaused || isRulePaused(forceStart)) {
                    pauseHandlePersistently(h)
                } else {
                    resumeHandleActive(h, forceStart)
                }
                runCatching { h.saveResumeData() }
            }
            pollSessionSnapshot(1)
        }
    }

    fun setSuperSeeding(infoHash: String, enabled: Boolean) {
        scope.launch {
            repository.updateSuperSeeding(infoHash, enabled)
            findHandle(infoHash)?.let { h ->
                if (enabled) h.setFlags(TorrentFlags.SUPER_SEEDING)
                else h.unsetFlags(TorrentFlags.SUPER_SEEDING)
                runCatching { h.saveResumeData() }
            }
            pollSessionSnapshot(1)
        }
    }

    fun assignCategory(infoHash: String, category: String) {
        scope.launch {
            repository.updateCategory(infoHash, category)
            pollSessionSnapshot(1)
        }
    }

    fun queueTop(infoHash: String) {
        scope.launch {
            findHandle(infoHash)?.let { runCatching { it.queuePositionTop() } }
            pollSessionSnapshot(1)
        }
    }

    fun queueUp(infoHash: String) {
        scope.launch {
            findHandle(infoHash)?.let { runCatching { it.queuePositionUp() } }
            pollSessionSnapshot(1)
        }
    }

    fun queueDown(infoHash: String) {
        scope.launch {
            findHandle(infoHash)?.let { runCatching { it.queuePositionDown() } }
            pollSessionSnapshot(1)
        }
    }

    fun queueBottom(infoHash: String) {
        scope.launch {
            findHandle(infoHash)?.let { runCatching { it.queuePositionBottom() } }
            pollSessionSnapshot(1)
        }
    }

    fun moveTorrentStorage(infoHash: String, newDir: File, relink: Boolean = false) {
        scope.launch {
            val handle = findHandle(infoHash)
            if (handle == null) {
                reportStorageError(infoHash, "Cannot move storage while the torrent is unavailable")
                return@launch
            }
            requestStorageMove(
                infoHash, handle, newDir, exportAfterMove = false,
                flags = if (relink) MoveFlags.RESET_SAVE_PATH else MoveFlags.FAIL_IF_EXIST
            )
        }
    }

    private suspend fun requestStorageMove(
        infoHash: String,
        handle: TorrentHandle,
        newDir: File,
        exportAfterMove: Boolean,
        flags: MoveFlags = MoveFlags.FAIL_IF_EXIST
    ): Boolean {
        if (pendingMoves.containsKey(infoHash) || exportingTorrents.contains(infoHash)) {
            if (!exportAfterMove) _storageMessages.tryEmit("A storage operation is already in progress")
            return false
        }
        return runCatching {
            val destination = newDir.canonicalFile
            val currentPath = repository.getTorrent(infoHash)?.savePath
            if (currentPath != null && File(currentPath).canonicalFile == destination) {
                _storageMessages.tryEmit("Files are already in this folder")
                return false
            }
            check((destination.isDirectory || destination.mkdirs()) && destination.canWrite()) {
                "Destination folder is unavailable or unwritable"
            }
            if (flags == MoveFlags.RESET_SAVE_PATH) {
                val info = checkNotNull(handle.torrentFile()) { "Torrent metadata is unavailable" }
                val files = info.files()
                try {
                    check((0 until info.numFiles()).any { index ->
                        if (files.padFileAt(index)) return@any false
                        val file = File(destination, files.filePath(index)).canonicalFile
                        StorageUtils.isInsideDirectory(file, destination) && file.isFile
                    }) { "No matching torrent files found in this folder" }
                } finally {
                    keepAlive(files)
                    keepAlive(info)
                }
            }
            pendingMoves[infoHash] = PendingStorageMove(exportAfterMove, flags == MoveFlags.RESET_SAVE_PATH)
            setStorageOperation(infoHash, StorageOperationUi(
                if (flags == MoveFlags.RESET_SAVE_PATH) "Relinking files" else "Moving files"
            ))
            handle.moveStorage(destination.absolutePath, flags)
            _storageMessages.tryEmit(
                if (flags == MoveFlags.RESET_SAVE_PATH) "Relinking and verifying files"
                else "Moving files to ${destination.name}"
            )
        }.onFailure { error ->
            pendingMoves.remove(infoHash)
            setStorageOperation(infoHash, null)
            reportStorageError(infoHash, "Could not move storage: ${error.message}")
        }.isSuccess
    }

    private suspend fun onStorageMoved(infoHash: String, path: String) {
        val move = pendingMoves.remove(infoHash) ?: return
        setStorageOperation(infoHash, null)
        repository.completeStorageMove(infoHash, path)
        findHandle(infoHash)?.let { handle ->
            runCatching {
                if (move.relink) handle.forceRecheck()
                handle.saveResumeData(TorrentHandle.SAVE_INFO_DICT)
            }
        }
        _storageMessages.tryEmit(if (move.relink) "Folder relinked. Verifying files." else "Storage moved to ${File(path).name}")
        pollSessionSnapshot(1)
        if (move.exportAfterMove) exportCompletedFiles(infoHash)
    }

    fun renameTorrentFile(infoHash: String, fileIndex: Int, newRelativePath: String) {
        val clean = newRelativePath.trim().trimStart('/')
        if (clean.isEmpty()) return
        scope.launch {
            findHandle(infoHash)?.let { h ->
                runCatching { h.renameFile(fileIndex, clean) }
                bencodedMetaCache.remove(infoHash)
                runCatching { h.saveResumeData() }
                refreshDetailsSnapshot(infoHash)
            }
        }
    }

    fun setTorrentSeedLimits(infoHash: String, ratio: Float, timeMinutes: Int) {
        scope.launch {
            repository.updateSeedLimits(infoHash, ratio, timeMinutes)
        }
    }

    fun pauseAll() { pauseAllJob() }

    private fun pauseAllJob(): kotlinx.coroutines.Job {
        return scope.launch {
            runCatching {
                val all = repository.getAllTorrents()
                all.forEach {
                    desiredPausedMap[it.infoHash] = true
                    forceStartMap[it.infoHash] = false
                    repository.updatePaused(it.infoHash, true)
                    repository.updateForceStart(it.infoHash, false)
                }
                val sm = sessionManager
                if (sm != null && isSessionRunning()) {
                    forEachLiveHandle(sm) { h ->
                        pauseHandlePersistently(h)
                        runCatching { h.saveResumeData() }
                    }
                }
                pollSessionSnapshot(1)
            }
        }
    }

    fun resumeAll() { resumeAllJob() }

    private fun resumeAllJob(): kotlinx.coroutines.Job {
        return scope.launch {
            runCatching {
                val all = repository.getAllTorrents()
                all.forEach {
                    desiredPausedMap[it.infoHash] = false
                    repository.updatePaused(it.infoHash, false)
                }
                val sm = sessionManager
                if (!vpnBlocked && pausedByRuleReason == null && sm != null && isSessionRunning()) {
                    if (runCatching { sm.isPaused }.getOrDefault(false)) {
                        runCatching { sm.resume() }
                    }
                    forEachLiveHandle(sm) { h ->
                        val hash = runCatching { currentInfoHash(h) }.getOrNull()
                        val forced = hash?.let { forceStartMap[it] } ?: false
                        resumeHandleActive(h, forced)
                        runCatching { h.saveResumeData() }
                    }
                }
                pollSessionSnapshot(1)
            }
        }
    }

    internal fun applyWidgetTransferAction(infoHash: String?, resume: Boolean): kotlinx.coroutines.Job = when {
        infoHash == null && resume -> resumeAllJob()
        infoHash == null -> pauseAllJob()
        resume -> resumeTorrentJob(infoHash)
        else -> pauseTorrentJob(infoHash)
    }

    fun removeTorrent(infoHash: String, deleteFiles: Boolean) {
        scope.launch {
            removeTorrentInternal(infoHash, deleteFiles)
            pollSessionSnapshot(1)
        }
    }

    private suspend fun removeTorrentInternal(infoHash: String, deleteFiles: Boolean) {
        desiredPausedMap.remove(infoHash)
        forceStartMap.remove(infoHash)
        val sm = sessionManager
        val handle = findHandle(infoHash)
        storedHashAliases.entries.removeAll { it.value == infoHash }
        pendingMoves.remove(infoHash)
        setStorageOperation(infoHash, null)
        if (sm != null && handle != null && handle.isValid) {
            runCatching {
                if (deleteFiles) {
                    sm.remove(handle, session_handle.delete_files)
                } else {
                    sm.remove(handle)
                }
            }
        }
        File(resumeDir, "$infoHash.torrent").delete()
        File(resumeDir, "$infoHash.resume").delete()
        speedHistoryMap.remove(infoHash)
        errorMessages.remove(infoHash)
        bencodedMetaCache.remove(infoHash)
        runCatching { repository.deleteTorrent(infoHash) }
    }

    fun retryTransfer(infoHash: String) {
        scope.launch {
            val handle = findHandle(infoHash)
            if (handle == null) {
                reportStorageError(infoHash, if (vpnBlocked) VPN_PAUSE_REASON else "Torrent engine is unavailable")
                return@launch
            }
            runCatching {
                val path = repository.getTorrent(infoHash)?.savePath.orEmpty()
                check(path.isNotBlank() && File(path).isDirectory && File(path).canWrite()) {
                    "Reconnect the storage drive or choose a folder with Relink existing files"
                }
                handle.swig().clear_error()
                errorMessages.remove(infoHash)
                desiredPausedMap[infoHash] = false
                repository.updatePaused(infoHash, false)
                val forced = forceStartMap[infoHash] == true
                if (!isRulePaused(forced)) {
                    resumeHandleActive(handle, forced)
                    handle.forceReannounce()
                    _storageMessages.tryEmit("Retrying transfer")
                } else {
                    _storageMessages.tryEmit(pausedByRuleReason ?: "Waiting for transfer rules")
                }
                pollSessionSnapshot(1)
            }.onFailure { reportStorageError(infoHash, it.message ?: "Could not retry transfer") }
        }
    }

    fun recheckTorrent(infoHash: String) {
        scope.launch {
            findHandle(infoHash)?.forceRecheck()
        }
    }

    fun forceReannounce(infoHash: String) {
        scope.launch {
            findHandle(infoHash)?.forceReannounce()
        }
    }

    internal fun recoverStalledTorrent(infoHash: String) {
        scope.launch {
            if (vpnBlocked || pausedByRuleReason != null || desiredPausedMap[infoHash] == true) return@launch
            val item = _torrents.value.firstOrNull { it.infoHash == infoHash } ?: return@launch
            if (item.downloadSpeedBytes > 0L || item.errorMessage != null ||
                item.state !in listOf(TorrentState.METADATA, TorrentState.DOWNLOADING)) return@launch
            runCatching { findHandle(infoHash)?.forceReannounce() }
        }
    }

    fun boostPeerDiscovery(infoHash: String) {
        scope.launch {
            val h = findHandle(infoHash) ?: return@launch
            runCatching { injectDiscoveryTrackersIfEnabled(h, forceAdd = true) }
            runCatching { h.forceDHTAnnounce() }
            runCatching { h.forceReannounce() }
            refreshDetailsSnapshot(infoHash)
        }
    }

    fun connectPeer(infoHash: String, ip: String, port: Int) {
        val cleanIp = ip.trim()
        val validPort = port.coerceIn(1, 65535)
        if (cleanIp.isEmpty()) return
        scope.launch {
            val h = findHandle(infoHash) ?: return@launch
            runCatching {
                val ep = TcpEndpoint(cleanIp, validPort)
                h.swig()?.connect_peer(ep.swig())
                keepAlive(ep)
            }.onFailure { err ->
                Log.w(TAG, "connect_peer failed for $cleanIp:$validPort", err)
            }
            refreshDetailsSnapshot(infoHash)
        }
    }

    fun banPeerIp(ip: String, reason: String = "Manually banned") {
        val cleanIp = ip.trim()
        if (cleanIp.isEmpty()) return
        scope.launch {
            repository.banPeerIp(cleanIp, reason)
            applyCombinedIpFilterInternal(lastAppliedSettings ?: DropletSettings())
        }
    }

    fun unbanPeerIp(ip: String) {
        scope.launch {
            repository.unbanPeerIp(ip)
            applyCombinedIpFilterInternal(lastAppliedSettings ?: DropletSettings())
        }
    }

    fun clearBannedPeers() {
        scope.launch {
            repository.clearBannedPeers()
            applyCombinedIpFilterInternal(lastAppliedSettings ?: DropletSettings())
        }
    }

    fun setSequential(infoHash: String, enabled: Boolean) {
        scope.launch {
            repository.updateSequential(infoHash, enabled)
            findHandle(infoHash)?.let { h ->
                if (enabled) h.setFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD)
                else h.unsetFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD)
            }
        }
    }

    fun setFirstLastPiecePriority(infoHash: String, enabled: Boolean) {
        scope.launch {
            repository.updateFirstLastPiece(infoHash, enabled)
            findHandle(infoHash)?.let { h ->
                val ti = runCatching { h.torrentFile() }.getOrNull()
                try {
                    if (h.isValid && ti != null && ti.isValid) {
                        val pieces = ti.numPieces()
                        if (pieces > 1) {
                            val prio = if (enabled) Priority.TOP_PRIORITY else Priority.DEFAULT
                            h.piecePriority(0, prio)
                            h.piecePriority(pieces - 1, prio)
                        }
                    }
                } finally {
                    keepAlive(ti)
                    keepAlive(h)
                }
            }
        }
    }

    fun setFilePriority(infoHash: String, fileIndex: Int, level: FilePriorityLevel) {
        scope.launch {
            val handle = findHandle(infoHash) ?: return@launch
            val prio = when (level) {
                FilePriorityLevel.IGNORE -> Priority.IGNORE
                FilePriorityLevel.LOW -> Priority.LOW
                FilePriorityLevel.NORMAL -> Priority.DEFAULT
                FilePriorityLevel.HIGH -> Priority.TOP_PRIORITY
            }
            handle.filePriority(fileIndex, prio)
            refreshDetailsSnapshot(infoHash)
        }
    }

    fun addTracker(infoHash: String, url: String) {
        val clean = url.trim()
        if (clean.isEmpty()) return
        scope.launch {
            val handle = findHandle(infoHash) ?: return@launch
            handle.addTracker(AnnounceEntry(clean))
            handle.forceReannounce()
            refreshDetailsSnapshot(infoHash)
        }
    }

    fun removeTracker(infoHash: String, url: String) {
        scope.launch {
            val handle = findHandle(infoHash) ?: return@launch
            val updated = readTrackersSafe(handle)
                .filterNot { it.url == url }
                .map { item ->
                    AnnounceEntry(item.url).apply {
                        tier(item.tier.toShort())
                    }
                }
            handle.replaceTrackers(updated)
            refreshDetailsSnapshot(infoHash)
        }
    }

    fun setTorrentRateLimits(infoHash: String, downKiB: Int, upKiB: Int) {
        scope.launch {
            repository.updateLimits(infoHash, downKiB, upKiB)
            findHandle(infoHash)?.let { h ->
                h.setDownloadLimit(downKiB * 1024)
                h.setUploadLimit(upKiB * 1024)
            }
            refreshDetailsSnapshot(infoHash)
        }
    }

    suspend fun getMagnetUri(infoHash: String): String? = withContext(engineDispatcher) {
        findHandle(infoHash)?.makeMagnetUri()
    }

    suspend fun snapshotQueue(infoHashes: List<String>): Map<String, TorrentQueueSnapshot> =
        withContext(engineDispatcher) {
            infoHashes.mapNotNull { hash ->
                runCatching {
                    val handle = findHandle(hash)
                    val params = if (handle != null) {
                        AddTorrentParams(handle.swig().get_resume_data(TorrentHandle.SAVE_INFO_DICT))
                    } else {
                        readResumeParams(hash)
                    } ?: return@mapNotNull null
                    val torrent = if (params.torrentInfo?.isValid == true) {
                        runCatching {
                            val bytes = libtorrent.write_torrent_file_buf_ex(params.swig())
                            try { Vectors.byte_vector2bytes(bytes) } finally { bytes.delete() }
                        }.getOrNull()
                    } else null
                    hash to TorrentQueueSnapshot(
                        queuePosition = handle?.queuePosition() ?: repository.getTorrent(hash)?.queuePosition ?: -1,
                        filePriorities = params.filePriorities().map { it.swig().toInt() },
                        magnetUri = handle?.makeMagnetUri().orEmpty(),
                        torrentBytes = torrent
                    )
                }.onFailure { Log.w(TAG, "Could not read queue state for $hash", it) }.getOrNull()
            }.toMap()
        }

    private fun readResumeParams(hash: String): AddTorrentParams? {
        val resume = File(resumeDir, "$hash.resume").takeIf { it.isFile } ?: return null
        val bytes = Vectors.bytes2byte_vector(resume.readBytes())
        val error = error_code()
        try {
            val params = libtorrent.read_resume_data_ex(bytes, error)
            if (error.value() == 0) return AddTorrentParams(params)
            params.delete()
            return null
        } finally {
            bytes.delete()
            error.delete()
        }
    }


    suspend fun maySearchRelatedTorrent(infoHash: String): Boolean = withContext(engineDispatcher) {
        val handle = findHandle(infoHash) ?: return@withContext false
        val info = handle.torrentFile() ?: return@withContext false
        info.isValid && !info.isPrivate
    }

    suspend fun mergeMatchingSwarmPieces(infoHash: String): Int = withContext(engineDispatcher) {
        val handle = findHandle(infoHash) ?: error("Wait for torrent metadata first.")
        val info = handle.publicV1Torrent() ?: error("Piece sharing requires a public torrent with v1 piece hashes.")
        val targets = mutableMapOf<SwarmPieceKey, MutableList<Int>>()
        for (index in 0 until info.numPieces()) {
            if (index % 512 == 0) kotlinx.coroutines.yield()
            if (!handle.isValid) return@withContext 0
            if (targets.size >= 20_000) break
            if (!handle.havePiece(index) && handle.piecePriority(index) != Priority.IGNORE) {
                val key = info.swarmPieceKey(index)
                if (key.bytes in 1..(16 * 1024 * 1024)) targets.getOrPut(key) { mutableListOf() }.add(index)
            }
        }
        if (targets.isEmpty()) return@withContext 0
        val destinationRoot = repository.getTorrent(infoHash)?.savePath ?: return@withContext 0
        val donors = _torrents.value.filter { it.infoHash != infoHash && it.progress > 0f && it.savePath.isNotBlank() }
        var transferred = 0
        for (donor in donors) {
            val source = findHandle(donor.infoHash) ?: continue
            val sourceInfo = source.publicV1Torrent() ?: continue
            val root = withContext(Dispatchers.IO) { File(donor.savePath).canonicalFile }
            if (root == File(destinationRoot).canonicalFile && sourceInfo.name() == info.name()) continue
            for (piece in 0 until sourceInfo.numPieces()) {
                if (piece % 512 == 0) kotlinx.coroutines.yield()
                if (targets.isEmpty() || !handle.isValid) return@withContext transferred
                if (!source.isValid) break
                val key = sourceInfo.swarmPieceKey(piece)
                val matches = targets[key] ?: continue
                if (!source.havePiece(piece)) continue
                val slices = sourceInfo.swarmPieceSlices(piece, key.bytes)
                val data = withContext(Dispatchers.IO) { readVerifiedSwarmPiece(root, key, slices) } ?: continue
                if (!handle.isValid) return@withContext transferred
                matches.forEach { target ->
                    if (!handle.havePiece(target) && handle.piecePriority(target) != Priority.IGNORE) {
                        handle.addPiece(target, data)
                        transferred++
                    }
                }
                targets.remove(key)
            }
        }
        transferred
    }

    fun getTorrentFileBytes(infoHash: String): ByteArray? {
        val cached = File(resumeDir, "$infoHash.torrent")
        return if (cached.exists()) cached.readBytes() else null
    }

    internal suspend fun storageReport(): StorageReport = withContext(engineDispatcher) {
        val records = repository.getAllTorrents()
        val measured = records.map { record ->
            val root = record.savePath.takeIf { it.isNotBlank() }?.let(::File)
            val files = findHandle(record.infoHash)?.let { handle ->
                val info = runCatching { handle.torrentFile() }.getOrNull()
                try { readFilesSafe(handle, info) } finally { keepAlive(info) }
            }.orEmpty().ifEmpty {
                runCatching { getTorrentFileBytes(record.infoHash)?.let { parseTorrentBytes(it).getOrThrow().files } }
                    .getOrNull().orEmpty()
            }
            val sizes = files.mapNotNull { item ->
                val parent = root ?: return@mapNotNull null
                runCatching {
                    File(parent, item.path).takeIf { it.isFile && StorageUtils.isInsideDirectory(it, parent) }
                        ?.canonicalFile
                }.getOrNull()
            }.distinct()
            val unavailable = record.downloadedBytes > 0L && (root?.isDirectory != true || files.isNotEmpty() && sizes.isEmpty())
            val estimate = files.isEmpty() && !unavailable
            StorageTransfer(record.name, record.savePath, if (estimate) record.downloadedBytes.coerceAtLeast(0L) else sizes.sumOf(File::length),
                record.progress >= 1f, unavailable, estimate, record.safExported)
        }
        val freeByFolder = measured.map { it.folder }.distinct().associateWith { path ->
            if (path.isNotBlank() && File(path).isDirectory) StorageUtils.getStorageFreeSpaceBytes(path) else -1L
        }
        StorageReport(measured, storageCleanupCandidates(records.mapTo(mutableSetOf()) { it.infoHash }), freeByFolder)
    }

    internal suspend fun cleanStorage(selection: List<StorageCleanupFile>): StorageCleanupResult = withContext(engineDispatcher) {
        val allowed = storageCleanupCandidates(repository.getAllTorrents().mapTo(mutableSetOf()) { it.infoHash }).toSet()
        val removed = selection.distinct().filter { it in allowed && runCatching { File(it.path).delete() }.getOrDefault(false) }
        StorageCleanupResult(removed.size, removed.sumOf { it.bytes }, selection.distinct().size - removed.size)
    }

    private fun storageCleanupCandidates(knownHashes: Set<String>): List<StorageCleanupFile> {
        val limit = System.currentTimeMillis() - 24 * 60 * 60_000L
        val inUse = knownHashes + storedHashAliases.keys + storedHashAliases.values
        return cleanupFiles(resumeDir, "Unused torrent metadata") {
            it.extension in setOf("torrent", "resume") && it.nameWithoutExtension.matches(Regex("(?:[0-9a-f]{40}|[0-9a-f]{64})")) &&
                it.nameWithoutExtension !in inUse && it.lastModified() in 1 until limit
        } + cleanupFiles(context.cacheDir.resolve("discover_metadata"), "Discover metadata") {
            it.extension == "json" && it.nameWithoutExtension.matches(Regex("[0-9a-f]{64}"))
        }
    }

    suspend fun resolveTorrentFile(infoHash: String, fileIndex: Int): File? = withContext(engineDispatcher) {
        val meta = repository.getTorrent(infoHash)
        val saveDir = meta?.savePath?.takeIf { it.isNotBlank() } ?: return@withContext null
        val h = findHandle(infoHash) ?: return@withContext null
        val ti = runCatching { h.torrentFile() }.getOrNull() ?: return@withContext null
        try {
            if (!runCatching { ti.isValid }.getOrDefault(false)) return@withContext null
            val fs = ti.files()
            try {
                if (!fs.isValid || fileIndex !in 0 until fs.numFiles()) return@withContext null
                val relPath = fs.filePath(fileIndex)
                File(saveDir, relPath)
            } finally {
                keepAlive(fs)
            }
        } finally {
            keepAlive(ti)
        }
    }

    suspend fun prepareStreamByteRange(
        infoHash: String,
        fileIndex: Int,
        byteOffset: Long,
        byteLength: Long
    ): Boolean = withContext(engineDispatcher) {
        val h = findHandle(infoHash) ?: return@withContext false
        if (!runCatching { h.isValid }.getOrDefault(false)) return@withContext false
        val ti = runCatching { h.torrentFile() }.getOrNull() ?: return@withContext false
        try {
            if (!ti.isValid) return@withContext false
            val pieceLen = ti.pieceLength().toLong()
            val numPieces = ti.numPieces()
            if (pieceLen <= 0L || numPieces <= 0) return@withContext false
            val fs = ti.files()
            try {
                if (!fs.isValid || fileIndex !in 0 until fs.numFiles()) return@withContext false
                val fileOffset = fs.fileOffset(fileIndex)
                val fileSize = fs.fileSize(fileIndex)
                if (byteOffset >= fileSize) return@withContext false

                if (h.filePriority(fileIndex) == Priority.IGNORE) {
                    h.filePriority(fileIndex, Priority.TOP_PRIORITY)
                }

                val absStart = fileOffset + byteOffset
                val absEnd = (fileOffset + minOf(fileSize - 1L, byteOffset + byteLength - 1L)).coerceAtLeast(absStart)
                val startPiece = (absStart / pieceLen).toInt().coerceIn(0, numPieces - 1)
                val endPiece = (absEnd / pieceLen).toInt().coerceIn(startPiece, numPieces - 1)

                val lookAheadEnd = (endPiece + 4).coerceAtMost(numPieces - 1)
                for (p in startPiece..lookAheadEnd) {
                    if (!runCatching { h.havePiece(p) }.getOrDefault(false)) {
                        runCatching {
                            h.piecePriority(p, Priority.TOP_PRIORITY)
                            h.setPieceDeadline(p, ((p - startPiece) * 200).coerceAtLeast(0))
                        }
                    }
                }
                (startPiece..endPiece).all { p -> runCatching { h.havePiece(p) }.getOrDefault(false) }
            } finally {
                keepAlive(fs)
            }
        } finally {
            keepAlive(ti)
        }
    }

    suspend fun importIpFilterFile(bytes: ByteArray): Result<File> = withContext(engineDispatcher) {
        runCatching {
            val target = File(resumeDir, "ipfilter.dat")
            target.writeBytes(bytes)
            val s = (lastAppliedSettings ?: DropletSettings()).copy(
                ipFilterEnabled = true,
                ipFilterFilePath = target.absolutePath
            )
            applyCombinedIpFilterInternal(s)
            target
        }
    }

    private suspend fun applyCombinedIpFilterInternal(settings: DropletSettings) {
        val sm = sessionManager ?: return
        if (!isSessionRunning()) return
        val bannedPeers = runCatching { repository.getBannedPeers() }.getOrElse { emptyList() }
        val hasFile = settings.ipFilterEnabled && settings.ipFilterFilePath.isNotBlank() &&
            File(settings.ipFilterFilePath).exists()

        if (!hasFile && bannedPeers.isEmpty()) {
            if (ipFilterApplied) {
                runCatching { sm.swig()?.set_ip_filter(ip_filter()) }
                ipFilterApplied = false
            }
            return
        }

        runCatching {
            val filter = ip_filter()
            val blockedFlag = ip_filter.access_flags.blocked.swigValue().toLong()
            if (hasFile) {
                val file = File(settings.ipFilterFilePath)
                file.bufferedReader().useLines { lines ->
                    lines.forEach { raw ->
                        val line = raw.trim()
                        if (line.isEmpty() || line.startsWith("#")) return@forEach
                        val rangePart = when {
                            line.contains(",") -> line.substringBefore(",").trim()
                            line.contains(":") && line.substringAfterLast(":").contains("-") ->
                                line.substringAfterLast(":").trim()
                            else -> line
                        }
                        val parts = rangePart.split("-")
                        if (parts.size == 2) {
                            val startIp = InetAddress.getByName(parts[0].trim()).hostAddress
                            val endIp = InetAddress.getByName(parts[1].trim()).hostAddress
                            if (startIp != null && endIp != null) {
                                val addrStart = Address.parseIp(startIp)
                                val addrEnd = Address.parseIp(endIp)
                                filter.add_rule(addrStart.swig(), addrEnd.swig(), blockedFlag)
                            }
                        }
                    }
                }
            }

            bannedPeers.forEach { peer ->
                runCatching {
                    val host = InetAddress.getByName(peer.ip.trim()).hostAddress ?: return@runCatching
                    val addr = Address.parseIp(host)
                    filter.add_rule(addr.swig(), addr.swig(), blockedFlag)
                }
            }

            sm.swig()?.set_ip_filter(filter)
            ipFilterApplied = true
        }.onFailure { Log.e(TAG, "Failed to apply combined IP filter", it) }
    }

    private suspend fun restorePersistedTorrentsInternal() {
        val sm = sessionManager ?: return
        if (!isSessionRunning()) return
        val saved = runCatching { repository.getAllTorrents() }.getOrElse { emptyList() }
        val disablePex = lastAppliedSettings?.enablePex == false
        val swigSession = sm.swig()
        val sorted = saved.sortedWith(compareBy<TorrentMetaEntity> {
            it.queuePosition.takeIf { position -> position >= 0 } ?: Int.MAX_VALUE
        }.thenBy { it.addedAtMillis })
        for (entity in sorted) {
            if (!isSessionRunning()) break
            val torrentFile = File(resumeDir, "${entity.infoHash}.torrent")
            val resumeFile = File(resumeDir, "${entity.infoHash}.resume")
            val saveDir = File(entity.savePath).apply { runCatching { if (!exists()) mkdirs() } }
            val isForced = entity.forceStart
            val shouldPause = entity.isPaused || isRulePaused(isForced)
            desiredPausedMap[entity.infoHash] = entity.isPaused
            forceStartMap[entity.infoHash] = entity.forceStart
            runCatching {
                val resume = if (swigSession != null && resumeFile.isFile) {
                    runCatching { readResumeParams(entity.infoHash) }.getOrNull()
                } else null
                if (resume != null && swigSession != null &&
                    (resume.torrentInfo?.isValid == true || torrentFile.isFile || entity.magnetOrSourceUri.isNotBlank())) {
                    if (resume.torrentInfo?.isValid != true && torrentFile.isFile) {
                        resume.torrentInfo = TorrentInfo(torrentFile)
                    }
                    registerStoredHash(resume.infoHashes.swig(), entity.infoHash)
                    resume.savePath = saveDir.absolutePath
                    resume.flags = applyPausedFlagsToParams(
                        baseFlags = resume.flags,
                        sequential = entity.sequentialDownload,
                        disablePex = disablePex,
                        shouldPause = shouldPause,
                        forceStart = isForced,
                        superSeeding = entity.superSeeding
                    )
                    swigSession.async_add_torrent(resume.swig())
                    keepAlive(resume)
                } else if (torrentFile.exists()) {
                    val ti = TorrentInfo(torrentFile)
                    try {
                        registerStoredHash(ti.infoHashes().swig(), entity.infoHash)
                        if (!resumeFile.exists() && swigSession != null) {
                            val params = AddTorrentParams().apply {
                                torrentInfo = ti
                                savePath = saveDir.absolutePath
                                flags = applyPausedFlagsToParams(
                                    baseFlags = flags,
                                    sequential = entity.sequentialDownload,
                                    disablePex = disablePex,
                                    shouldPause = shouldPause,
                                    forceStart = isForced,
                                    superSeeding = entity.superSeeding
                                )
                            }
                            swigSession.async_add_torrent(params.swig())
                            keepAlive(params)
                        } else {
                            val flags = applyPausedFlagsToParams(
                                baseFlags = torrent_flags_t(),
                                sequential = entity.sequentialDownload,
                                disablePex = disablePex,
                                shouldPause = shouldPause,
                                forceStart = isForced,
                                superSeeding = entity.superSeeding
                            )
                            sm.download(
                                ti,
                                saveDir,
                                resumeFile.takeIf { it.exists() },
                                null,
                                null,
                                flags
                            )
                        }
                    } finally {
                        keepAlive(ti)
                    }
                } else if (entity.magnetOrSourceUri.isNotBlank()) {
                    if (swigSession != null) {
                        val params = AddTorrentParams.parseMagnetUri(entity.magnetOrSourceUri)
                        registerStoredHash(params.infoHashes.swig(), entity.infoHash)
                        params.savePath = saveDir.absolutePath
                        params.flags = applyPausedFlagsToParams(
                            baseFlags = params.flags,
                            sequential = entity.sequentialDownload,
                            disablePex = disablePex,
                            shouldPause = shouldPause,
                            forceStart = isForced,
                            superSeeding = entity.superSeeding
                        )
                        swigSession.async_add_torrent(params.swig())
                        keepAlive(params)
                    } else {
                        val flags = applyPausedFlagsToParams(
                            baseFlags = torrent_flags_t(),
                            sequential = entity.sequentialDownload,
                            disablePex = disablePex,
                            shouldPause = shouldPause,
                            forceStart = isForced,
                            superSeeding = entity.superSeeding
                        )
                        sm.download(entity.magnetOrSourceUri, saveDir, flags)
                    }
                }
            }.onFailure { Log.e(TAG, "Failed restoring ${entity.infoHash}", it) }
        }
    }

    private fun writeResumeData(hash: String, bytes: ByteArray) {
        val file = AtomicFile(File(resumeDir, "$hash.resume"))
        val output = file.startWrite()
        try {
            output.write(bytes)
            file.finishWrite(output)
        } catch (error: Exception) {
            file.failWrite(output)
            throw error
        }
    }

    private fun saveAllResumeDataInternal() {
        val sm = sessionManager ?: return
        if (!isSessionRunning()) return
        forEachLiveHandle(sm) { h ->
            runCatching { h.saveResumeData(TorrentHandle.SAVE_INFO_DICT) }
        }
    }

    private fun startPollingLoop() {
        pollingJob?.cancel()
        pollingJob = scope.launch {
            var tick = 0
            while (isActive && isSessionRunning()) {
                runCatching {
                    pollSessionSnapshot(tick)
                }.onFailure { err ->
                    Log.e(TAG, "Session polling iteration error", err)
                }
                tick++
                delay(1000L)
            }
        }
    }

    private suspend fun pollSessionSnapshot(tick: Int) {
        val dbEntities = repository.getAllTorrents().associateBy { it.infoHash }
        val items = ArrayList<TorrentItemUi>()
        var totalDown = 0L
        var totalUp = 0L
        var activeCount = 0
        var downloadingCount = 0
        var pausedCount = 0
        var progressSum = 0f

        val settings = lastAppliedSettings ?: DropletSettings()
        val sm = sessionManager
        val running = isSessionRunning()
        val hashesToRemoveByLimit = mutableListOf<String>()

        if (sm != null && running) {
            forEachLiveHandle(sm) { h ->
                val st = runCatching { h.status() }.getOrNull() ?: return@forEachLiveHandle
                val hash = runCatching { currentInfoHash(h) }.getOrNull() ?: return@forEachLiveHandle
                if (stagedMetadataHashes.contains(hash)) {
                    if (runCatching { st.hasMetadata() }.getOrDefault(false)) {
                        publishStagedMagnetPreview(hash, h)
                    }
                    keepAlive(st)
                    return@forEachLiveHandle
                }
                val meta = dbEntities[hash]
                val queuePos = runCatching { h.queuePosition() }.getOrDefault(-1)
                val item = mapToUiItem(hash, st, meta, queuePos)

                // Enforce share ratio & seeding time caps cleanly
                if ((item.state == TorrentState.SEEDING || item.state == TorrentState.FINISHED) && !item.forceStart) {
                    val effRatio = if ((meta?.seedRatioLimitOverride ?: -1f) >= 0f) {
                        meta!!.seedRatioLimitOverride
                    } else {
                        settings.seedRatioLimit
                    }
                    val effTimeMin = if ((meta?.seedTimeLimitOverrideMinutes ?: -1) >= 0) {
                        meta!!.seedTimeLimitOverrideMinutes
                    } else {
                        settings.seedTimeLimitMinutes
                    }
                    val ratioHit = effRatio > 0f && item.ratio >= effRatio
                    val timeHit = effTimeMin > 0 && item.seedingTimeSeconds >= effTimeMin * 60L
                    if (ratioHit || timeHit) {
                        if (settings.removeTorrentOnSeedLimit) {
                            hashesToRemoveByLimit.add(hash)
                        } else if (desiredPausedMap[hash] != true) {
                            desiredPausedMap[hash] = true
                            repository.updatePaused(hash, true)
                            pauseHandlePersistently(h)
                        }
                    }
                }

                items.add(item)

                totalDown += item.downloadSpeedBytes
                totalUp += item.uploadSpeedBytes
                if (item.state == TorrentState.DOWNLOADING || item.state == TorrentState.SEEDING) {
                    activeCount++
                }
                if (item.state == TorrentState.PAUSED) {
                    pausedCount++
                }
                if (item.state == TorrentState.DOWNLOADING ||
                    item.state == TorrentState.METADATA ||
                    item.state == TorrentState.CHECKING ||
                    item.state == TorrentState.ALLOCATING
                ) {
                    downloadingCount++
                    progressSum += item.progress
                }

                val history = speedHistoryMap.getOrPut(hash) { mutableListOf() }
                synchronized(history) {
                    history.add(SpeedSample(System.currentTimeMillis(), item.downloadSpeedBytes, item.uploadSpeedBytes))
                    if (history.size > 60) history.removeAt(0)
                }
            }
        }

        if (hashesToRemoveByLimit.isNotEmpty()) {
            hashesToRemoveByLimit.forEach { removeTorrentInternal(it, deleteFiles = false) }
            items.removeAll { it.infoHash in hashesToRemoveByLimit }
        }

        val liveHashes = items.mapTo(HashSet()) { it.infoHash }
        for (entity in dbEntities.values) {
            if (!liveHashes.contains(entity.infoHash) && entity.infoHash !in hashesToRemoveByLimit) {
                val fallback = repository.toFallbackUiItem(entity)
                items.add(fallback)
                if (fallback.state == TorrentState.PAUSED) {
                    pausedCount++
                }
            }
        }

        val avgPct = if (downloadingCount > 0) {
            ((progressSum / downloadingCount) * 100f).toInt().coerceIn(0, 100)
        } else 0

        val activeItems = items
            .filter {
                it.state == TorrentState.DOWNLOADING ||
                    it.state == TorrentState.METADATA ||
                    it.state == TorrentState.SEEDING
            }
            .sortedByDescending { it.downloadSpeedBytes + it.uploadSpeedBytes }
        val primaryHash = activeItems.firstOrNull()?.infoHash
        val activeSummary = activeItems.take(3).joinToString("\n") {
            "${it.name.take(28)} (${(it.progress * 100f).toInt()}%)"
        }

        _torrents.value = items
        val dhtCount = runCatching {
            if (sm != null && running) sm.stats().dhtNodes() else 0L
        }.getOrDefault(0L)
        val listening = runCatching {
            sm != null && running && (sm.swig()?.is_listening == true)
        }.getOrDefault(false)

        val downloaded = if (running && sm != null) runCatching { sm.totalDownload().coerceAtLeast(0L) }.getOrDefault(0L) else 0L
        val uploaded = if (running && sm != null) runCatching { sm.totalUpload().coerceAtLeast(0L) }.getOrDefault(0L) else 0L
        _sessionStats.value = SessionStatsUi(
            isRunning = running,
            downloadRateBytes = totalDown,
            uploadRateBytes = totalUp,
            dhtNodes = dhtCount,
            isListening = listening,
            listenPort = listenPortActual.takeIf { it > 0 } ?: settings.listenPort,
            activeCount = activeCount,
            downloadingCount = downloadingCount,
            pausedCount = pausedCount,
            avgDownloadProgressPct = avgPct,
            downloadLimitKiB = settings.maxDownloadSpeedKiB,
            uploadLimitKiB = settings.maxUploadSpeedKiB,
            pausedByRuleReason = if (vpnBlocked) VPN_PAUSE_REASON else pausedByRuleReason,
            engineError = engineInitError,
            primaryActiveHash = primaryHash,
            activeTransferSummary = activeSummary,
            sessionTrafficBytes = downloaded + uploaded,
            sessionGeneration = sessionGeneration,
            sessionDownloadedBytes = downloaded,
            sessionUploadedBytes = uploaded
        )

        val watched = _selectedHashForDetails.value
        if (watched != null) {
            refreshDetailsSnapshot(watched)
        }

        if (tick % 5 == 0) {
            runCatching {
                repository.syncLiveSnapshots(items.filter { liveHashes.contains(it.infoHash) })
            }
        }

        if (tick % 30 == 0 && tick > 0) {
            runCatching { saveAllResumeDataInternal() }
        }
    }

    private suspend fun refreshDetailsSnapshot(infoHash: String) {
        try {
            val meta = repository.getTorrent(infoHash)
            val bencodedMeta = bencodedMetaCache[infoHash] ?: run {
                val cachedBytes = getTorrentFileBytes(infoHash)
                if (cachedBytes != null) {
                    extractBencodedMetaSafe(cachedBytes).also { bencodedMetaCache[infoHash] = it }
                } else {
                    BencodedTorrentMeta()
                }
            }
            val h = findHandle(infoHash)
            val handleUsable = h != null && runCatching { h.isValid && h.inSession() }.getOrDefault(false)
            if (!handleUsable || h == null) {
                if (meta != null && _selectedHashForDetails.value == infoHash) {
                    val fallbackSummary = repository.toFallbackUiItem(meta)
                    _selectedDetails.value = TorrentDetailsUi(
                        summary = fallbackSummary,
                        magnetUri = meta.magnetOrSourceUri,
                        comment = bencodedMeta.comment,
                        createdBy = bencodedMeta.createdBy,
                        creationDateMillis = bencodedMeta.creationDateMillis,
                        pieceLengthBytes = 0,
                        totalPieces = 0,
                        completedPieces = 0,
                        wastedBytes = 0L,
                        activeTimeSeconds = 0L,
                        seedingTimeSeconds = 0L,
                        availability = 0f,
                        downloadLimitKiB = meta.downloadLimitKiB,
                        uploadLimitKiB = meta.uploadLimitKiB,
                        files = emptyList(),
                        trackers = emptyList(),
                        peers = emptyList(),
                        pieceCompletion = emptyList(),
                        pieceAvailability = emptyList(),
                        speedHistory = speedHistoryMap[infoHash]?.let { synchronized(it) { it.toList() } } ?: emptyList()
                    )
                }
                return
            }

            val st = runCatching { h.status(TorrentHandle.QUERY_PIECES) }.getOrElse { h.status() }
            val hasMetadata = runCatching { st.hasMetadata() }.getOrDefault(false)
            val ti = if (hasMetadata) runCatching { h.torrentFile() }.getOrNull() else null
            val snapshot = try {
                val queuePos = runCatching { h.queuePosition() }.getOrDefault(-1)
                val summary = mapToUiItem(infoHash, st, meta, queuePos)
                val files = if (hasMetadata) readFilesSafe(h, ti) else emptyList()
                val trackers = readTrackersSafe(h)
                val peers = readPeersSafe(h)

                val tiValid = ti != null && runCatching { ti.isValid }.getOrDefault(false)
                val numPieces = if (tiValid) runCatching { ti!!.numPieces() }.getOrDefault(0) else 0
                val pieceStates = runCatching {
                    val piecesBitfield = st.pieces()
                    try {
                        val bitfieldSize = piecesBitfield.size()
                        if (numPieces > 0 && !piecesBitfield.isEmpty && bitfieldSize > 0) {
                            val capped = minOf(numPieces, bitfieldSize, 2400)
                            List(capped) { idx -> piecesBitfield.getBit(idx) }
                        } else {
                            emptyList()
                        }
                    } finally {
                        keepAlive(piecesBitfield)
                    }
                }.getOrElse { emptyList() }

                val pieceAvailList = readPieceAvailabilitySafe(h, pieceStates.size.takeIf { it > 0 } ?: 2400)

                val historyCopy = speedHistoryMap[infoHash]?.let { synchronized(it) { it.toList() } } ?: emptyList()

                val rawAvail = runCatching { st.distributedCopies() }.getOrDefault(0f)
                val safeAvail = if (rawAvail.isFinite() && rawAvail >= 0f) rawAvail else 0f

                val magnet = if (hasMetadata || meta?.magnetOrSourceUri.isNullOrBlank()) {
                    runCatching { h.makeMagnetUri() }.getOrElse { meta?.magnetOrSourceUri ?: "" }
                } else {
                    meta?.magnetOrSourceUri ?: ""
                }

                TorrentDetailsUi(
                    summary = summary,
                    magnetUri = magnet,
                    comment = bencodedMeta.comment,
                    createdBy = bencodedMeta.createdBy,
                    creationDateMillis = bencodedMeta.creationDateMillis,
                    pieceLengthBytes = if (tiValid) runCatching { ti!!.pieceLength() }.getOrDefault(0) else 0,
                    totalPieces = numPieces,
                    completedPieces = runCatching { st.numPieces() }.getOrDefault(0),
                    wastedBytes = runCatching { st.totalFailedBytes() + st.totalRedundantBytes() }.getOrDefault(0L),
                    activeTimeSeconds = runCatching { st.activeDuration() }.getOrDefault(0L),
                    seedingTimeSeconds = runCatching { st.seedingDuration() }.getOrDefault(0L),
                    availability = safeAvail,
                    downloadLimitKiB = meta?.downloadLimitKiB ?: 0,
                    uploadLimitKiB = meta?.uploadLimitKiB ?: 0,
                    files = files,
                    trackers = trackers,
                    peers = peers,
                    pieceCompletion = pieceStates,
                    pieceAvailability = pieceAvailList,
                    speedHistory = historyCopy,
                    safExportPending = meta?.let { it.safExportTreeUri.isNotBlank() && !it.safExported } == true
                )
            } finally {
                keepAlive(ti)
                keepAlive(st)
                keepAlive(h)
            }

            if (_selectedHashForDetails.value == infoHash) {
                _selectedDetails.value = snapshot
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed refreshing details for $infoHash", t)
        }
    }

    private fun readPieceAvailabilitySafe(h: TorrentHandle, maxCount: Int): List<Int> {
        if (!runCatching { h.isValid && h.inSession() }.getOrDefault(false)) return emptyList()
        val swigHandle = runCatching { h.swig() }.getOrNull() ?: return emptyList()
        val vec = int_vector()
        return try {
            swigHandle.piece_availability(vec)
            val ints = Vectors.int_vector2ints(vec)
            if (ints.isEmpty()) emptyList()
            else {
                val limit = minOf(ints.size, maxCount)
                List(limit) { ints[it].coerceAtLeast(0) }
            }
        } catch (_: Throwable) {
            emptyList()
        } finally {
            keepAlive(vec)
            runCatching { vec.delete() }
            keepAlive(h)
        }
    }

    private fun extractBencodedMetaSafe(bytes: ByteArray): BencodedTorrentMeta {
        val root = runCatching { Entry.bdecode(bytes) }.getOrNull() ?: return BencodedTorrentMeta()
        var dict: Map<String, Entry>? = null
        return try {
            dict = runCatching { root.dictionary() }.getOrNull() ?: return BencodedTorrentMeta()
            val comment = runCatching { dict["comment"]?.string() }.getOrNull().orEmpty()
            val createdBy = runCatching { dict["created by"]?.string() }.getOrNull().orEmpty()
            val creationDateMillis = runCatching { (dict["creation date"]?.integer() ?: 0L) * 1000L }
                .getOrDefault(0L)
            BencodedTorrentMeta(
                comment = comment,
                createdBy = createdBy,
                creationDateMillis = creationDateMillis
            )
        } catch (_: Throwable) {
            BencodedTorrentMeta()
        } finally {
            keepAlive(dict)
            keepAlive(root)
        }
    }

    private fun extractTrackersFromBencodedBytes(bytes: ByteArray): List<String> {
        val root = runCatching { Entry.bdecode(bytes) }.getOrNull() ?: return emptyList()
        var dict: Map<String, Entry>? = null
        return try {
            dict = runCatching { root.dictionary() }.getOrNull() ?: return emptyList()
            val urls = LinkedHashSet<String>()
            runCatching { dict["announce"]?.string() }.getOrNull()
                ?.trim()?.takeIf { it.isNotEmpty() }?.let { urls.add(it) }
            val announceList = runCatching { dict["announce-list"]?.list() }.getOrNull().orEmpty()
            for (tierEntry in announceList) {
                val tier = runCatching { tierEntry.list() }.getOrNull().orEmpty()
                for (urlEntry in tier) {
                    runCatching { urlEntry.string() }.getOrNull()
                        ?.trim()?.takeIf { it.isNotEmpty() }?.let { urls.add(it) }
                }
            }
            urls.toList()
        } catch (_: Throwable) {
            emptyList()
        } finally {
            keepAlive(dict)
            keepAlive(root)
        }
    }

    private fun readFilesSafe(h: TorrentHandle, ti: TorrentInfo?): List<TorrentFileItem> {
        if (ti == null || !runCatching { ti.isValid }.getOrDefault(false)) return emptyList()
        if (!runCatching { h.isValid && h.inSession() }.getOrDefault(false)) return emptyList()
        val swigHandle = runCatching { h.swig() }.getOrNull() ?: return emptyList()
        val fs = runCatching { ti.files() }.getOrNull() ?: return emptyList()
        return try {
            if (!runCatching { fs.isValid }.getOrDefault(false)) return emptyList()
            val numFiles = runCatching { fs.numFiles() }.getOrDefault(0).coerceAtLeast(0)
            if (numFiles == 0) return emptyList()

            val progresses: LongArray = runCatching {
                val pVec = int64_vector()
                try {
                    swigHandle.file_progress(pVec)
                    Vectors.int64_vector2longs(pVec)
                } finally {
                    keepAlive(pVec)
                    runCatching { pVec.delete() }
                }
            }.getOrElse { LongArray(0) }

            val priorities: Array<Priority> = runCatching {
                val prioVec = swigHandle.get_file_priorities_ex()
                try {
                    val count = prioVec.size.coerceAtLeast(0)
                    Array(count) { i -> Priority.fromSwig(prioVec[i].toInt() and 0xFF) }
                } finally {
                    keepAlive(prioVec)
                    runCatching { prioVec.delete() }
                }
            }.getOrElse { emptyArray() }

            (0 until numFiles).map { idx ->
                val prio = priorities.getOrNull(idx) ?: Priority.DEFAULT
                val level = when (prio) {
                    Priority.IGNORE -> FilePriorityLevel.IGNORE
                    Priority.LOW, Priority.TWO, Priority.THREE -> FilePriorityLevel.LOW
                    Priority.SIX, Priority.TOP_PRIORITY -> FilePriorityLevel.HIGH
                    else -> FilePriorityLevel.NORMAL
                }
                TorrentFileItem(
                    index = idx,
                    path = runCatching { fs.filePath(idx) }.getOrNull().orEmpty(),
                    name = runCatching { fs.fileName(idx) }.getOrNull().orEmpty().ifBlank { "file_$idx" },
                    sizeBytes = runCatching { fs.fileSize(idx) }.getOrDefault(0L).coerceAtLeast(0L),
                    downloadedBytes = progresses.getOrNull(idx)?.coerceAtLeast(0L) ?: 0L,
                    priority = level
                )
            }
        } catch (_: Throwable) {
            emptyList()
        } finally {
            keepAlive(fs)
            keepAlive(ti)
            keepAlive(h)
        }
    }

    private fun readPeersSafe(h: TorrentHandle): List<TorrentPeerItem> {
        if (!runCatching { h.isValid }.getOrDefault(false)) return emptyList()
        val swigHandle = runCatching { h.swig() }.getOrNull() ?: return emptyList()
        val vec = peer_info_vector()
        return try {
            swigHandle.get_peer_info(vec)
            val count = vec.size
            (0 until count).mapNotNull { i ->
                val rawPeer = runCatching { vec.get(i) }.getOrNull() ?: return@mapNotNull null
                val pi = runCatching { PeerInfo(rawPeer) }.getOrNull() ?: return@mapNotNull null
                keepAlive(rawPeer)
                val rawIp = pi.ip().orEmpty()
                val ipText = rawIp.substringBeforeLast(":").ifBlank { rawIp }
                val port = rawIp.substringAfterLast(":", "0").toIntOrNull() ?: 0
                val flagsVal = pi.flags()
                val rawProgress = pi.progress()
                val safeProgress = if (rawProgress.isFinite()) rawProgress.coerceIn(0f, 1f) else 0f
                TorrentPeerItem(
                    ip = ipText,
                    port = port,
                    client = pi.client().orEmpty().ifBlank { "Unknown client" },
                    downSpeedBytes = pi.downSpeed().toLong().coerceAtLeast(0L),
                    upSpeedBytes = pi.upSpeed().toLong().coerceAtLeast(0L),
                    progress = safeProgress,
                    sourceText = peerSourceLabel(pi.source()),
                    isUtp = (flagsVal and 0x80000) != 0,
                    isEncrypted = (flagsVal and 0x10000) != 0 || (flagsVal and 0x20000) != 0
                )
            }
        } catch (_: Throwable) {
            emptyList()
        } finally {
            keepAlive(vec)
            runCatching { vec.delete() }
            keepAlive(h)
        }
    }

    private fun readTrackersSafe(h: TorrentHandle): List<TorrentTrackerItem> {
        if (!runCatching { h.isValid }.getOrDefault(false)) return emptyList()
        val swigHandle = runCatching { h.swig() }.getOrNull() ?: return emptyList()
        val vec = runCatching { swigHandle.trackers() }.getOrNull() ?: return emptyList()
        return try {
            val count = vec.size
            (0 until count).mapNotNull { i ->
                val entry = runCatching { vec.get(i) }.getOrNull() ?: return@mapNotNull null
                try {
                    val url = runCatching { entry.url.orEmpty() }.getOrDefault("")
                    val tier = runCatching { entry.tier.toInt() }.getOrDefault(0)
                    var working = false
                    var fails = 0
                    var seeders = -1
                    var leechers = -1
                    var status = "Idle"

                    val eps = runCatching { entry.endpoints }.getOrNull()
                    if (eps != null) {
                        try {
                            val epCount = eps.size
                            for (j in 0 until epCount) {
                                val ep = runCatching { eps.get(j) }.getOrNull() ?: continue
                                try {
                                    val info = runCatching { ep.get_infohash_v1() }.getOrNull()
                                        ?: runCatching { ep.get_infohash_v2() }.getOrNull()
                                    if (info != null) {
                                        try {
                                            val f = runCatching { info.fails.toInt() }.getOrDefault(0)
                                            val updating = runCatching { info.updating }.getOrDefault(false)
                                            val infoWorking = f == 0
                                            if (infoWorking) working = true
                                            fails = maxOf(fails, f)
                                            val sc = runCatching { info.scrape_complete }.getOrDefault(-1)
                                            val si = runCatching { info.scrape_incomplete }.getOrDefault(-1)
                                            if (sc >= 0) seeders = sc
                                            if (si >= 0) leechers = si
                                            status = when {
                                                updating -> "Updating..."
                                                infoWorking -> "Working"
                                                f > 0 -> "Error ($f)"
                                                else -> "Idle"
                                            }
                                        } finally {
                                            keepAlive(info)
                                            runCatching { info.delete() }
                                        }
                                    }
                                } finally {
                                    keepAlive(ep)
                                }
                            }
                        } finally {
                            keepAlive(eps)
                            runCatching { eps.delete() }
                        }
                    }

                    TorrentTrackerItem(
                        url = url,
                        tier = tier,
                        statusText = status,
                        seeders = seeders,
                        leechers = leechers,
                        fails = fails,
                        isWorking = working
                    )
                } finally {
                    keepAlive(entry)
                }
            }
        } catch (_: Throwable) {
            emptyList()
        } finally {
            keepAlive(vec)
            runCatching { vec.delete() }
            keepAlive(h)
        }
    }

    private fun keepAlive(ref: Any?) {
        if (ref == null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Reference.reachabilityFence(ref)
        } else {
            reachabilitySink = ref
            reachabilitySink = null
        }
    }

    private inline fun forEachLiveHandle(sm: SessionManager, action: (TorrentHandle) -> Unit) {
        val swigSession = runCatching { sm.swig() }.getOrNull() ?: return
        val vec = runCatching { swigSession.get_torrents() }.getOrNull() ?: return
        try {
            val count = vec.size
            for (i in 0 until count) {
                val raw = runCatching { vec.get(i) }.getOrNull() ?: continue
                val h = TorrentHandle(raw)
                if (runCatching { h.isValid }.getOrDefault(false)) {
                    action(h)
                }
                keepAlive(h)
                keepAlive(raw)
            }
        } finally {
            keepAlive(vec)
            runCatching { vec.delete() }
        }
    }

    private fun mapToUiItem(
        hash: String,
        st: TorrentStatus,
        meta: TorrentMetaEntity?,
        queuePos: Int = -1
    ): TorrentItemUi {
        val errCode = runCatching { st.errorCode() }.getOrNull()
        val nativeError: String? = if (errCode != null && errCode.isError) errCode.message else null
        val err: String? = errorMessages[hash] ?: nativeError
        val flags = runCatching { st.flags() }.getOrNull()
        val isPaused = flags?.and_(TorrentFlags.PAUSED)?.non_zero() ?: false
        val statusState = runCatching { st.state() }.getOrNull()
        val state = when {
            err != null -> TorrentState.ERROR
            isPaused -> TorrentState.PAUSED
            statusState == TorrentStatus.State.CHECKING_FILES ||
                statusState == TorrentStatus.State.CHECKING_RESUME_DATA -> TorrentState.CHECKING
            statusState == TorrentStatus.State.DOWNLOADING_METADATA -> TorrentState.METADATA
            statusState == TorrentStatus.State.SEEDING -> TorrentState.SEEDING
            statusState == TorrentStatus.State.FINISHED -> TorrentState.FINISHED
            statusState == TorrentStatus.State.DOWNLOADING -> TorrentState.DOWNLOADING
            else -> TorrentState.QUEUED
        }
        val totalWanted = st.totalWanted().coerceAtLeast(0L)
        val totalDone = st.totalWantedDone().coerceAtLeast(0L)
        val downRate = st.downloadPayloadRate().toLong().coerceAtLeast(0L)
        val upRate = st.uploadPayloadRate().toLong().coerceAtLeast(0L)
        val remaining = (totalWanted - totalDone).coerceAtLeast(0L)
        val eta = if (remaining == 0L) 0L else if (downRate > 0L) remaining / downRate else -1L
        val allTimeDown = st.allTimeDownload().coerceAtLeast(1L)
        val allTimeUp = st.allTimeUpload().coerceAtLeast(0L)
        val rawRatio = allTimeUp.toFloat() / allTimeDown.toFloat()
        val safeRatio = if (rawRatio.isFinite() && rawRatio >= 0f) rawRatio else 0f
        val rawProgress = st.progress()
        val safeProgress = if (rawProgress.isFinite()) rawProgress.coerceIn(0f, 1f) else 0f
        val isSeq = meta?.sequentialDownload ?: (flags?.and_(TorrentFlags.SEQUENTIAL_DOWNLOAD)?.non_zero() ?: false)
        val isForced = forceStartMap[hash] ?: meta?.forceStart ?: false
        val isSuper = meta?.superSeeding ?: (flags?.and_(TorrentFlags.SUPER_SEEDING)?.non_zero() ?: false)
        val seedSec = runCatching { st.seedingDuration() }.getOrDefault(0L).coerceAtLeast(0L)

        return TorrentItemUi(
            infoHash = hash,
            name = st.name().orEmpty().takeIf { it.isNotBlank() } ?: meta?.name ?: hash,
            state = state,
            progress = safeProgress,
            totalSizeBytes = totalWanted,
            downloadedBytes = totalDone,
            uploadedBytes = allTimeUp,
            downloadSpeedBytes = downRate,
            uploadSpeedBytes = upRate,
            etaSeconds = eta,
            connectedSeeds = st.numSeeds(),
            totalSeeds = st.listSeeds(),
            connectedPeers = st.numPeers(),
            totalPeers = st.listPeers(),
            ratio = safeRatio,
            addedAtMillis = meta?.addedAtMillis ?: (st.addedTime() * 1000L),
            savePath = meta?.savePath ?: "",
            sequential = isSeq,
            firstLastPiecePriority = meta?.firstLastPiecePriority ?: false,
            errorMessage = err,
            queuePosition = queuePos,
            category = meta?.category ?: "",
            forceStart = isForced,
            superSeeding = isSuper,
            seedingTimeSeconds = seedSec
        )
    }

    private fun applyPausedFlagsToParams(
        baseFlags: torrent_flags_t,
        sequential: Boolean,
        disablePex: Boolean,
        shouldPause: Boolean,
        skipHashCheck: Boolean = false,
        forceStart: Boolean = false,
        superSeeding: Boolean = false
    ): torrent_flags_t {
        var flags = baseFlags
        flags = if (sequential) {
            flags.or_(TorrentFlags.SEQUENTIAL_DOWNLOAD)
        } else {
            flags.and_(TorrentFlags.SEQUENTIAL_DOWNLOAD.inv())
        }
        flags = if (disablePex) {
            flags.or_(TorrentFlags.DISABLE_PEX)
        } else {
            flags.and_(TorrentFlags.DISABLE_PEX.inv())
        }
        if (skipHashCheck) {
            flags = flags.or_(TorrentFlags.SEED_MODE)
        }
        if (superSeeding) {
            flags = flags.or_(TorrentFlags.SUPER_SEEDING)
        }
        flags = when {
            shouldPause -> flags.or_(TorrentFlags.PAUSED).and_(TorrentFlags.AUTO_MANAGED.inv())
            forceStart -> flags.and_(TorrentFlags.PAUSED.inv()).and_(TorrentFlags.AUTO_MANAGED.inv())
            else -> flags.and_(TorrentFlags.PAUSED.inv()).or_(TorrentFlags.AUTO_MANAGED)
        }
        return flags
    }

    private fun pauseHandlePersistently(h: TorrentHandle) {
        if (!runCatching { h.isValid }.getOrDefault(false)) return
        runCatching {
            h.unsetFlags(TorrentFlags.AUTO_MANAGED)
            h.setFlags(TorrentFlags.PAUSED)
            h.pause()
        }
    }

    private fun resumeHandleActive(h: TorrentHandle, forceStart: Boolean = false) {
        if (vpnBlocked) return
        if (!runCatching { h.isValid }.getOrDefault(false)) return
        runCatching {
            h.unsetFlags(TorrentFlags.PAUSED)
            if (forceStart) {
                h.unsetFlags(TorrentFlags.AUTO_MANAGED)
            } else {
                h.setFlags(TorrentFlags.AUTO_MANAGED)
            }
            h.resume()
        }
    }

    private fun currentInfoHash(handle: TorrentHandle): String = resolveInfoHash(handle.swig().info_hashes())

    private fun resolveInfoHash(hashes: info_hash_t): String {
        val v1 = if (hashes.has_v1()) Sha1Hash(hashes.getV1()).toHex() else null
        val v2 = if (hashes.has_v2()) Sha256Hash(hashes.getV2()).toHex() else null
        return v1?.let(storedHashAliases::get)
            ?: v2?.let(storedHashAliases::get)
            ?: v1
            ?: checkNotNull(v2)
    }

    private fun registerStoredHash(hashes: info_hash_t, storedHash: String) {
        if (hashes.has_v1()) storedHashAliases[Sha1Hash(hashes.getV1()).toHex()] = storedHash
        if (hashes.has_v2()) {
            val v2 = Sha256Hash(hashes.getV2()).toHex()
            storedHashAliases[v2] = storedHash
            storedHashAliases[v2.take(40)] = storedHash
        }
    }

    private fun findHandle(infoHash: String): TorrentHandle? {
        if (vpnBlocked) return null
        val sm = sessionManager ?: return null
        if (!isSessionRunning()) return null
        fun findNative(hash: String): TorrentHandle? = runCatching {
            val handle = when (hash.length) {
                40 -> sm.find(Sha1Hash.parseHex(hash))
                64 -> sm.swig()?.find_torrent(Sha256Hash.parseHex(hash).swig())?.let(::TorrentHandle)
                else -> null
            }
            handle?.takeIf { it.isValid }
        }.getOrNull()

        return findNative(infoHash) ?: storedHashAliases.entries
            .asSequence()
            .filter { it.value == infoHash && it.key != infoHash }
            .mapNotNull { findNative(it.key) }
            .firstOrNull()
    }

    private fun injectDiscoveryTrackersIfEnabled(handle: TorrentHandle, forceAdd: Boolean = false) {
        if (vpnBlocked || !handle.isValid) return
        val verifiedPublic = runCatching {
            handle.torrentFile()?.takeIf { it.isValid }?.isPrivate == false
        }.getOrDefault(false)
        if (!verifiedPublic) return

        val settings = lastAppliedSettings
        val existing = readTrackersSafe(handle).mapTo(HashSet()) { it.url }

        val webDiscoveryOn = settings?.enableWebTorrentDiscovery ?: true
        if (webDiscoveryOn || forceAdd) {
            DISCOVERY_INTRODUCER_TRACKERS.forEachIndexed { idx, url ->
                if (!existing.contains(url)) {
                    val entry = AnnounceEntry(url)
                    entry.tier(idx.toShort())
                    handle.addTracker(entry)
                    existing.add(url)
                }
            }
        }

        if (settings?.autoInjectDefaultTrackers == true && settings.customDefaultTrackers.isNotBlank()) {
            settings.customDefaultTrackers.lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .forEachIndexed { idx, url ->
                    if (!existing.contains(url)) {
                        val entry = AnnounceEntry(url)
                        entry.tier((10 + idx).toShort())
                        handle.addTracker(entry)
                        existing.add(url)
                    }
                }
        }
    }

    private fun buildSettingsPack(s: DropletSettings): SettingsPack {
        val sp = SettingsPack.defaultSettings()
        sp.setBoolean(settings_pack.bool_types.enable_dht.swigValue(), s.enableDht)
        sp.setBoolean(settings_pack.bool_types.enable_lsd.swigValue(), s.enableLsd)
        sp.setBoolean(settings_pack.bool_types.enable_upnp.swigValue(), s.enableUpnp)
        sp.setBoolean(settings_pack.bool_types.enable_natpmp.swigValue(), s.enableUpnp)
        sp.setBoolean(settings_pack.bool_types.enable_incoming_utp.swigValue(), s.enableUtp)
        sp.setBoolean(settings_pack.bool_types.enable_outgoing_utp.swigValue(), s.enableUtp)
        sp.setBoolean(settings_pack.bool_types.anonymous_mode.swigValue(), s.anonymousMode)
        sp.setBoolean(settings_pack.bool_types.validate_https_trackers.swigValue(), s.validateHttpsTrackers)
        sp.setBoolean(settings_pack.bool_types.rate_limit_ip_overhead.swigValue(), true)
        sp.setString(
            settings_pack.string_types.dht_bootstrap_nodes.swigValue(),
            DHT_BOOTSTRAP_NODES
        )

        val encValue = when (s.encryptionMode) {
            EncryptionMode.ENABLED -> settings_pack.enc_policy.pe_enabled.swigValue()
            EncryptionMode.FORCED -> settings_pack.enc_policy.pe_forced.swigValue()
            EncryptionMode.DISABLED -> settings_pack.enc_policy.pe_disabled.swigValue()
        }
        sp.setInteger(settings_pack.int_types.in_enc_policy.swigValue(), encValue)
        sp.setInteger(settings_pack.int_types.out_enc_policy.swigValue(), encValue)

        val port = if (s.randomPortOnStart) 0 else s.listenPort.coerceIn(1024, 65535)
        val boundIface = when {
            s.vpnKillSwitch -> checkNotNull(boundVpnInterface)
            s.bindNetworkInterface == BIND_VPN_ONLY ->
                NetworkDiagnostics.resolveVpnInterfaceNameOrIp() ?: "tun0"
            s.bindNetworkInterface.isNotBlank() -> s.bindNetworkInterface.trim()
            else -> ""
        }
        if (boundIface.isNotEmpty()) {
            sp.setString(settings_pack.string_types.outgoing_interfaces.swigValue(), boundIface)
            sp.setString(settings_pack.string_types.listen_interfaces.swigValue(), "$boundIface:$port")
        } else {
            sp.setString(settings_pack.string_types.listen_interfaces.swigValue(), "0.0.0.0:$port,[::]:$port")
        }

        sp.downloadRateLimit(s.maxDownloadSpeedKiB.coerceAtLeast(0) * 1024)
        sp.uploadRateLimit(s.maxUploadSpeedKiB.coerceAtLeast(0) * 1024)
        sp.activeDownloads(s.maxActiveDownloads)
        sp.activeSeeds(s.maxActiveSeeds)
        sp.activeLimit(s.maxActiveTorrents)
        sp.connectionsLimit(s.maxConnections)

        val proxyTypeInt = when (s.proxyType) {
            ProxyTypeOption.NONE -> settings_pack.proxy_type_t.none.swigValue()
            ProxyTypeOption.SOCKS4 -> settings_pack.proxy_type_t.socks4.swigValue()
            ProxyTypeOption.SOCKS5 -> if (s.proxyRequiresAuth) {
                settings_pack.proxy_type_t.socks5_pw.swigValue()
            } else {
                settings_pack.proxy_type_t.socks5.swigValue()
            }
            ProxyTypeOption.HTTP -> if (s.proxyRequiresAuth) {
                settings_pack.proxy_type_t.http_pw.swigValue()
            } else {
                settings_pack.proxy_type_t.http.swigValue()
            }
        }
        sp.setInteger(settings_pack.int_types.proxy_type.swigValue(), proxyTypeInt)
        if (s.proxyType != ProxyTypeOption.NONE) {
            sp.setString(settings_pack.string_types.proxy_hostname.swigValue(), s.proxyHost)
            sp.setInteger(settings_pack.int_types.proxy_port.swigValue(), s.proxyPort)
            sp.setBoolean(settings_pack.bool_types.proxy_hostnames.swigValue(), s.proxyHostnames)
            sp.setBoolean(settings_pack.bool_types.proxy_peer_connections.swigValue(), s.proxyPeerConnections)
            sp.setBoolean(settings_pack.bool_types.proxy_tracker_connections.swigValue(), s.proxyTrackerConnections)
            if (s.proxyRequiresAuth) {
                sp.setString(settings_pack.string_types.proxy_username.swigValue(), s.proxyUsername)
                sp.setString(settings_pack.string_types.proxy_password.swigValue(), s.proxyPassword)
            }
        }
        return sp
    }

    private fun resolveInitialSaveDirectory(saveDir: File, finalTargetDir: File?): File {
        val s = lastAppliedSettings
        if (s != null && s.useIncompleteDir && s.incompleteSavePath.isNotBlank() && finalTargetDir != null) {
            val incDir = File(s.incompleteSavePath)
            if (runCatching { if (!incDir.exists()) incDir.mkdirs(); incDir.canWrite() }.getOrDefault(false)) {
                return incDir
            }
        }
        return saveDir
    }

    private fun peerSourceLabel(sourceMask: Byte): String {
        val m = sourceMask.toInt()
        return when {
            (m and 1) != 0 -> "Tracker"
            (m and 2) != 0 -> "DHT"
            (m and 4) != 0 -> "PeX"
            (m and 8) != 0 -> "LSD"
            (m and 16) != 0 -> "Resume"
            else -> "Incoming"
        }
    }

    fun magnetInfoHash(magnetUri: String): String? =
        extractHashFromMagnet(magnetUri)?.let { storedHashAliases[it] ?: it }

    private fun extractHashFromMagnet(magnetUri: String): String? {
        val btih = Regex("[?&]xt=urn:btih:([a-zA-Z0-9]+)", RegexOption.IGNORE_CASE)
            .find(magnetUri)?.groupValues?.getOrNull(1)
        if (btih != null) {
            return if (btih.length == 40) {
                btih.lowercase()
            } else if (btih.length == 32) {
                base32ToHex(btih)
            } else null
        }
        val btmh = Regex("[?&]xt=urn:btmh:1220([a-fA-F0-9]{64})", RegexOption.IGNORE_CASE)
            .find(magnetUri)?.groupValues?.getOrNull(1)
        return btmh?.lowercase()
    }

    private fun extractDisplayNameFromMagnet(magnetUri: String): String? {
        val encoded = Regex("[?&]dn=([^&]+)", RegexOption.IGNORE_CASE)
            .find(magnetUri)?.groupValues?.getOrNull(1) ?: return null
        return runCatching { URLDecoder.decode(encoded, "UTF-8") }.getOrNull()
    }

    private fun extractTrackersFromMagnet(magnetUri: String): List<String> {
        return Regex("[?&]tr=([^&]+)", RegexOption.IGNORE_CASE)
            .findAll(magnetUri)
            .mapNotNull { m ->
                val raw = m.groupValues.getOrNull(1) ?: return@mapNotNull null
                runCatching { URLDecoder.decode(raw, "UTF-8").trim() }.getOrNull()?.takeIf { it.isNotEmpty() }
            }
            .distinct()
            .toList()
    }

    private fun base32ToHex(base32: String): String {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        var buffer = 0
        var bitsLeft = 0
        val out = StringBuilder()
        for (c in base32.uppercase()) {
            val idx = alphabet.indexOf(c)
            if (idx < 0) continue
            buffer = (buffer shl 5) or idx
            bitsLeft += 5
            if (bitsLeft >= 8) {
                bitsLeft -= 8
                val byteVal = (buffer shr bitsLeft) and 0xFF
                out.append(String.format("%02x", byteVal))
            }
        }
        return out.toString()
    }

    companion object {
        private const val TAG = "DropletEngine"
        const val BIND_VPN_ONLY = "VPN_ONLY"
        private const val VPN_PAUSE_REASON = "VPN disconnected (Kill Switch active)"
        private const val DHT_BOOTSTRAP_NODES =
            "router.bittorrent.com:6881,router.utorrent.com:6881,dht.transmissionbt.com:6881,dht.libtorrent.org:25401"
        private val DISCOVERY_INTRODUCER_TRACKERS = listOf(
            "udp://tracker.opentrackr.org:1337/announce",
            "udp://open.stealth.si:80/announce",
            "udp://tracker.torrent.eu.org:451/announce",
            "wss://tracker.openwebtorrent.com",
            "wss://tracker.btorrent.xyz"
        )
    }
}
