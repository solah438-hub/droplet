package com.eclipsevault.droplet.ui

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.datastore.preferences.core.MutablePreferences
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.eclipsevault.droplet.DropletApplication
import com.eclipsevault.droplet.core.Formatters
import com.eclipsevault.droplet.core.backup.BackupManager
import com.eclipsevault.droplet.core.desktop.DesktopJobRequest
import com.eclipsevault.droplet.core.desktop.DesktopJobAction
import com.eclipsevault.droplet.core.torrent.AddTorrentOutcome
import com.eclipsevault.droplet.core.network.NetworkDiagnostics
import com.eclipsevault.droplet.core.network.NetworkDiagnosticsReport
import com.eclipsevault.droplet.core.search.SearchResultUi
import com.eclipsevault.droplet.core.search.TorrentSearchSource
import com.eclipsevault.droplet.core.storage.StorageUtils
import com.eclipsevault.droplet.core.stream.DropletPlayback
import com.eclipsevault.droplet.core.stream.OnlineSubtitleClient
import com.eclipsevault.droplet.core.stream.SubtitleMatch
import com.eclipsevault.droplet.core.stream.SubtitleProvider
import com.eclipsevault.droplet.core.tmdb.DiscoverCatalog
import com.eclipsevault.droplet.core.tmdb.DiscoverPage
import com.eclipsevault.droplet.core.tmdb.DiscoverTitle
import com.eclipsevault.droplet.core.tmdb.discoverWatchlistJson
import kotlinx.coroutines.sync.withLock
import com.eclipsevault.droplet.core.tmdb.TmdbEpisodeUi
import com.eclipsevault.droplet.core.tmdb.TmdbFullLookupState
import com.eclipsevault.droplet.core.tmdb.TmdbLookupState
import com.eclipsevault.droplet.core.tmdb.TmdbMediaFullDetails
import com.eclipsevault.droplet.core.tmdb.TmdbMediaUi
import com.eclipsevault.droplet.core.torrent.CreateTorrentRequest
import com.eclipsevault.droplet.core.torrent.FilePriorityLevel
import com.eclipsevault.droplet.core.torrent.ParsedTorrentFilePreview
import com.eclipsevault.droplet.core.torrent.SessionStatsUi
import com.eclipsevault.droplet.core.torrent.TorrentDetailsUi
import com.eclipsevault.droplet.core.torrent.TorrentFileItem
import com.eclipsevault.droplet.core.torrent.TorrentFilter
import com.eclipsevault.droplet.core.torrent.TorrentItemUi
import com.eclipsevault.droplet.core.torrent.TorrentSort
import com.eclipsevault.droplet.core.torrent.TorrentState
import com.eclipsevault.droplet.data.db.CategoryEntity
import com.eclipsevault.droplet.data.db.RssArticleEntity
import com.eclipsevault.droplet.data.db.RssFeedEntity
import com.eclipsevault.droplet.data.settings.DropletSettings
import com.eclipsevault.droplet.data.settings.EncryptionMode
import com.eclipsevault.droplet.data.settings.ProxyTypeOption
import com.eclipsevault.droplet.data.settings.SettingsRepository
import com.eclipsevault.droplet.data.settings.TorrentDetailMode
import com.eclipsevault.droplet.service.TorrentService
import com.eclipsevault.droplet.ui.theme.AppThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class InstalledAppItem(
    val packageName: String,
    val label: String,
    val icon: Drawable?
)

data class MagnetMetadataFetchState(
    val infoHash: String,
    val magnetUri: String,
    val displayName: String,
    val saveDirPath: String,
    val customName: String,
    val sequential: Boolean,
    val startImmediately: Boolean,
    val category: String = "",
    val skipHashCheck: Boolean = false,
    val safExportTreeUri: String = ""
)

class DropletViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as DropletApplication
    private val engine = app.torrentEngine
    private val repository = app.torrentRepository
    private val settingsRepo = app.settingsRepository
    private val tmdbClient = app.tmdbClient
    private val rssManager = app.rssManager
    private val searchClient = app.torrentSearchClient
    private val streamServer = app.torrentStreamServer
    private val rssHistory = app.getSharedPreferences("rss_queue_history", Context.MODE_PRIVATE)
    private val rssAutoQueueLock = kotlinx.coroutines.sync.Mutex()
    val desktopConnected = app.desktopHandoff.connected
    val desktopRetryMessage = app.desktopHandoff.retryMessage
    val desktopHomeQueue = app.desktopHandoff.homeQueue
    private val _retryingDesktop = MutableStateFlow(false)
    val retryingDesktop = _retryingDesktop.asStateFlow()
    private val _desktopActionPending = MutableStateFlow<String?>(null)
    val desktopActionPending = _desktopActionPending.asStateFlow()

    fun retryDesktopConnection() {
        if (!app.desktopHandoff.isPaired || !_retryingDesktop.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                app.desktopHandoff.retryNow()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                _snackbarMessage.tryEmit(failure.message ?: "Could not reconnect to Droplet PC")
            } finally {
                _retryingDesktop.value = false
            }
        }
    }

    fun controlDesktopTransfer(id: String, action: DesktopJobAction) {
        if (!_desktopActionPending.compareAndSet(null, id)) return
        viewModelScope.launch {
            try {
                app.desktopHandoff.control(id, action)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                _snackbarMessage.tryEmit(failure.message ?: "Could not control the PC transfer")
            } finally {
                try { refreshDesktopQueue() } finally { _desktopActionPending.value = null }
            }
        }
    }

    private suspend fun refreshDesktopQueue() {
        try {
            app.desktopHandoff.jobs()
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // DesktopHandoff clears the authorized queue when the connection is lost.
        }
    }

    suspend fun monitorDesktopConnection() {
        while (kotlinx.coroutines.currentCoroutineContext().isActive) {
            if (!_retryingDesktop.value) {
                try { app.desktopHandoff.poll() }
                catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                catch (_: Exception) { /* The shared retry task owns recovery. */ }
            }
            delay(4_000)
        }
    }
    val playback = DropletPlayback(app)
    val storageOperations = engine.storageOperations
    private var playbackPlaylist: List<TorrentFileItem> = emptyList()
    private var activePlaybackFile: TorrentFileItem? = null
    private var playbackRequest = 0
    private val _musicPlaylist = MutableStateFlow<List<TorrentFileItem>>(emptyList())
    val musicPlaylist = _musicPlaylist.asStateFlow()
    private var playbackTorrentHash: String? = null
    private val _nextEpisodeAvailable = MutableStateFlow(false)
    val nextEpisodeAvailable = _nextEpisodeAvailable.asStateFlow()

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _settingsLoaded = MutableStateFlow(false)
    val settingsLoaded: StateFlow<Boolean> = _settingsLoaded.asStateFlow()

    val settings: StateFlow<DropletSettings> = settingsRepo.settingsFlow
        .onEach { loaded ->
            tmdbClient.setCustomApiKey(loaded.tmdbApiKey)
            _settingsLoaded.value = true
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = DropletSettings()
        )

    val sessionStats: StateFlow<SessionStatsUi> = engine.sessionStats
    val selectedDetails: StateFlow<TorrentDetailsUi?> = engine.selectedDetails

    val categories = repository.observeCategories()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val rssFeeds = repository.observeRssFeeds()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val rssArticles = repository.observeAllRssArticles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val unreadRssCount: StateFlow<Int> = rssArticles
        .map { list -> list.count { !it.isRead } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val bannedPeers = repository.observeBannedPeers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedFilter = MutableStateFlow(TorrentFilter.ALL)
    val selectedFilter: StateFlow<TorrentFilter> = _selectedFilter.asStateFlow()

    private val _selectedCategoryFilter = MutableStateFlow("")
    val selectedCategoryFilter: StateFlow<String> = _selectedCategoryFilter.asStateFlow()

    private val _selectedSort = MutableStateFlow(TorrentSort.DATE_ADDED)
    val selectedSort: StateFlow<TorrentSort> = _selectedSort.asStateFlow()

    private val _selectedHashes = MutableStateFlow<Set<String>>(emptySet())
    val selectedHashes: StateFlow<Set<String>> = _selectedHashes.asStateFlow()

    private val _pendingTorrentPreview = MutableStateFlow<ParsedTorrentFilePreview?>(null)
    val pendingTorrentPreview: StateFlow<ParsedTorrentFilePreview?> = _pendingTorrentPreview.asStateFlow()

    private val _pendingMagnetInput = MutableStateFlow<String?>(null)
    val pendingMagnetInput: StateFlow<String?> = _pendingMagnetInput.asStateFlow()

    private val _pendingMagnetFetch = MutableStateFlow<MagnetMetadataFetchState?>(null)
    val pendingMagnetFetch: StateFlow<MagnetMetadataFetchState?> = _pendingMagnetFetch.asStateFlow()

    private var stagedMagnetCustomName: String = ""
    private var stagedMagnetDefaultSequential: Boolean = false
    private var stagedMagnetDefaultStartNow: Boolean = true
    private var stagedMagnetDefaultSavePath: String = ""
    private var stagedMagnetDefaultCategory: String = ""
    private var stagedMagnetSkipHashCheck: Boolean = false
    private var stagedMagnetSafTreeUri: String = ""

    private val _clipboardPromptMagnet = MutableStateFlow<String?>(null)
    val clipboardPromptMagnet: StateFlow<String?> = _clipboardPromptMagnet.asStateFlow()
    private var lastDismissedClipboardText: String? = null

    private val _isCreatingTorrent = MutableStateFlow(false)
    val isCreatingTorrent: StateFlow<Boolean> = _isCreatingTorrent.asStateFlow()

    private val _createdTorrentFile = MutableStateFlow<File?>(null)
    val createdTorrentFile: StateFlow<File?> = _createdTorrentFile.asStateFlow()

    private val _createdTorrentMagnet = MutableStateFlow<String?>(null)
    val createdTorrentMagnet: StateFlow<String?> = _createdTorrentMagnet.asStateFlow()

    private val _tmdbState = MutableStateFlow<TmdbLookupState>(TmdbLookupState.Idle)
    val tmdbState: StateFlow<TmdbLookupState> = _tmdbState.asStateFlow()

    private val _tmdbFullState = MutableStateFlow<TmdbFullLookupState>(TmdbFullLookupState.Idle)
    val tmdbFullState: StateFlow<TmdbFullLookupState> = _tmdbFullState.asStateFlow()


    private val _watchedInfoHash = MutableStateFlow<String?>(null)

    private val _seasonEpisodes = MutableStateFlow<Map<Int, List<TmdbEpisodeUi>>>(emptyMap())
    val seasonEpisodes: StateFlow<Map<Int, List<TmdbEpisodeUi>>> = _seasonEpisodes.asStateFlow()

    private val _loadingSeason = MutableStateFlow<Int?>(null)
    val loadingSeason: StateFlow<Int?> = _loadingSeason.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val episodeMappings: StateFlow<Map<Int, Pair<Int, Int>>> = _watchedInfoHash
        .flatMapLatest { hash ->
            if (hash.isNullOrBlank()) {
                flowOf(emptyMap())
            } else {
                repository.observeEpisodeMappings(hash).map { rows ->
                    rows.associate { it.fileIndex to (it.seasonNumber to it.episodeNumber) }
                }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyMap()
        )

    private val _refreshingRssFeedId = MutableStateFlow<Long?>(null)
    val refreshingRssFeedId: StateFlow<Long?> = _refreshingRssFeedId.asStateFlow()

    private val _isRefreshingAllRss = MutableStateFlow(false)
    val isRefreshingAllRss: StateFlow<Boolean> = _isRefreshingAllRss.asStateFlow()

    private val _searchResults = MutableStateFlow<List<SearchResultUi>>(emptyList())
    val searchResults: StateFlow<List<SearchResultUi>> = _searchResults.asStateFlow()

    private val _isSearchingTorrents = MutableStateFlow(false)
    val isSearchingTorrents: StateFlow<Boolean> = _isSearchingTorrents.asStateFlow()

    private val _torrentSearchError = MutableStateFlow<String?>(null)
    val torrentSearchError: StateFlow<String?> = _torrentSearchError.asStateFlow()

    private val _torrentSearchSource = MutableStateFlow(TorrentSearchSource.ALL)
    val torrentSearchSource: StateFlow<TorrentSearchSource> = _torrentSearchSource.asStateFlow()

    private val _diagnosticsReport = MutableStateFlow<NetworkDiagnosticsReport?>(null)
    val diagnosticsReport: StateFlow<NetworkDiagnosticsReport?> = _diagnosticsReport.asStateFlow()

    private val _isRunningDiagnostics = MutableStateFlow(false)
    val isRunningDiagnostics: StateFlow<Boolean> = _isRunningDiagnostics.asStateFlow()

    private val _proxyTestResult = MutableStateFlow<String?>(null)
    val proxyTestResult: StateFlow<String?> = _proxyTestResult.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppItem>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppItem>> = _installedApps.asStateFlow()

    private val _snackbarMessage = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val snackbarMessage = _snackbarMessage.asSharedFlow()

    private var tmdbLookupJob: kotlinx.coroutines.Job? = null
    private var tmdbFullJob: kotlinx.coroutines.Job? = null
    private var tmdbSeasonJob: kotlinx.coroutines.Job? = null
    private var lastLoadedTmdbHash: String? = null
    private var lastLoadedTmdbFileCount: Int = 0

    val isQueueEmpty: StateFlow<Boolean> = combine(engine.torrents, repository.observeTorrents()) { live, saved ->
        live.isEmpty() && saved.isEmpty()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val filteredTorrents: StateFlow<List<TorrentItemUi>> = combine(
        engine.torrents,
        _searchQuery,
        _selectedFilter,
        _selectedCategoryFilter,
        _selectedSort
    ) { list, query, filter, catFilter, sort ->
        val searched = if (query.isBlank()) list else {
            list.filter {
                it.name.contains(query, ignoreCase = true) ||
                    it.infoHash.contains(query, ignoreCase = true) ||
                    it.category.contains(query, ignoreCase = true)
            }
        }
        val byCategory = if (catFilter.isBlank()) searched else {
            searched.filter { it.category.equals(catFilter, ignoreCase = true) }
        }
        val filtered = when (filter) {
            TorrentFilter.ALL -> byCategory
            TorrentFilter.DOWNLOADING -> byCategory.filter {
                it.state == TorrentState.DOWNLOADING ||
                    it.state == TorrentState.METADATA ||
                    it.state == TorrentState.CHECKING ||
                    it.state == TorrentState.ALLOCATING
            }
            TorrentFilter.SEEDING -> byCategory.filter {
                it.state == TorrentState.SEEDING || it.state == TorrentState.FINISHED
            }
            TorrentFilter.QUEUED -> byCategory.filter { it.state == TorrentState.QUEUED }
            TorrentFilter.PAUSED -> byCategory.filter { it.state == TorrentState.PAUSED }
            TorrentFilter.ERROR -> byCategory.filter { it.state == TorrentState.ERROR }
        }
        when (sort) {
            TorrentSort.QUEUE_POSITION -> filtered.sortedWith(
                compareBy<TorrentItemUi> { if (it.queuePosition >= 0) it.queuePosition else Int.MAX_VALUE }
                    .thenByDescending { it.addedAtMillis }
            )
            TorrentSort.DATE_ADDED -> filtered.sortedByDescending { it.addedAtMillis }
            TorrentSort.NAME -> filtered.sortedBy { it.name.lowercase() }
            TorrentSort.PROGRESS -> filtered.sortedByDescending { it.progress }
            TorrentSort.SIZE -> filtered.sortedByDescending { it.totalSizeBytes }
            TorrentSort.DOWNLOAD_SPEED -> filtered.sortedByDescending { it.downloadSpeedBytes }
            TorrentSort.UPLOAD_SPEED -> filtered.sortedByDescending { it.uploadSpeedBytes }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    init {
        viewModelScope.launch {
            engine.storageMessages.collect { _snackbarMessage.emit(it) }
        }
        preloadConfiguredShortcutApp()
        observeStagedMagnetMetadata()
    }

    private fun observeStagedMagnetMetadata() {
        viewModelScope.launch {
            engine.stagedMagnetPreview.collect { preview ->
                val activeFetch = _pendingMagnetFetch.value
                if (preview != null && activeFetch != null && preview.infoHash == activeFetch.infoHash) {
                    stagedMagnetCustomName = activeFetch.customName
                    stagedMagnetDefaultSequential = activeFetch.sequential
                    stagedMagnetDefaultStartNow = activeFetch.startImmediately
                    stagedMagnetDefaultSavePath = activeFetch.saveDirPath
                    stagedMagnetDefaultCategory = activeFetch.category
                    stagedMagnetSkipHashCheck = activeFetch.skipHashCheck
                    stagedMagnetSafTreeUri = activeFetch.safExportTreeUri
                    _pendingMagnetFetch.value = null
                    _pendingTorrentPreview.value = preview
                }
            }
        }
    }

    private fun preloadConfiguredShortcutApp() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val pkg = settingsRepo.settingsFlow.first().customAppPackage
                if (pkg.isBlank()) return@launch
                val pm = app.packageManager
                val appInfo = pm.getApplicationInfo(pkg, 0)
                val label = runCatching { pm.getApplicationLabel(appInfo).toString() }
                    .getOrNull().orEmpty().ifBlank { pkg }
                val icon = runCatching { pm.getApplicationIcon(appInfo) }.getOrNull()
                if (_installedApps.value.isEmpty()) {
                    _installedApps.value = listOf(InstalledAppItem(pkg, label, icon))
                }
            }
        }
    }

    fun onAppForegrounded() {
        viewModelScope.launch(Dispatchers.IO) {
            val serviceStarted = TorrentService.start(app)
            if (!serviceStarted) {
                val currentSettings = runCatching { settingsRepo.settingsFlow.first() }
                    .getOrDefault(DropletSettings())
                engine.start(currentSettings)
            } else {
                delay(600L)
                if (!engine.isSessionRunning()) {
                    val currentSettings = runCatching { settingsRepo.settingsFlow.first() }
                        .getOrDefault(DropletSettings())
                    engine.start(currentSettings)
                }
            }
        }
    }

    fun checkClipboardForMagnet() {
        if (!settings.value.clipboardAutoDetect) return
        val cm = app.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val clip = runCatching { cm.primaryClip }.getOrNull() ?: return
        if (clip.itemCount <= 0) return
        val raw = runCatching { clip.getItemAt(0).coerceToText(app)?.toString()?.trim() }.getOrNull()
        if (raw.isNullOrBlank()) return
        if (raw == lastDismissedClipboardText) return

        val firstLine = raw.lines().firstOrNull { it.isNotBlank() }?.trim() ?: return
        val isMagnetOrHash = firstLine.startsWith("magnet:", ignoreCase = true) ||
            firstLine.matches(Regex("^[a-fA-F0-9]{40}$")) ||
            firstLine.matches(Regex("^[a-zA-Z2-7]{32}$"))
        if (!isMagnetOrHash) return

        val normalized = Formatters.normalizeMagnetOrHash(firstLine) ?: return
        val hash = Regex("[?&]xt=urn:btih:([a-zA-Z0-9]+)", RegexOption.IGNORE_CASE)
            .find(normalized)?.groupValues?.getOrNull(1)?.lowercase()
        val alreadyQueued = hash != null && engine.torrents.value.any { it.infoHash.equals(hash, ignoreCase = true) }
        if (alreadyQueued) return

        _clipboardPromptMagnet.value = raw
    }

    fun dismissClipboardPrompt() {
        lastDismissedClipboardText = _clipboardPromptMagnet.value
        _clipboardPromptMagnet.value = null
    }

    fun acceptClipboardPrompt() {
        val raw = _clipboardPromptMagnet.value ?: return
        lastDismissedClipboardText = raw
        _clipboardPromptMagnet.value = null
        openAddMagnet(raw)
    }

    fun loadInstalledApps() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val pm = app.packageManager
                val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                }
                val resolved = pm.queryIntentActivities(launcherIntent, 0)
                val apps = resolved
                    .mapNotNull { info ->
                        val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                        if (pkg == app.packageName) return@mapNotNull null
                        val label = runCatching { info.loadLabel(pm)?.toString() }.getOrNull().orEmpty().ifBlank { pkg }
                        val icon = runCatching { info.loadIcon(pm) }.getOrNull()
                        InstalledAppItem(packageName = pkg, label = label, icon = icon)
                    }
                    .distinctBy { it.packageName }
                    .sortedBy { it.label.lowercase() }
                _installedApps.value = apps
            }
        }
    }

    fun setCustomNavApp(packageName: String, label: String) {
        viewModelScope.launch {
            settingsRepo.update { prefs ->
                prefs[SettingsRepository.KEY_CUSTOM_APP_PACKAGE] = packageName
                prefs[SettingsRepository.KEY_CUSTOM_APP_LABEL] = label
            }
            if (packageName.isBlank()) {
                _snackbarMessage.tryEmit("Custom nav shortcut cleared")
            } else {
                _snackbarMessage.tryEmit("Nav button linked to $label")
            }
        }
    }

    fun setSearchQuery(q: String) {
        _searchQuery.value = q
    }

    fun setFilter(filter: TorrentFilter) {
        _selectedFilter.value = filter
    }

    fun setCategoryFilter(category: String) {
        _selectedCategoryFilter.value = category
    }

    fun setSort(sort: TorrentSort) {
        _selectedSort.value = sort
    }

    fun toggleSelection(infoHash: String) {
        val current = _selectedHashes.value
        _selectedHashes.value = if (current.contains(infoHash)) current - infoHash else current + infoHash
    }

    fun clearSelection() {
        _selectedHashes.value = emptySet()
    }

    fun selectAllVisible() {
        _selectedHashes.value = filteredTorrents.value.map { it.infoHash }.toSet()
    }

    fun batchPauseSelected() {
        _selectedHashes.value.forEach { engine.pauseTorrent(it) }
        clearSelection()
    }

    fun batchResumeSelected() {
        _selectedHashes.value.forEach { engine.resumeTorrent(it) }
        clearSelection()
    }

    fun batchAssignCategory(category: String) {
        val selected = _selectedHashes.value.toList()
        selected.forEach { engine.assignCategory(it, category) }
        clearSelection()
        if (selected.isNotEmpty()) {
            _snackbarMessage.tryEmit(
                if (category.isBlank()) "Cleared category on ${selected.size} torrents"
                else "Assigned ${selected.size} torrents to $category"
            )
        }
    }

    fun batchDeleteSelected(deleteFiles: Boolean) {
        _selectedHashes.value.forEach { engine.removeTorrent(it, deleteFiles) }
        clearSelection()
    }

    fun openAddMagnet(prefill: String? = null) {
        _pendingMagnetInput.value = prefill ?: ""
    }

    fun dismissAddMagnet() {
        _pendingMagnetInput.value = null
    }

    fun addTorrentFromInput(
        rawInput: String,
        customSavePath: String?,
        customName: String?,
        sequential: Boolean,
        startImmediately: Boolean,
        selectFilesBeforeDownload: Boolean = false,
        category: String = "",
        skipHashCheck: Boolean = false
    ) {
        val lines = rawInput.lines()
            .map { it.trim() }
            .filter { it.isNotBlank() }

        if (lines.isEmpty()) {
            _snackbarMessage.tryEmit("Enter a valid magnet URI, http(s) .torrent URL, or infohash")
            return
        }

        if (lines.size > 1) {
            val resolved = resolveDestinationTarget(customSavePath, category)
            viewModelScope.launch {
                var added = 0
                var merged = 0
                var failed = 0
                for (line in lines) {
                    if (line.startsWith("http://", ignoreCase = true) ||
                        line.startsWith("https://", ignoreCase = true)
                    ) {
                        val bytes = rssManager.downloadTorrentFile(line).getOrNull()
                        if (bytes != null) {
                            engine.addTorrentBytes(
                                bytes = bytes,
                                saveDir = resolved.saveDir,
                                selectedFileIndices = null,
                                sequential = sequential,
                                startImmediately = startImmediately,
                                category = category,
                                skipHashCheck = skipHashCheck,
                                safExportTreeUri = resolved.safTreeUri,
                                finalTargetDir = resolved.finalTargetDir
                            ).onSuccess { outcome ->
                                if (outcome.mergedExisting) merged++ else added++
                            }.onFailure { failed++ }
                        } else {
                            failed++
                        }
                    } else {
                        val normalized = Formatters.normalizeMagnetOrHash(line)
                        if (normalized != null) {
                            engine.addMagnet(
                                magnetUri = normalized,
                                saveDir = resolved.saveDir,
                                sequential = sequential,
                                startImmediately = startImmediately,
                                customName = null,
                                category = category,
                                skipHashCheck = skipHashCheck,
                                safExportTreeUri = resolved.safTreeUri,
                                finalTargetDir = resolved.finalTargetDir
                            ).onSuccess { outcome ->
                                if (outcome.mergedExisting) merged++ else added++
                            }.onFailure { failed++ }
                        } else {
                            failed++
                        }
                    }
                }
                _pendingMagnetInput.value = null
                _snackbarMessage.tryEmit(
                    buildString {
                        append("Batch complete: $added added")
                        if (merged > 0) append(", $merged merged")
                        if (failed > 0) append(", $failed failed")
                    }
                )
            }
            return
        }

        val trimmed = lines.first()
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            stagedMagnetDefaultCategory = category
            stagedMagnetSkipHashCheck = skipHashCheck
            fetchAndPreviewRemoteTorrent(trimmed)
            return
        }

        val normalized = Formatters.normalizeMagnetOrHash(trimmed)
        if (normalized == null) {
            _snackbarMessage.tryEmit("Enter a valid magnet URI, http(s) .torrent URL, or infohash")
            return
        }
        val resolved = resolveDestinationTarget(customSavePath, category)
        if (selectFilesBeforeDownload) {
            viewModelScope.launch {
                engine.stageMagnetForFileSelection(normalized, resolved.saveDir)
                    .onSuccess { hashHex ->
                        val fallbackLabel = customName?.takeIf { it.isNotBlank() }
                            ?: Regex("[?&]dn=([^&]+)", RegexOption.IGNORE_CASE)
                                .find(normalized)?.groupValues?.getOrNull(1)
                                ?.let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrNull() }
                            ?: hashHex
                        _pendingMagnetInput.value = null
                        _pendingMagnetFetch.value = MagnetMetadataFetchState(
                            infoHash = hashHex,
                            magnetUri = normalized,
                            displayName = fallbackLabel,
                            saveDirPath = resolved.saveDir.absolutePath,
                            customName = customName?.trim().orEmpty(),
                            sequential = sequential,
                            startImmediately = startImmediately,
                            category = category,
                            skipHashCheck = skipHashCheck,
                            safExportTreeUri = resolved.safTreeUri
                        )
                    }
                    .onFailure {
                        _snackbarMessage.tryEmit("Unable to inspect magnet: ${it.message}")
                    }
            }
            return
        }

        viewModelScope.launch {
            engine.addMagnet(
                magnetUri = normalized,
                saveDir = resolved.saveDir,
                sequential = sequential,
                startImmediately = startImmediately,
                customName = customName,
                category = category,
                skipHashCheck = skipHashCheck,
                safExportTreeUri = resolved.safTreeUri,
                finalTargetDir = resolved.finalTargetDir
            ).onSuccess { outcome ->
                _pendingMagnetInput.value = null
                _snackbarMessage.tryEmit(
                    when {
                        outcome.mergedExisting ->
                            "Already in queue (${outcome.mergedTrackerCount} trackers merged)"
                        startImmediately -> "Magnet queued in Droplet"
                        else -> "Magnet added (paused)"
                    }
                )
            }.onFailure {
                _snackbarMessage.tryEmit("Failed to add magnet: ${it.message}")
            }
        }
    }

    fun cancelMagnetMetadataFetch() {
        val current = _pendingMagnetFetch.value ?: return
        _pendingMagnetFetch.value = null
        engine.cancelStagedMagnet(current.infoHash)
    }

    fun skipMagnetFileSelectionAndAdd() {
        val current = _pendingMagnetFetch.value ?: return
        _pendingMagnetFetch.value = null
        val resolved = resolveDestinationTarget(current.saveDirPath, current.category)
        viewModelScope.launch {
            engine.promoteStagedMagnetToNormal(
                infoHash = current.infoHash,
                magnetUri = current.magnetUri,
                saveDir = resolved.saveDir,
                sequential = current.sequential,
                startImmediately = current.startImmediately,
                customName = current.customName.takeIf { it.isNotBlank() },
                category = current.category
            ).onSuccess { outcome ->
                _snackbarMessage.tryEmit(
                    when {
                        outcome.mergedExisting ->
                            "Already in queue (${outcome.mergedTrackerCount} trackers merged)"
                        current.startImmediately -> "Magnet queued in Droplet"
                        else -> "Magnet added (paused)"
                    }
                )
            }.onFailure {
                _snackbarMessage.tryEmit("Failed to queue magnet: ${it.message}")
            }
        }
    }

    fun fetchAndPreviewRemoteTorrent(url: String) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder().url(url.trim()).get().build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    resp.body?.bytes() ?: error("Empty response body")
                }
            }.onSuccess { bytes ->
                engine.parseTorrentBytes(bytes)
                    .onSuccess { preview ->
                        _pendingMagnetInput.value = null
                        _pendingTorrentPreview.value = preview
                    }
                    .onFailure { err ->
                        _snackbarMessage.tryEmit("URL did not return a valid .torrent file: ${err.message}")
                    }
            }.onFailure { err ->
                _snackbarMessage.tryEmit("Failed to fetch torrent URL: ${err.message}")
            }
        }
    }

    fun handleIncomingTorrentUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("Unable to read selected file")
            }.onSuccess { bytes ->
                engine.parseTorrentBytes(bytes)
                    .onSuccess { preview -> _pendingTorrentPreview.value = preview }
                    .onFailure { _snackbarMessage.tryEmit("Invalid .torrent file: ${it.message}") }
            }.onFailure {
                _snackbarMessage.tryEmit("Could not open file: ${it.message}")
            }
        }
    }

    fun handleBatchIncomingInputs(uris: List<Uri>, sharedText: String?) {
        if (uris.size == 1 && sharedText.isNullOrBlank()) {
            handleIncomingTorrentUri(uris.first())
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            var added = 0
            var merged = 0
            var failed = 0
            val s = settings.value
            val resolved = resolveDestinationTarget(null, "")
            for (uri in uris) {
                val bytes = runCatching {
                    app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                }.getOrNull()
                if (bytes != null) {
                    engine.addTorrentBytes(
                        bytes = bytes,
                        saveDir = resolved.saveDir,
                        selectedFileIndices = null,
                        sequential = s.sequentialByDefault,
                        startImmediately = true,
                        safExportTreeUri = resolved.safTreeUri,
                        finalTargetDir = resolved.finalTargetDir
                    ).onSuccess { outcome ->
                        if (outcome.mergedExisting) merged++ else added++
                    }.onFailure { failed++ }
                } else {
                    failed++
                }
            }
            if (!sharedText.isNullOrBlank()) {
                val lines = sharedText.lines().map { it.trim() }.filter { it.isNotBlank() }
                if (lines.size == 1 && uris.isEmpty()) {
                    openAddMagnet(lines.first())
                    return@launch
                }
                for (line in lines) {
                    val normalized = Formatters.normalizeMagnetOrHash(line)
                    if (normalized != null) {
                        engine.addMagnet(
                            magnetUri = normalized,
                            saveDir = resolved.saveDir,
                            sequential = s.sequentialByDefault,
                            startImmediately = true,
                            safExportTreeUri = resolved.safTreeUri,
                            finalTargetDir = resolved.finalTargetDir
                        ).onSuccess { outcome ->
                            if (outcome.mergedExisting) merged++ else added++
                        }.onFailure { failed++ }
                    }
                }
            }
            if (added > 0 || merged > 0 || failed > 0) {
                _snackbarMessage.tryEmit(
                    buildString {
                        append("Imported $added torrents")
                        if (merged > 0) append(", $merged merged")
                        if (failed > 0) append(", $failed failed")
                    }
                )
            }
        }
    }

    fun dismissTorrentPreview() {
        val current = _pendingTorrentPreview.value
        _pendingTorrentPreview.value = null
        if (current?.isStagedMagnet == true) {
            engine.cancelStagedMagnet(current.infoHash)
        }
    }

    fun previewInitialSavePath(preview: ParsedTorrentFilePreview): String {
        return if (preview.isStagedMagnet && stagedMagnetDefaultSavePath.isNotBlank()) {
            stagedMagnetDefaultSavePath
        } else {
            settings.value.defaultSaveTreeUri.takeIf { it.isNotBlank() } ?: settings.value.defaultSavePath
        }
    }

    fun previewInitialSequential(preview: ParsedTorrentFilePreview): Boolean {
        return if (preview.isStagedMagnet) stagedMagnetDefaultSequential else settings.value.sequentialByDefault
    }

    fun previewInitialStartNow(preview: ParsedTorrentFilePreview): Boolean {
        return if (preview.isStagedMagnet) stagedMagnetDefaultStartNow else true
    }

    fun previewInitialCategory(preview: ParsedTorrentFilePreview): String {
        return if (preview.isStagedMagnet) stagedMagnetDefaultCategory else stagedMagnetDefaultCategory
    }

    fun confirmAddTorrentPreview(
        preview: ParsedTorrentFilePreview,
        customSavePath: String?,
        selectedIndices: Set<Int>,
        sequential: Boolean,
        startImmediately: Boolean,
        category: String = "",
        skipHashCheck: Boolean = false
    ) {
        val resolved = resolveDestinationTarget(customSavePath, category)
        viewModelScope.launch {
            if (preview.isStagedMagnet) {
                val custom = stagedMagnetCustomName.takeIf { it.isNotBlank() }
                engine.finalizeStagedMagnetSelection(
                    infoHash = preview.infoHash,
                    magnetUri = preview.magnetUri,
                    saveDir = resolved.saveDir,
                    selectedFileIndices = selectedIndices,
                    sequential = sequential,
                    startImmediately = startImmediately,
                    customName = custom,
                    category = category,
                    skipHashCheck = skipHashCheck || stagedMagnetSkipHashCheck,
                    safExportTreeUri = resolved.safTreeUri
                ).onSuccess {
                    _pendingTorrentPreview.value = null
                    _snackbarMessage.tryEmit(
                        if (startImmediately) "Added ${custom ?: preview.name}" else "Added ${custom ?: preview.name} (paused)"
                    )
                }.onFailure {
                    _snackbarMessage.tryEmit("Add failed: ${it.message}")
                }
            } else {
                engine.addTorrentBytes(
                    bytes = preview.rawBytes,
                    saveDir = resolved.saveDir,
                    selectedFileIndices = selectedIndices,
                    sequential = sequential,
                    startImmediately = startImmediately,
                    category = category,
                    skipHashCheck = skipHashCheck,
                    safExportTreeUri = resolved.safTreeUri,
                    finalTargetDir = resolved.finalTargetDir
                ).onSuccess { outcome ->
                    _pendingTorrentPreview.value = null
                    _snackbarMessage.tryEmit(
                        when {
                            outcome.mergedExisting ->
                                "Already in queue (${outcome.mergedTrackerCount} trackers merged)"
                            startImmediately -> "Added ${preview.name}"
                            else -> "Added ${preview.name} (paused)"
                        }
                    )
                }.onFailure {
                    _snackbarMessage.tryEmit("Add failed: ${it.message}")
                }
            }
        }
    }

    fun createTorrentFromUri(
        sourceUri: Uri,
        trackersText: String,
        webSeedsText: String,
        comment: String,
        pieceSizeBytes: Int,
        isPrivate: Boolean,
        seedAfterCreate: Boolean
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            _isCreatingTorrent.value = true
            runCatching {
                val stagingRoot = File(app.filesDir, "created_staging").apply {
                    if (exists()) deleteRecursively()
                    mkdirs()
                }
                val fileName = queryDisplayName(sourceUri) ?: "torrent_payload"
                val targetFile = File(stagingRoot, fileName)
                app.contentResolver.openInputStream(sourceUri)?.use { input ->
                    targetFile.outputStream().use { out -> input.copyTo(out) }
                } ?: error("Could not read selected source file")

                val outDir = File(app.filesDir, "created_torrents").apply { mkdirs() }
                val outTorrent = File(outDir, "${fileName.substringBeforeLast('.')}.torrent")
                val trackers = trackersText.lines().map { it.trim() }.filter { it.isNotEmpty() }
                val webSeeds = webSeedsText.lines().map { it.trim() }.filter { it.isNotEmpty() }

                val outFile = engine.createTorrent(
                    CreateTorrentRequest(
                        sourceDirOrFile = targetFile,
                        outputTorrentFile = outTorrent,
                        trackers = trackers,
                        webSeeds = webSeeds,
                        comment = comment.trim(),
                        pieceSizeBytes = pieceSizeBytes,
                        isPrivate = isPrivate,
                        seedAfterCreate = seedAfterCreate
                    )
                ).getOrThrow()
                outFile to buildCreatedMagnetUri(outFile, trackers)
            }.onSuccess { (file, magnet) ->
                _createdTorrentFile.value = file
                _createdTorrentMagnet.value = magnet
                _snackbarMessage.tryEmit("Created ${file.name}")
            }.onFailure { err ->
                _snackbarMessage.tryEmit("Creation failed: ${err.message}")
            }
            _isCreatingTorrent.value = false
        }
    }

    fun createTorrentFromTreeUri(
        treeUri: Uri,
        trackersText: String,
        webSeedsText: String,
        comment: String,
        pieceSizeBytes: Int,
        isPrivate: Boolean,
        seedAfterCreate: Boolean
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            _isCreatingTorrent.value = true
            runCatching {
                StorageUtils.takePersistableTreePermission(app, treeUri)
                val stagingRoot = File(app.filesDir, "created_staging")
                val stagedDir = StorageUtils.copySafTreeToLocalDir(app, treeUri, stagingRoot).getOrThrow()
                val outDir = File(app.filesDir, "created_torrents").apply { mkdirs() }
                val baseName = stagedDir.name.ifBlank { "shared_folder" }
                val outTorrent = File(outDir, "$baseName.torrent")
                val trackers = trackersText.lines().map { it.trim() }.filter { it.isNotEmpty() }
                val webSeeds = webSeedsText.lines().map { it.trim() }.filter { it.isNotEmpty() }

                val outFile = engine.createTorrent(
                    CreateTorrentRequest(
                        sourceDirOrFile = stagedDir,
                        outputTorrentFile = outTorrent,
                        trackers = trackers,
                        webSeeds = webSeeds,
                        comment = comment.trim(),
                        pieceSizeBytes = pieceSizeBytes,
                        isPrivate = isPrivate,
                        seedAfterCreate = seedAfterCreate
                    )
                ).getOrThrow()
                outFile to buildCreatedMagnetUri(outFile, trackers)
            }.onSuccess { (file, magnet) ->
                _createdTorrentFile.value = file
                _createdTorrentMagnet.value = magnet
                _snackbarMessage.tryEmit("Created ${file.name}")
            }.onFailure { err ->
                _snackbarMessage.tryEmit("Folder torrent creation failed: ${err.message}")
            }
            _isCreatingTorrent.value = false
        }
    }

    private fun buildCreatedMagnetUri(torrentFile: File, trackers: List<String>): String? {
        val preview = runCatching { engine.parseTorrentBytes(torrentFile.readBytes()).getOrNull() }.getOrNull()
            ?: return null
        val sb = StringBuilder("magnet:?xt=urn:btih:${preview.infoHash}")
        val dn = runCatching { URLEncoder.encode(preview.name, "UTF-8") }.getOrNull()
        if (!dn.isNullOrBlank()) sb.append("&dn=$dn")
        trackers.forEach { tr ->
            val enc = runCatching { URLEncoder.encode(tr, "UTF-8") }.getOrNull()
            if (!enc.isNullOrBlank()) sb.append("&tr=$enc")
        }
        return sb.toString()
    }

    fun clearCreatedTorrentResult() {
        _createdTorrentFile.value = null
        _createdTorrentMagnet.value = null
    }

    fun exportFileToUri(sourceFile: File, destUri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                app.contentResolver.openOutputStream(destUri)?.use { out ->
                    sourceFile.inputStream().use { input -> input.copyTo(out) }
                } ?: error("Cannot write to destination")
            }.onSuccess {
                _snackbarMessage.tryEmit("Saved ${sourceFile.name}")
            }.onFailure {
                _snackbarMessage.tryEmit("Export failed: ${it.message}")
            }
        }
    }

    fun exportTorrentBytesToUri(infoHash: String, destUri: Uri) {
        val bytes = engine.getTorrentFileBytes(infoHash)
        if (bytes == null) {
            _snackbarMessage.tryEmit("Metadata .torrent file not cached yet")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                app.contentResolver.openOutputStream(destUri)?.use { it.write(bytes) }
                    ?: error("Cannot write destination")
            }.onSuccess {
                _snackbarMessage.tryEmit("Exported .torrent file")
            }.onFailure {
                _snackbarMessage.tryEmit("Export failed: ${it.message}")
            }
        }
    }

    fun importIpFilterFromUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val bytes = app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("Unable to read filter file")
                engine.importIpFilterFile(bytes).getOrThrow()
            }.onSuccess { file ->
                updateSetting { prefs ->
                    prefs[SettingsRepository.KEY_IP_FILTER_PATH] = file.absolutePath
                    prefs[SettingsRepository.KEY_IP_FILTER_ENABLED] = true
                }
                _snackbarMessage.tryEmit("IP filter imported & enabled")
            }.onFailure {
                _snackbarMessage.tryEmit("Failed to import IP filter: ${it.message}")
            }
        }
    }

    // ---- Categories ----
    fun saveCategory(name: String, colorHex: String, savePath: String) {
        val cleanName = name.trim()
        if (cleanName.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            repository.saveCategory(
                CategoryEntity(
                    name = cleanName,
                    colorHex = colorHex.ifBlank { "#2F80ED" },
                    savePath = savePath.trim()
                )
            )
            _snackbarMessage.tryEmit("Saved category $cleanName")
        }
    }

    fun deleteCategory(name: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteCategory(name)
            if (_selectedCategoryFilter.value.equals(name, ignoreCase = true)) {
                _selectedCategoryFilter.value = ""
            }
            _snackbarMessage.tryEmit("Deleted category $name")
        }
    }

    // ---- RSS Feeds ----
    fun saveRssFeed(
        id: Long = 0L,
        title: String,
        url: String,
        autoDownload: Boolean,
        includeRegex: String,
        excludeRegex: String,
        category: String,
        savePath: String
    ) {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            val savedId = repository.saveRssFeed(
                RssFeedEntity(
                    id = id,
                    title = title.trim().ifBlank { cleanUrl },
                    url = cleanUrl,
                    autoDownload = autoDownload,
                    includeRegex = includeRegex.trim(),
                    excludeRegex = excludeRegex.trim(),
                    category = category.trim(),
                    savePath = savePath.trim()
                )
            )
            val savedFeed = repository.getAllRssFeeds().firstOrNull { it.id == savedId }
            if (savedFeed != null) {
                refreshRssFeedInternal(savedFeed)
            }
            _snackbarMessage.tryEmit("Saved RSS feed")
        }
    }

    fun deleteRssFeed(feedId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteRssFeed(feedId)
            _snackbarMessage.tryEmit("RSS feed removed")
        }
    }

    fun refreshRssFeed(feed: RssFeedEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            _refreshingRssFeedId.value = feed.id
            val count = refreshRssFeedInternal(feed)
            _refreshingRssFeedId.value = null
            if (count >= 0) {
                _snackbarMessage.tryEmit("Refreshed ${feed.title}: $count items")
            }
        }
    }

    fun refreshAllRssFeeds() {
        viewModelScope.launch(Dispatchers.IO) {
            _isRefreshingAllRss.value = true
            val feeds = repository.getAllRssFeeds()
            var totalAutoQueued = 0
            feeds.forEach { feed ->
                val res = refreshRssFeedInternal(feed)
                if (res > 0) totalAutoQueued += res
            }
            _isRefreshingAllRss.value = false
            _snackbarMessage.tryEmit(
                if (totalAutoQueued > 0) "Refreshed ${feeds.size} feeds ($totalAutoQueued auto-queued)"
                else "Refreshed ${feeds.size} RSS feeds"
            )
        }
    }

    private suspend fun refreshRssFeedInternal(feed: RssFeedEntity): Int {
        val res = rssManager.fetchFeed(feed.id, feed.url)
        return res.fold(
            onSuccess = { parsed ->
                val existingIds = repository.observeRssArticlesForFeed(feed.id).first()
                    .mapTo(HashSet()) { it.articleId }
                val newArticles = parsed.articles.filter { !existingIds.contains(it.articleId) }
                repository.insertRssArticles(parsed.articles)
                val resolvedTitle = if (feed.title == feed.url && !parsed.feedTitle.isNullOrBlank()) {
                    parsed.feedTitle
                } else feed.title
                repository.saveRssFeed(
                    feed.copy(
                        title = resolvedTitle,
                        lastRefreshedMillis = System.currentTimeMillis(),
                        lastError = null
                    )
                )
                var autoQueued = 0
                if (feed.autoDownload) {
                    newArticles.forEach { art ->
                        if (rssManager.matchesFilters(art.title, feed.includeRegex, feed.excludeRegex)) {
                            val outcome = rssAutoQueueLock.withLock {
                                queueRssArticleInternal(art, feed.category, feed.savePath, automatic = true)
                            }
                            if (outcome != null) {
                                repository.markRssArticleQueued(art.articleId)
                                if (!outcome.mergedExisting) autoQueued++
                            }
                        }
                    }
                }
                autoQueued
            },
            onFailure = { err ->
                repository.saveRssFeed(
                    feed.copy(
                        lastRefreshedMillis = System.currentTimeMillis(),
                        lastError = err.message ?: "Refresh failed"
                    )
                )
                _snackbarMessage.tryEmit("RSS error (${feed.title}): ${err.message}")
                -1
            }
        )
    }

    fun queueRssArticle(article: RssArticleEntity, inspectFiles: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            val feed = repository.getAllRssFeeds().firstOrNull { it.id == article.feedId }
            val url = article.torrentOrMagnetUrl
            if (inspectFiles) {
                if (url.startsWith("magnet:", ignoreCase = true)) {
                    val resolved = resolveDestinationTarget(feed?.savePath, feed?.category.orEmpty())
                    engine.stageMagnetForFileSelection(url, resolved.saveDir).onSuccess { hash ->
                        _pendingMagnetFetch.value = MagnetMetadataFetchState(
                            infoHash = hash,
                            magnetUri = url,
                            displayName = article.title,
                            saveDirPath = resolved.saveDir.absolutePath,
                            customName = "",
                            sequential = settings.value.sequentialByDefault,
                            startImmediately = true,
                            category = feed?.category.orEmpty(),
                            safExportTreeUri = resolved.safTreeUri
                        )
                    }.onFailure {
                        _snackbarMessage.tryEmit("Failed to inspect RSS item: ${it.message}")
                    }
                } else {
                    stagedMagnetDefaultCategory = feed?.category.orEmpty()
                    fetchAndPreviewRemoteTorrent(url)
                }
                repository.setRssArticleRead(article.articleId, true)
                return@launch
            }

            if (queueRssArticleInternal(article, feed?.category.orEmpty(), feed?.savePath.orEmpty()) != null) {
                repository.markRssArticleQueued(article.articleId)
                _snackbarMessage.tryEmit("Queued ${article.title}")
            } else {
                _snackbarMessage.tryEmit("Failed to download ${article.title}")
            }
        }
    }

    private suspend fun queueRssArticleInternal(
        article: RssArticleEntity,
        category: String,
        customSavePath: String,
        automatic: Boolean = false
    ): AddTorrentOutcome? {
        val url = article.torrentOrMagnetUrl.trim()
        val magnetInput = url.startsWith("magnet:", ignoreCase = true)
        val bytes = if (magnetInput) null else rssManager.downloadTorrentFile(url).getOrNull() ?: return null
        val hash = if (magnetInput) engine.magnetInfoHash(url)
        else bytes?.let { engine.parseTorrentBytes(it).getOrNull()?.infoHash }
        if (automatic && hash != null && rssHistory.getBoolean(hash, false)) {
            return AddTorrentOutcome(hash, mergedExisting = true)
        }
        val resolved = resolveDestinationTarget(customSavePath, category)
        val seq = settings.value.sequentialByDefault
        val result = if (bytes == null) {
            engine.addMagnet(
                magnetUri = url,
                saveDir = resolved.saveDir,
                sequential = seq,
                startImmediately = true,
                customName = article.title,
                category = category,
                safExportTreeUri = resolved.safTreeUri,
                finalTargetDir = resolved.finalTargetDir
            ).getOrNull()
        } else {
            engine.addTorrentBytes(
                bytes = bytes,
                saveDir = resolved.saveDir,
                selectedFileIndices = null,
                sequential = seq,
                startImmediately = true,
                category = category,
                safExportTreeUri = resolved.safTreeUri,
                finalTargetDir = resolved.finalTargetDir
            ).getOrNull()
        }
        if (result != null) {
            rssHistory.edit().putBoolean(result.infoHash, true).apply()
            if (hash != null && hash != result.infoHash) rssHistory.edit().putBoolean(hash, true).apply()
        }
        return result
    }

    fun markRssArticleRead(articleId: String, isRead: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.setRssArticleRead(articleId, isRead)
        }
    }

    fun markAllFeedArticlesRead(feedId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.markFeedArticlesRead(feedId)
        }
    }


    private val discoverCatalog = DiscoverCatalog(tmdbClient)
    fun isDiscoverConfigured(savedKey: String): Boolean = tmdbClient.hasCustomCredential(savedKey)
    val discoverShelves = discoverCatalog.shelves
    val discoverWatchlist = settings.map { decodeWatchlist(it.discoverWatchlist) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun toggleDiscoverWatchlist(title: DiscoverTitle) = updateSetting { prefs ->
        val key = SettingsRepository.KEY_DISCOVER_WATCHLIST
        val saved = decodeWatchlist(prefs[key].orEmpty())
        val updated = if (saved.any { it.key == title.key }) saved.filterNot { it.key == title.key }
            else (listOf(title) + saved).take(250)
        prefs[key] = discoverWatchlistJson.encodeToString(updated)
    }

    private fun decodeWatchlist(raw: String): List<DiscoverTitle> =
        if (raw.isBlank()) emptyList() else runCatching {
            discoverWatchlistJson.decodeFromString<List<DiscoverTitle>>(raw)
        }.getOrDefault(emptyList())

    private val recentDiscoverSeeds = kotlinx.coroutines.sync.Mutex()
    private var cachedDiscoverSeeds: Pair<List<Pair<String, String>>, List<DiscoverTitle>>? = null

    suspend fun discoverShelf(id: String, page: Int, watchlist: List<DiscoverTitle>): DiscoverPage {
        val seeds = if (id == "for-you") downloadedDiscoverTitles() else emptyList()
        return discoverCatalog.page(id, page, watchlist, seeds)
    }

    suspend fun refreshDiscover(watchlist: List<DiscoverTitle>) = coroutineScope {
        val permits = Semaphore(4)
        val shelves = discoverShelves.filterNot { it.id == "watchlist" }
        val failed = shelves.map { shelf ->
            async {
                permits.withPermit {
                    try {
                        val seeds = if (shelf.id == "for-you") downloadedDiscoverTitles() else emptyList()
                        discoverCatalog.page(shelf.id, 1, watchlist, seeds, refresh = true)
                        false
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        true
                    }
                }
            }
        }.awaitAll().count { it }
        if (failed > 0) {
            _snackbarMessage.tryEmit("Some Discover collections could not refresh. Saved results are still available.")
        }
    }

    private suspend fun downloadedDiscoverTitles(): List<DiscoverTitle> = recentDiscoverSeeds.withLock {
        val complete = (engine.torrents.value.asSequence().filter { it.progress >= 0.999f && it.totalSizeBytes > 0 }
            .map { it.infoHash to it.name }.toList() +
            repository.getAllTorrents().asSequence().filter { it.progress >= 0.999f && it.totalSizeBytes > 0 }
                .map { it.infoHash to it.name }.toList()).distinct().take(6)
        cachedDiscoverSeeds?.takeIf { it.first == complete && it.second.isNotEmpty() }?.let { return@withLock it.second }
        val titles = complete.mapNotNull { (hash, name) ->
            val cached = repository.getCachedTmdb(hash)?.media
            if (cached != null) DiscoverTitle(cached.id, if (cached.mediaType == "TV Series") "tv" else "movie",
                cached.title, year = cached.releaseDate.take(4), poster = cached.posterUrl, backdrop = cached.backdropUrl)
            else try {
                discoverCatalog.findDownloadedTitle(name)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }
        cachedDiscoverSeeds = complete to titles
        titles
    }

    suspend fun discoverDetails(kind: String, id: Int): TmdbMediaFullDetails = discoverCatalog.details(kind, id)
    suspend fun discoverRelated(kind: String, id: Int): DiscoverPage = discoverCatalog.recommendations(kind, id, 1)

    // ---- Torrent Search ----
    private var torrentSearchJob: kotlinx.coroutines.Job? = null
    var lastSearchQuery: String = ""
        private set

    fun setTorrentSearchSource(source: TorrentSearchSource) {
        _torrentSearchSource.value = source
        if (lastSearchQuery.isNotBlank()) searchTorrents(lastSearchQuery, source)
    }

    private val _unavailableSearchSources = MutableStateFlow<List<String>>(emptyList())
    val unavailableSearchSources = _unavailableSearchSources.asStateFlow()

    fun searchTorrents(query: String, source: TorrentSearchSource = _torrentSearchSource.value) {
        val clean = query.trim()
        if (clean.isBlank()) return
        lastSearchQuery = clean
        _torrentSearchSource.value = source
        torrentSearchJob?.cancel()
        torrentSearchJob = viewModelScope.launch {
            _searchResults.value = emptyList()
            _unavailableSearchSources.value = emptyList()
            _isSearchingTorrents.value = true
            _torrentSearchError.value = null
            try {
                val found = searchClient.search(clean, source)
                _searchResults.value = found.items
                _unavailableSearchSources.value = found.unavailableSources
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                _torrentSearchError.value = failure.message ?: "Search failed."
            } finally {
                _isSearchingTorrents.value = false
            }
        }
    }

    fun addSearchResult(result: SearchResultUi, inspectFiles: Boolean = false) {
        if (inspectFiles) {
            if (result.isMagnet) {
                addTorrentFromInput(
                    rawInput = result.downloadUrl,
                    customSavePath = null,
                    customName = result.title,
                    sequential = settings.value.sequentialByDefault,
                    startImmediately = true,
                    selectFilesBeforeDownload = true
                )
            } else {
                fetchAndPreviewRemoteTorrent(result.downloadUrl)
            }
            return
        }

        viewModelScope.launch(Dispatchers.IO) {
            val resolved = resolveDestinationTarget(null, "")
            val seq = settings.value.sequentialByDefault
            if (result.isMagnet) {
                engine.addMagnet(
                    magnetUri = result.downloadUrl,
                    saveDir = resolved.saveDir,
                    sequential = seq,
                    startImmediately = true,
                    customName = result.title,
                    safExportTreeUri = resolved.safTreeUri,
                    finalTargetDir = resolved.finalTargetDir
                ).onSuccess { outcome ->
                    _snackbarMessage.tryEmit(
                        if (outcome.mergedExisting) "Already in queue (${outcome.mergedTrackerCount} trackers merged)"
                        else "Added ${result.title}"
                    )
                }.onFailure {
                    _snackbarMessage.tryEmit("Failed to add magnet: ${it.message}")
                }
            } else {
                rssManager.downloadTorrentFile(result.downloadUrl)
                    .onSuccess { bytes ->
                        engine.addTorrentBytes(
                            bytes = bytes,
                            saveDir = resolved.saveDir,
                            selectedFileIndices = null,
                            sequential = seq,
                            startImmediately = true,
                            safExportTreeUri = resolved.safTreeUri,
                            finalTargetDir = resolved.finalTargetDir
                        ).onSuccess { outcome ->
                            _snackbarMessage.tryEmit(
                                if (outcome.mergedExisting) "Already in queue (${outcome.mergedTrackerCount} trackers merged)"
                                else "Added ${result.title}"
                            )
                        }.onFailure {
                            _snackbarMessage.tryEmit("Failed adding .torrent: ${it.message}")
                        }
                    }
                    .onFailure {
                        _snackbarMessage.tryEmit("Download failed: ${it.message}")
                    }
            }
        }
    }

    fun findRelatedTorrents(infoHash: String, name: String, onAllowed: () -> Unit) {
        viewModelScope.launch {
            if (!runCatching { engine.maySearchRelatedTorrent(infoHash) }.getOrDefault(false)) {
                _snackbarMessage.tryEmit("Related search requires public torrent metadata.")
                return@launch
            }
            val parsed = com.eclipsevault.droplet.core.tmdb.TorrentMediaParser.parse(name)
            searchTorrents(parsed.cleanTitle.ifBlank { name })
            onAllowed()
        }
    }

    private var swarmMergeJob: kotlinx.coroutines.Job? = null

    fun mergeSwarmPieces(infoHash: String) {
        if (swarmMergeJob?.isActive == true) return
        swarmMergeJob = viewModelScope.launch {
            _snackbarMessage.tryEmit("Checking queued torrents for matching pieces…")
            runCatching { engine.mergeMatchingSwarmPieces(infoHash) }
                .onSuccess { count -> _snackbarMessage.tryEmit(if (count == 0) "No reusable pieces found in the queue." else "Sent " + count + " verified pieces to the torrent engine.") }
                .onFailure { _snackbarMessage.tryEmit(it.message ?: "Swarm merge failed.") }
        }
    }

    // ---- Streaming ----
    fun playTorrentMedia(infoHash: String, file: TorrentFileItem) {
        val key = "$infoHash:${file.index}"
        if (playback.state.value?.key == key) {
            playback.setExpanded(true)
            return
        }
        val files = selectedDetails.value?.takeIf { it.summary.infoHash == infoHash }?.files.orEmpty()
        val audio = StorageUtils.guessMimeType(file.name).startsWith("audio/")
        if (files.isNotEmpty() || playbackTorrentHash != infoHash) {
            val mappings = episodeMappings.value
            playbackPlaylist = if (audio) {
                files.filter { StorageUtils.guessMimeType(it.name).startsWith("audio/") }
                    .sortedBy { trackSortKey(it.path.ifBlank { it.name }) }
            } else {
                files.filter { mappings.containsKey(it.index) && StorageUtils.isStreamableMediaFile(it.name) }
                    .sortedWith(compareBy<TorrentFileItem> { mappings[it.index]?.first }.thenBy { mappings[it.index]?.second })
            }
        }
        playbackTorrentHash = infoHash
        val request = ++playbackRequest
        streamTorrentFile(infoHash, file) { streamUrl, mimeType ->
            if (request != playbackRequest) return@streamTorrentFile
            activePlaybackFile = file
            _musicPlaylist.value = if (audio) playbackPlaylist else emptyList()
            val index = playbackPlaylist.indexOfFirst { it.index == file.index }
            val hasNext = index >= 0 && index < playbackPlaylist.lastIndex
            _nextEpisodeAvailable.value = hasNext
            playback.open(key, file.name, streamUrl, mimeType, if (audio && hasNext) ::playNextEpisode else null)
        }
    }

    private fun trackSortKey(path: String): String = path.lowercase().replace(Regex("\\d+")) {
        it.value.trimStart('0').padStart(12, '0')
    }

    fun playMusicTrack(index: Int) {
        val hash = playbackTorrentHash ?: return
        _musicPlaylist.value.firstOrNull { it.index == index }?.let { playTorrentMedia(hash, it) }
    }

    private val onlineSubtitles by lazy { OnlineSubtitleClient(app) }

    private fun subtitleKey(provider: SubtitleProvider): String {
        val latest = settings.value
        check(latest.onlineSubtitlesEnabled) { "Online subtitles are disabled." }
        val key = when (provider) {
            SubtitleProvider.OPEN_SUBTITLES -> latest.openSubtitlesKey
            SubtitleProvider.SUBDL -> latest.subDlKey
        }
        require(key.isNotBlank()) { "Set the provider key in Media & playback." }
        return key
    }

    suspend fun searchOnlineSubtitles(playerKey: String, provider: SubtitleProvider, language: String, title: String?): List<SubtitleMatch> {
        check(playback.state.value?.key == playerKey) { "Playback changed. Try again." }
        val file = checkNotNull(activePlaybackFile)
        val hash = checkNotNull(playbackTorrentHash)
        val current = selectedDetails.value?.takeIf { it.summary.infoHash == hash }?.files?.firstOrNull { it.index == file.index } ?: file
        val disk = if (provider == SubtitleProvider.OPEN_SUBTITLES && current.sizeBytes > 0 && current.downloadedBytes >= current.sizeBytes) {
            engine.resolveTorrentFile(hash, current.index)
        } else null
        return onlineSubtitles.search(provider, subtitleKey(provider), file.name, language, disk, title)
    }

    suspend fun downloadOnlineSubtitle(playerKey: String, provider: SubtitleProvider, match: SubtitleMatch) {
        check(playback.state.value?.key == playerKey) { "Playback changed. Try again." }
        val subtitle = onlineSubtitles.download(provider, subtitleKey(provider), match)
        if (!settings.value.onlineSubtitlesEnabled || !playback.attachSubtitle(playerKey, subtitle)) {
            subtitle.file.delete()
            error("The subtitle is no longer needed for this playback.")
        }
    }

    fun playNextEpisode() {
        val hash = playbackTorrentHash ?: return
        val key = playback.state.value?.key ?: return
        val index = playbackPlaylist.indexOfFirst { "$hash:${it.index}" == key }
        if (index >= 0) playbackPlaylist.getOrNull(index + 1)?.let { playTorrentMedia(hash, it) }
    }

    override fun onCleared() {
        playback.close()
        super.onCleared()
    }

    fun streamTorrentFile(
        infoHash: String,
        file: TorrentFileItem,
        onReady: (url: String, mimeType: String) -> Unit
    ) {
        viewModelScope.launch {
            if (file.priority == FilePriorityLevel.IGNORE) {
                engine.setFilePriority(infoHash, file.index, FilePriorityLevel.HIGH)
            }
            val url = withContext(Dispatchers.IO) {
                streamServer.registerStream(
                    infoHash = infoHash,
                    fileIndex = file.index,
                    fileSize = file.sizeBytes,
                    fileName = file.name
                )
            }
            onReady(url, StorageUtils.guessMimeType(file.name))
        }
    }

    // ---- Watch Folder ----
    fun triggerWatchFolderScan() {
        TorrentService.scanWatchFolderNow(app)
        _snackbarMessage.tryEmit("Scanning Watch Folder for .torrent files...")
    }

    // ---- Network Diagnostics & Proxy ----
    fun runNetworkDiagnostics() {
        viewModelScope.launch {
            _isRunningDiagnostics.value = true
            val stats = engine.sessionStats.value
            val report = NetworkDiagnostics.runFullDiagnostics(
                context = app,
                settings = settings.value,
                listenPort = stats.listenPort,
                isListening = stats.isListening,
                dhtNodes = stats.dhtNodes
            )
            _diagnosticsReport.value = report
            _isRunningDiagnostics.value = false
        }
    }

    fun testProxyConnection() {
        viewModelScope.launch {
            _proxyTestResult.value = "Testing proxy..."
            _proxyTestResult.value = NetworkDiagnostics.testProxyConnection(settings.value)
        }
    }

    // ---- Backup & Restore ----
    fun exportBackupToUri(destUri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val torrents = repository.getAllTorrents()
                val jsonString = BackupManager.exportToJson(
                    settings = settings.value,
                    categories = repository.getAllCategories(),
                    torrents = torrents,
                    queueState = engine.snapshotQueue(torrents.map { it.infoHash }),
                    episodeMappings = repository.getAllEpisodeMappings(),
                    rssFeeds = repository.getAllRssFeeds(),
                    bannedPeers = repository.getBannedPeers(),
                    torrentBytesProvider = { hash -> engine.getTorrentFileBytes(hash) }
                )
                app.contentResolver.openOutputStream(destUri)?.use { out ->
                    out.write(jsonString.toByteArray(Charsets.UTF_8))
                } ?: error("Cannot open output file")
            }.onSuccess {
                _snackbarMessage.tryEmit("Backup exported successfully")
            }.onFailure { err ->
                _snackbarMessage.tryEmit("Backup export failed: ${err.message}")
            }
        }
    }

    fun importBackupFromUri(sourceUri: Uri, restoreFolder: String? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val raw = app.contentResolver.openInputStream(sourceUri)?.bufferedReader()?.use { it.readText() }
                    ?: error("Cannot read backup file")
                val payload = BackupManager.parseBackupJson(raw).getOrThrow()
                val remappedFolder = restoreFolder?.let { path ->
                    File(path).also {
                        check(StorageUtils.isDirectoryPosixWritable(it)) { "Restore folder is unavailable or unwritable" }
                    }
                }

                val bs = payload.settings
                settingsRepo.update { prefs ->
                    if (bs.livingAppearance.isNotBlank()) {
                        val appearance = com.eclipsevault.droplet.ui.theme.LivingAppearance.decode(bs.livingAppearance)
                        prefs[SettingsRepository.KEY_LIVING_APPEARANCE] = com.eclipsevault.droplet.ui.theme.LivingAppearance.encode(appearance)
                    }
                    prefs[SettingsRepository.KEY_THEME_MODE] =
                        runCatching { AppThemeMode.valueOf(bs.themeMode) }.getOrDefault(AppThemeMode.SYSTEM).name
                    prefs[SettingsRepository.KEY_DYNAMIC_COLOR] = bs.dynamicColor
                    prefs[SettingsRepository.KEY_COMPACT_LIST] = bs.compactListMode
                    prefs[SettingsRepository.KEY_DETAIL_MODE] =
                        runCatching { TorrentDetailMode.valueOf(bs.detailMode) }.getOrDefault(TorrentDetailMode.MEDIA).name
                    prefs[SettingsRepository.KEY_TMDB_API_KEY] = bs.tmdbApiKey
                    prefs[SettingsRepository.KEY_CUSTOM_APP_PACKAGE] = bs.customAppPackage
                    prefs[SettingsRepository.KEY_CUSTOM_APP_LABEL] = bs.customAppLabel
                    prefs[SettingsRepository.KEY_SHOW_DISCOVER_IN_NAVIGATION] = bs.showDiscoverInNavigation
                    if (bs.defaultSavePath.isNotBlank() || remappedFolder != null) {
                        prefs[SettingsRepository.KEY_DEFAULT_SAVE_PATH] = remappedFolder?.absolutePath ?: bs.defaultSavePath
                        if (remappedFolder != null) prefs.remove(SettingsRepository.KEY_DEFAULT_SAVE_TREE_URI)
                    }
                    prefs[SettingsRepository.KEY_USE_INCOMPLETE_DIR] = bs.useIncompleteDir && remappedFolder == null
                    if (bs.incompleteSavePath.isNotBlank()) {
                        prefs[SettingsRepository.KEY_INCOMPLETE_SAVE_PATH] = bs.incompleteSavePath
                    }
                    prefs[SettingsRepository.KEY_AUTO_MOVE_ON_COMPLETE] = bs.autoMoveOnComplete
                    prefs[SettingsRepository.KEY_PAUSE_ON_LOW_STORAGE] = bs.pauseOnLowStorage
                    prefs[SettingsRepository.KEY_LOW_STORAGE_THRESHOLD_MB] = bs.lowStorageThresholdMb
                    prefs[SettingsRepository.KEY_KEEP_TORRENT_FILES] = bs.keepTorrentFiles
                    prefs[SettingsRepository.KEY_AUTO_START_BOOT] = bs.autoStartOnBoot
                    prefs[SettingsRepository.KEY_CONFIRM_EXIT] = bs.confirmExitSwipe
                    prefs[SettingsRepository.KEY_KEEP_SEEDING] = bs.keepSeedingOnComplete
                    prefs[SettingsRepository.KEY_SEQUENTIAL_DEFAULT] = bs.sequentialByDefault
                    prefs[SettingsRepository.KEY_CLIPBOARD_AUTO_DETECT] = bs.clipboardAutoDetect
                    prefs[SettingsRepository.KEY_CUSTOM_DEFAULT_TRACKERS] = bs.customDefaultTrackers
                    prefs[SettingsRepository.KEY_AUTO_INJECT_DEFAULT_TRACKERS] = bs.autoInjectDefaultTrackers
                    prefs[SettingsRepository.KEY_WATCH_FOLDER_ENABLED] = bs.watchFolderEnabled
                    prefs[SettingsRepository.KEY_WATCH_FOLDER_DELETE] = bs.watchFolderDeleteAfterImport
                    prefs[SettingsRepository.KEY_WATCH_FOLDER_INTERVAL_MIN] = bs.watchFolderIntervalMinutes


                    prefs[SettingsRepository.KEY_DHT] = bs.enableDht
                    prefs[SettingsRepository.KEY_PEX] = bs.enablePex
                    prefs[SettingsRepository.KEY_LSD] = bs.enableLsd
                    prefs[SettingsRepository.KEY_UPNP] = bs.enableUpnp
                    prefs[SettingsRepository.KEY_UTP] = bs.enableUtp
                    prefs[SettingsRepository.KEY_WEBTORRENT_DISCOVERY] = bs.enableWebTorrentDiscovery
                    prefs[SettingsRepository.KEY_RANDOM_PORT] = bs.randomPortOnStart
                    prefs[SettingsRepository.KEY_LISTEN_PORT] = bs.listenPort
                    prefs[SettingsRepository.KEY_ENCRYPTION] =
                        runCatching { EncryptionMode.valueOf(bs.encryptionMode) }.getOrDefault(EncryptionMode.ENABLED).name
                    prefs[SettingsRepository.KEY_ANONYMOUS] = bs.anonymousMode
                    prefs[SettingsRepository.KEY_VALIDATE_HTTPS] = bs.validateHttpsTrackers
                    prefs[SettingsRepository.KEY_BIND_NETWORK_INTERFACE] = bs.bindNetworkInterface
                    prefs[SettingsRepository.KEY_VPN_KILL_SWITCH] = bs.vpnKillSwitch
                    prefs[SettingsRepository.KEY_PROXY_TYPE] =
                        runCatching { ProxyTypeOption.valueOf(bs.proxyType) }.getOrDefault(ProxyTypeOption.NONE).name
                    prefs[SettingsRepository.KEY_PROXY_HOST] = bs.proxyHost
                    prefs[SettingsRepository.KEY_PROXY_PORT] = bs.proxyPort
                    prefs[SettingsRepository.KEY_PROXY_AUTH] = bs.proxyRequiresAuth
                    prefs[SettingsRepository.KEY_PROXY_HOSTNAMES] = bs.proxyHostnames
                    prefs[SettingsRepository.KEY_PROXY_PEER_CONNS] = bs.proxyPeerConnections
                    prefs[SettingsRepository.KEY_PROXY_TRACKER_CONNS] = bs.proxyTrackerConnections
                    prefs[SettingsRepository.KEY_MAX_DOWN_KIB] = bs.maxDownloadSpeedKiB
                    prefs[SettingsRepository.KEY_MAX_UP_KIB] = bs.maxUploadSpeedKiB
                    prefs[SettingsRepository.KEY_MAX_ACTIVE_DOWN] = bs.maxActiveDownloads
                    prefs[SettingsRepository.KEY_AUTO_RECOVER_STALLED] = bs.autoRecoverStalled
                    prefs[SettingsRepository.KEY_MAX_ACTIVE_SEEDS] = bs.maxActiveSeeds
                    prefs[SettingsRepository.KEY_MAX_ACTIVE_TORRENTS] = bs.maxActiveTorrents
                    prefs[SettingsRepository.KEY_MAX_CONNECTIONS] = bs.maxConnections
                    prefs[SettingsRepository.KEY_SEED_RATIO_LIMIT] = bs.seedRatioLimit
                    prefs[SettingsRepository.KEY_SEED_TIME_LIMIT_MIN] = bs.seedTimeLimitMinutes
                    prefs[SettingsRepository.KEY_REMOVE_ON_SEED_LIMIT] = bs.removeTorrentOnSeedLimit
                    prefs[SettingsRepository.KEY_WIFI_ONLY] = bs.wifiOnly
                    prefs[SettingsRepository.KEY_METERED_LIMIT_MIB] = bs.meteredLimitMiB
                    prefs[SettingsRepository.KEY_CHARGING_ONLY] = bs.chargingOnly
                    prefs[SettingsRepository.KEY_LOW_BATTERY_PAUSE] = bs.pauseOnLowBattery
                    prefs[SettingsRepository.KEY_LOW_BATTERY_THRESHOLD] = bs.lowBatteryThreshold
                    prefs[SettingsRepository.KEY_AUTO_STOP_IDLE] = bs.autoStopServiceWhenIdle
                    prefs[SettingsRepository.KEY_KEEP_CPU_AWAKE] = bs.keepCpuAwakeWhileDownloading
                    prefs[SettingsRepository.KEY_KEEP_WIFI_AWAKE] = bs.keepWifiAwakeWhileDownloading
                    prefs[SettingsRepository.KEY_SCHEDULE_ENABLED] = bs.scheduleEnabled
                    prefs[SettingsRepository.KEY_SCHEDULE_START] = bs.scheduleStartMinute
                    prefs[SettingsRepository.KEY_SCHEDULE_END] = bs.scheduleEndMinute
                    prefs[SettingsRepository.KEY_SPEED_SCHEDULE] = bs.speedScheduleEnabled
                    prefs[SettingsRepository.KEY_SPEED_START] = bs.speedScheduleStart.coerceIn(0, 1439)
                    prefs[SettingsRepository.KEY_SPEED_END] = bs.speedScheduleEnd.coerceIn(0, 1439)
                    prefs[SettingsRepository.KEY_SPEED_DOWN] = bs.scheduledDownloadKiB.coerceIn(0, 2_097_151)
                    prefs[SettingsRepository.KEY_SPEED_UP] = bs.scheduledUploadKiB.coerceIn(0, 2_097_151)
                    prefs[SettingsRepository.KEY_DIRECT_DOWNLOADS] = bs.directDownloadsEnabled
                    prefs[SettingsRepository.KEY_ONLINE_SUBTITLES] = bs.onlineSubtitlesEnabled
                    prefs[SettingsRepository.KEY_NOTIFY_FINISHED] = bs.notifyFinished
                    prefs[SettingsRepository.KEY_NOTIFY_ERRORS] = bs.notifyErrors
                    prefs[SettingsRepository.KEY_NOTIFY_SERVICE_DETAIL] = bs.showDetailedServiceNotification
                }

                payload.categories.forEach { c ->
                    val path = if (c.savePath.isBlank()) "" else remappedFolder?.absolutePath ?: c.savePath
                    repository.saveCategory(CategoryEntity(c.name, c.colorHex, path))
                }
                payload.bannedPeers.forEach { bp ->
                    repository.banPeerIp(bp.ip, bp.reason)
                }
                val existingFeeds = repository.getAllRssFeeds().mapTo(HashSet()) { it.url }
                var restoredFeeds = 0
                payload.rssFeeds.forEach { rf ->
                    if (!existingFeeds.contains(rf.url)) {
                        repository.saveRssFeed(
                            RssFeedEntity(
                                title = rf.title,
                                url = rf.url,
                                autoDownload = rf.autoDownload,
                                includeRegex = rf.includeRegex,
                                excludeRegex = rf.excludeRegex,
                                category = rf.category,
                                savePath = if (rf.savePath.isBlank()) "" else remappedFolder?.absolutePath ?: rf.savePath
                            )
                        )
                        restoredFeeds++
                    }
                }
                payload.episodeMappings.forEach { em ->
                    repository.saveEpisodeMapping(em.infoHash, em.fileIndex, em.seasonNumber, em.episodeNumber)
                }

                var restoredTorrents = 0
                val ordered = payload.torrents.sortedBy { it.queuePosition.takeIf { position -> position >= 0 } ?: Int.MAX_VALUE }
                ordered.forEach { t ->
                    val targetDir = remappedFolder ?: resolveSaveDir(t.savePath)
                    val finalDir = t.targetSavePath.takeIf { it.isNotBlank() && remappedFolder == null }?.let(::resolveSaveDir)
                    val safTree = if (remappedFolder == null) t.safExportTreeUri else ""
                    val addedHash: String? = if (t.torrentFileBase64.isNotBlank()) {
                        val bytes = runCatching { Base64.decode(t.torrentFileBase64, Base64.DEFAULT) }.getOrNull()
                        if (bytes != null) {
                            engine.addTorrentBytes(
                                bytes = bytes,
                                saveDir = targetDir,
                                selectedFileIndices = null,
                                sequential = t.sequentialDownload,
                                startImmediately = !t.isPaused,
                                category = t.category,
                                safExportTreeUri = safTree,
                                finalTargetDir = finalDir,
                                filePriorityValues = t.filePriorities
                            ).getOrNull()?.infoHash
                        } else null
                    } else if (t.magnetOrSourceUri.isNotBlank()) {
                        engine.addMagnet(
                            magnetUri = t.magnetOrSourceUri,
                            saveDir = targetDir,
                            sequential = t.sequentialDownload,
                            startImmediately = !t.isPaused,
                            customName = t.name,
                            category = t.category,
                            safExportTreeUri = safTree,
                            finalTargetDir = finalDir
                        ).getOrNull()?.infoHash
                    } else null

                    if (addedHash != null) {
                        restoredTorrents++
                        if (t.firstLastPiecePriority) engine.setFirstLastPiecePriority(addedHash, true)
                        if (t.downloadLimitKiB > 0 || t.uploadLimitKiB > 0) {
                            engine.setTorrentRateLimits(addedHash, t.downloadLimitKiB, t.uploadLimitKiB)
                        }
                        if (t.forceStart) engine.setForceStart(addedHash, true)
                        if (t.superSeeding) engine.setSuperSeeding(addedHash, true)
                        if (t.seedRatioLimitOverride >= 0f || t.seedTimeLimitOverrideMinutes >= 0) {
                            engine.setTorrentSeedLimits(addedHash, t.seedRatioLimitOverride, t.seedTimeLimitOverrideMinutes)
                        }
                    }
                }

                val skipped = payload.torrents.size - restoredTorrents
                val result = "Restored $restoredTorrents torrents, $restoredFeeds RSS feeds, ${payload.categories.size} categories"
                if (skipped > 0) "$result · $skipped torrents could not be restored" else result
            }.onSuccess { msg ->
                _snackbarMessage.tryEmit(msg)
            }.onFailure { err ->
                _snackbarMessage.tryEmit("Backup restore failed: ${err.message}")
            }
        }
    }

    // ---- TMDB ----
    fun loadTmdbForTorrent(
        infoHash: String,
        torrentName: String,
        forceRefresh: Boolean = false,
        overrideQuery: String? = null
    ) {
        val currentFiles = engine.selectedDetails.value
            ?.takeIf { it.summary.infoHash == infoHash }
            ?.files
            ?.map { it.path.ifBlank { it.name } }
            .orEmpty()

        val shouldRetryWithNewFiles = currentFiles.isNotEmpty() &&
            lastLoadedTmdbFileCount == 0 &&
            _tmdbState.value is TmdbLookupState.NotFound

        if (!forceRefresh && overrideQuery == null && !shouldRetryWithNewFiles &&
            lastLoadedTmdbHash == infoHash &&
            (_tmdbState.value is TmdbLookupState.Found || tmdbLookupJob?.isActive == true)
        ) {
            return
        }
        lastLoadedTmdbHash = infoHash
        lastLoadedTmdbFileCount = currentFiles.size

        tmdbLookupJob?.cancel()
        tmdbLookupJob = viewModelScope.launch {
            if (_watchedInfoHash.value != infoHash) return@launch
            val saved = repository.getCachedTmdb(infoHash)
            if (!forceRefresh && overrideQuery == null && saved != null) {
                seedInitialEpisodes(saved.media)
                _tmdbState.value = TmdbLookupState.Found(saved.media)
                if (saved.needsSeriesDetails) {
                    settingsLoaded.first { it }
                    val enriched = tmdbClient.enrichTvMediaSeasons(saved.media, torrentName, currentFiles)
                    if (enriched != null) {
                        repository.cacheTmdb(infoHash, enriched)
                        seedInitialEpisodes(enriched)
                        _tmdbState.value = TmdbLookupState.Found(enriched)
                    }
                }
                return@launch
            }

            val query = overrideQuery?.takeIf { it.isNotBlank() } ?: torrentName
            _tmdbState.value = TmdbLookupState.Loading(query)
            tmdbSeasonJob?.cancel()
            _loadingSeason.value = null
            _seasonEpisodes.value = emptyMap()
            settingsLoaded.first { it }
            val result = tmdbClient.searchAndFetchDetails(query, currentFiles)
            if (result is TmdbLookupState.Found) {
                repository.cacheTmdb(infoHash, result.media)
                seedInitialEpisodes(result.media)
            } else if (saved != null) {
                seedInitialEpisodes(saved.media)
                _tmdbState.value = TmdbLookupState.Found(saved.media)
                val message = when (result) {
                    is TmdbLookupState.Error -> result.message
                    is TmdbLookupState.NotFound -> "No TMDB match for ${result.queryUsed}"
                    else -> "Add a TMDB API key to refresh this match"
                }
                _snackbarMessage.tryEmit(message)
                return@launch
            }
            _tmdbState.value = result
        }
    }

    private fun seedInitialEpisodes(media: TmdbMediaUi) {
        val seasonNum = media.initialEpisodes.firstOrNull()?.seasonNumber
            ?: media.detectedSeason
            ?: media.seasons.firstOrNull { it.seasonNumber >= 1 }?.seasonNumber
        if (seasonNum != null && media.initialEpisodes.isNotEmpty()) {
            _seasonEpisodes.value = _seasonEpisodes.value + (seasonNum to media.initialEpisodes)
        }
    }

    fun loadTmdbSeason(tvId: Int, seasonNumber: Int) {
        val match = (_tmdbState.value as? TmdbLookupState.Found)?.media
        if (match?.id != tvId || match.mediaType != "TV Series") return
        if (_seasonEpisodes.value.containsKey(seasonNumber) || _loadingSeason.value == seasonNumber) return
        tmdbSeasonJob?.cancel()
        _loadingSeason.value = seasonNumber
        tmdbSeasonJob = viewModelScope.launch {
            try {
                val cached = repository.getCachedTmdbSeason(tvId, seasonNumber)
                if (cached != null) {
                    _seasonEpisodes.value += seasonNumber to cached
                    return@launch
                }
                tmdbClient.fetchTvSeasonEpisodes(tvId, seasonNumber)
                    .onSuccess { episodes ->
                        repository.cacheTmdbSeason(tvId, seasonNumber, episodes)
                        _seasonEpisodes.value += seasonNumber to episodes
                    }
                    .onFailure { err ->
                        _snackbarMessage.tryEmit("Failed to load Season $seasonNumber: ${err.message}")
                    }
            } finally {
                if (isActive) _loadingSeason.value = null
            }
        }
    }

    fun loadFullTmdbInfo(id: Int, mediaType: String, forceRefresh: Boolean = false) {
        tmdbFullJob?.cancel()
        tmdbFullJob = viewModelScope.launch {
            val cached = repository.getCachedFullTmdb(id, mediaType)
            if (!forceRefresh && cached != null) {
                _tmdbFullState.value = TmdbFullLookupState.Loaded(cached)
                return@launch
            }
            _tmdbFullState.value = TmdbFullLookupState.Loading
            settingsLoaded.first { it }
            tmdbClient.fetchFullMediaDetails(id, mediaType)
                .onSuccess { details ->
                    repository.cacheFullTmdb(id, mediaType, details)
                    _tmdbFullState.value = TmdbFullLookupState.Loaded(details)
                }
                .onFailure { err ->
                    val message = err.message ?: "Unable to load full TMDB info"
                    _tmdbFullState.value = if (cached == null) TmdbFullLookupState.Error(message) else {
                        _snackbarMessage.tryEmit(message)
                        TmdbFullLookupState.Loaded(cached)
                    }
                }
        }
    }

    fun clearFullTmdbState() {
        tmdbFullJob?.cancel()
        _tmdbFullState.value = TmdbFullLookupState.Idle
    }

    fun assignFileToEpisode(infoHash: String, fileIndex: Int, seasonNumber: Int, episodeNumber: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.saveEpisodeMapping(infoHash, fileIndex, seasonNumber, episodeNumber)
        }
    }

    fun clearEpisodeMapping(infoHash: String, fileIndex: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.clearEpisodeMapping(infoHash, fileIndex)
        }
    }

    fun resolveTorrentFileTarget(infoHash: String, file: TorrentFileItem): File {
        val saveDir = engine.torrents.value.firstOrNull { it.infoHash == infoHash }?.savePath
            ?: engine.selectedDetails.value?.takeIf { it.summary.infoHash == infoHash }?.summary?.savePath
            ?: settings.value.defaultSavePath
        return File(saveDir, file.path.ifBlank { file.name })
    }

    fun setGlobalRateLimits(downKiB: Int, upKiB: Int) {
        updateSetting { prefs ->
            prefs[SettingsRepository.KEY_MAX_DOWN_KIB] = downKiB.coerceAtLeast(0)
            prefs[SettingsRepository.KEY_MAX_UP_KIB] = upKiB.coerceAtLeast(0)
        }
        _snackbarMessage.tryEmit("Global speed caps updated")
    }

    fun setDetailMode(mode: TorrentDetailMode) {
        updateSetting { prefs ->
            prefs[SettingsRepository.KEY_DETAIL_MODE] = mode.name
        }
    }

    fun completeDetailModeOnboarding(mode: TorrentDetailMode) {
        updateSetting { prefs ->
            prefs[SettingsRepository.KEY_DETAIL_MODE] = mode.name
            prefs[SettingsRepository.KEY_DETAIL_MODE_ONBOARDED] = true
        }
    }

    suspend fun testTmdbCredential(rawKey: String): Result<Unit> = tmdbClient.testCredential(rawKey)

    fun setTmdbApiKey(rawKey: String) {
        val trimmed = rawKey.trim()
        tmdbClient.setCustomApiKey(trimmed)
        updateSetting { prefs ->
            prefs[SettingsRepository.KEY_TMDB_API_KEY] = trimmed
        }
        lastLoadedTmdbHash = null
        val currentHash = _watchedInfoHash.value
        val details = engine.selectedDetails.value
        if (currentHash != null && details != null && details.summary.infoHash == currentHash && settings.value.detailMode == TorrentDetailMode.MEDIA) {
            loadTmdbForTorrent(currentHash, details.summary.name)
        }
        _snackbarMessage.tryEmit(if (trimmed.isEmpty()) "Custom TMDB API key cleared" else "TMDB API key saved")
    }

    fun watchTorrent(infoHash: String?) {
        val previous = _watchedInfoHash.value
        _watchedInfoHash.value = infoHash
        if (infoHash == null || (previous != infoHash && infoHash != lastLoadedTmdbHash)) {
            tmdbLookupJob?.cancel()
            tmdbFullJob?.cancel()
            tmdbSeasonJob?.cancel()
            lastLoadedTmdbHash = null
            lastLoadedTmdbFileCount = 0
            _tmdbState.value = TmdbLookupState.Idle
            _tmdbFullState.value = TmdbFullLookupState.Idle
            _seasonEpisodes.value = emptyMap()
            _loadingSeason.value = null
        }
        engine.watchTorrentDetails(infoHash)
    }

    fun stopWatchingTorrent(infoHash: String) {
        if (_watchedInfoHash.value == infoHash) {
            _watchedInfoHash.value = null
            tmdbLookupJob?.cancel()
            tmdbFullJob?.cancel()
            tmdbSeasonJob?.cancel()
            lastLoadedTmdbHash = null
            lastLoadedTmdbFileCount = 0
            _tmdbState.value = TmdbLookupState.Idle
            _tmdbFullState.value = TmdbFullLookupState.Idle
            _seasonEpisodes.value = emptyMap()
            _loadingSeason.value = null
        }
        engine.stopWatchingTorrentDetails(infoHash)
    }

    fun pauseTorrent(infoHash: String) = engine.pauseTorrent(infoHash)
    fun resumeTorrent(infoHash: String) = engine.resumeTorrent(infoHash)
    fun setForceStart(infoHash: String, enabled: Boolean) = engine.setForceStart(infoHash, enabled)
    fun setSuperSeeding(infoHash: String, enabled: Boolean) = engine.setSuperSeeding(infoHash, enabled)
    fun assignCategory(infoHash: String, category: String) = engine.assignCategory(infoHash, category)
    fun queueTop(infoHash: String) = engine.queueTop(infoHash)
    fun queueUp(infoHash: String) = engine.queueUp(infoHash)
    fun queueDown(infoHash: String) = engine.queueDown(infoHash)
    fun queueBottom(infoHash: String) = engine.queueBottom(infoHash)

    fun moveTorrentStorage(infoHash: String, newPathOrTreeUri: String, relink: Boolean = false) {
        val trimmed = newPathOrTreeUri.trim()
        if (trimmed.isBlank()) return
        val dir = if (trimmed.startsWith("content://")) {
            val posix = StorageUtils.resolveTreeUriToPosixPath(app, trimmed)
            if (posix == null) {
                _snackbarMessage.tryEmit("Selected folder requires a writable filesystem path for live move")
                return
            }
            File(posix)
        } else {
            File(trimmed)
        }
        engine.moveTorrentStorage(infoHash, dir, relink)
    }

    fun sendPreviewToDesktop(
        preview: ParsedTorrentFilePreview,
        selectedIndices: Set<Int>,
        sequential: Boolean,
        startImmediately: Boolean,
        category: String
    ) {
        viewModelScope.launch {
            try {
                val magnet = preview.magnetUri.takeIf { it.isNotBlank() }
                val bytes = preview.rawBytes.takeIf { it.isNotEmpty() && it.size <= 8 * 1024 * 1024 }
                check(magnet != null || bytes != null) { "Torrent metadata is unavailable for handoff" }
                val priorities = List((preview.files.maxOfOrNull { it.index } ?: -1) + 1) { index ->
                    if (index in selectedIndices) 4 else 0
                }
                val job = app.desktopHandoff.send(DesktopJobRequest(
                    infoHash = preview.infoHash, name = preview.name, magnet = magnet,
                    torrentBase64 = bytes?.let { Base64.encodeToString(it, Base64.NO_WRAP) },
                    filePriorities = priorities, category = category.takeIf { it.isNotBlank() },
                    startPaused = !startImmediately, sequential = sequential
                ))
                if (_pendingTorrentPreview.value === preview) dismissTorrentPreview()
                _snackbarMessage.tryEmit("Sent ${job.name} to desktop")
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                _snackbarMessage.tryEmit("Desktop handoff failed: ${failure.message}")
            }
        }
    }

    fun sendSearchResultToDesktop(result: SearchResultUi) {
        if (!desktopConnected.value || !result.isMagnet) return
        sendMagnetToDesktop(DesktopJobRequest(result.id, result.title, magnet = result.downloadUrl))
    }

    fun sendClipboardMagnetToDesktop() {
        if (!desktopConnected.value) {
            _snackbarMessage.tryEmit("Connect to Droplet PC and try again")
            return
        }
        val clip = app.getSystemService(android.content.ClipboardManager::class.java)?.primaryClip
        val copied = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(app)?.toString().orEmpty()
        val magnet = copied.lineSequence().mapNotNull(Formatters::normalizeMagnetOrHash).firstOrNull()
        val hash = magnet?.let(engine::magnetInfoHash)?.takeIf { it.matches(Regex("[a-f0-9]{40}|[a-f0-9]{64}")) }
        if (magnet == null || hash == null) {
            _snackbarMessage.tryEmit("Copy a valid magnet link or info hash first")
            return
        }
        val name = runCatching { Uri.parse(magnet).getQueryParameter("dn") }.getOrNull()
            ?.filterNot(Char::isISOControl)?.trim()?.take(512)?.takeIf(String::isNotBlank) ?: "Magnet $hash"
        sendMagnetToDesktop(DesktopJobRequest(hash, name, magnet = magnet))
    }

    private fun sendMagnetToDesktop(request: DesktopJobRequest) {
        viewModelScope.launch {
            _snackbarMessage.tryEmit("Sending torrent to desktop…")
            try {
                val job = app.desktopHandoff.send(request)
                _snackbarMessage.tryEmit("Sent ${job.name} to desktop")
                refreshDesktopQueue()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                _snackbarMessage.tryEmit("Desktop handoff failed: ${failure.message}")
            }
        }
    }

    fun sendToDesktop(infoHash: String) {
        viewModelScope.launch {
            _snackbarMessage.tryEmit("Sending torrent to desktop…")
            runCatching {
                val torrent = repository.getTorrent(infoHash) ?: error("Torrent is unavailable")
                val snapshot = engine.snapshotQueue(listOf(infoHash))[infoHash]
                val bytes = snapshot?.torrentBytes ?: withContext(Dispatchers.IO) { engine.getTorrentFileBytes(infoHash) }
                val magnet = snapshot?.magnetUri?.takeIf { it.isNotBlank() }
                    ?: torrent.magnetOrSourceUri.takeIf { it.startsWith("magnet:", ignoreCase = true) }
                val encoded = bytes?.takeIf { it.size <= 8 * 1024 * 1024 }
                    ?.let { Base64.encodeToString(it, Base64.NO_WRAP) }
                check(magnet != null || encoded != null) { "Fetch torrent metadata before sending it" }
                app.desktopHandoff.send(
                    DesktopJobRequest(
                        infoHash = infoHash,
                        name = torrent.name,
                        magnet = magnet,
                        torrentBase64 = encoded,
                        filePriorities = snapshot?.filePriorities?.takeIf { it.isNotEmpty() },
                        category = torrent.category.takeIf { it.isNotBlank() }
                    )
                )
            }.onSuccess { job ->
                _snackbarMessage.tryEmit("Sent ${job.name} to desktop")
            }.onFailure { error ->
                if (error is kotlinx.coroutines.CancellationException) throw error
                _snackbarMessage.tryEmit("Desktop handoff failed: ${error.message}")
            }
        }
    }

    fun retryTransfer(infoHash: String) = engine.retryTransfer(infoHash)

    fun retryStorageExport(infoHash: String) = engine.retryStorageExport(infoHash)

    fun renameTorrentFile(infoHash: String, fileIndex: Int, newRelativePath: String) {
        engine.renameTorrentFile(infoHash, fileIndex, newRelativePath)
        _snackbarMessage.tryEmit("File renamed")
    }

    fun setTorrentSeedLimits(infoHash: String, ratio: Float, timeMinutes: Int) {
        engine.setTorrentSeedLimits(infoHash, ratio, timeMinutes)
        _snackbarMessage.tryEmit("Updated seeding limits")
    }

    fun connectPeer(infoHash: String, ip: String, port: Int) {
        engine.connectPeer(infoHash, ip, port)
        _snackbarMessage.tryEmit("Connecting to $ip:$port")
    }

    fun banPeerIp(ip: String, reason: String = "Manually banned") {
        engine.banPeerIp(ip, reason)
        _snackbarMessage.tryEmit("Banned peer $ip")
    }

    fun unbanPeerIp(ip: String) {
        engine.unbanPeerIp(ip)
        _snackbarMessage.tryEmit("Unbanned $ip")
    }

    fun clearBannedPeers() {
        engine.clearBannedPeers()
        _snackbarMessage.tryEmit("Cleared banned peers")
    }

    fun pauseAll() = engine.pauseAll()
    fun resumeAll() = engine.resumeAll()
    fun removeTorrent(infoHash: String, deleteFiles: Boolean) = engine.removeTorrent(infoHash, deleteFiles)
    fun recheckTorrent(infoHash: String) = engine.recheckTorrent(infoHash)
    fun forceReannounce(infoHash: String) = engine.forceReannounce(infoHash)
    fun boostPeerDiscovery(infoHash: String) {
        engine.boostPeerDiscovery(infoHash)
        _snackbarMessage.tryEmit("Triggered DHT announce, PeX & tracker discovery")
    }
    fun setSequential(infoHash: String, enabled: Boolean) = engine.setSequential(infoHash, enabled)
    fun setFirstLastPiece(infoHash: String, enabled: Boolean) = engine.setFirstLastPiecePriority(infoHash, enabled)
    fun setFilePriority(infoHash: String, index: Int, level: FilePriorityLevel) =
        engine.setFilePriority(infoHash, index, level)
    fun addTracker(infoHash: String, url: String) = engine.addTracker(infoHash, url)
    fun removeTracker(infoHash: String, url: String) = engine.removeTracker(infoHash, url)
    fun setTorrentRateLimits(infoHash: String, downKiB: Int, upKiB: Int) =
        engine.setTorrentRateLimits(infoHash, downKiB, upKiB)

    fun updateSetting(transform: (MutablePreferences) -> Unit) {
        viewModelScope.launch { settingsRepo.update(transform) }
    }

    fun confirmDownloadFolder(folder: Uri?) {
        viewModelScope.launch {
            try {
                val (path, target) = withContext(Dispatchers.IO) {
                    if (folder != null) {
                        StorageUtils.takePersistableTreePermission(app, folder)
                        check(app.contentResolver.persistedUriPermissions.any {
                            it.uri == folder && it.isReadPermission && it.isWritePermission
                        }) { "Choose a folder Droplet can write to." }
                        val direct = StorageUtils.resolveTreeUriToPosixPath(app, folder)
                        (direct ?: settingsRepo.defaultAppDownloadDir.absolutePath) to
                            (if (direct == null) folder.toString() else "")
                    } else if (android.os.Build.VERSION.SDK_INT >= 29) {
                        settingsRepo.defaultAppDownloadDir.absolutePath to StorageUtils.PUBLIC_DOWNLOADS
                    } else {
                        val downloads = File(android.os.Environment.getExternalStoragePublicDirectory(
                            android.os.Environment.DIRECTORY_DOWNLOADS), "Droplet")
                        check(StorageUtils.isDirectoryPosixWritable(downloads)) {
                            "Allow storage access or choose a different folder."
                        }
                        downloads.absolutePath to ""
                    }
                }
                settingsRepo.update {
                    it[SettingsRepository.KEY_DEFAULT_SAVE_PATH] = path
                    it[SettingsRepository.KEY_DEFAULT_SAVE_TREE_URI] = target
                    it[SettingsRepository.KEY_DOWNLOAD_FOLDER_CONFIRMED] = true
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                android.widget.Toast.makeText(app, failure.message ?: "Could not save the download folder.",
                    android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    fun resetSettingsOnly() {
        viewModelScope.launch {
            settingsRepo.resetPreferences()
            _snackbarMessage.tryEmit("Preferences reset to defaults")
        }
    }

    fun shutdownEngine() {
        TorrentService.shutdown(app)
        _snackbarMessage.tryEmit("Torrent engine stopped")
    }

    fun restartEngineService() {
        viewModelScope.launch(Dispatchers.IO) {
            val started = TorrentService.start(app)
            if (!started) {
                val currentSettings = runCatching { settingsRepo.settingsFlow.first() }
                    .getOrDefault(DropletSettings())
                engine.start(currentSettings)
            }
        }
        _snackbarMessage.tryEmit("Torrent engine started")
    }

    private data class ResolvedDestination(
        val saveDir: File,
        val finalTargetDir: File?,
        val safTreeUri: String
    )

    private fun resolveDestinationTarget(customPath: String?, category: String): ResolvedDestination {
        val s = settings.value
        val catPath = if (category.isNotBlank()) {
            categories.value.firstOrNull { it.name.equals(category, ignoreCase = true) }?.savePath
        } else null

        val rawChoice = customPath?.takeIf { it.isNotBlank() }
            ?: catPath?.takeIf { it.isNotBlank() }
            ?: s.defaultSaveTreeUri.takeIf { it.isNotBlank() }
            ?: s.defaultSavePath

        var safUri = ""
        val targetDir = if (rawChoice.startsWith("content://")) {
            val posix = StorageUtils.resolveTreeUriToPosixPath(app, rawChoice)
            if (posix != null) {
                File(posix).apply { if (!exists()) mkdirs() }
            } else {
                safUri = rawChoice
                File(s.defaultSavePath).apply { if (!exists()) mkdirs() }
            }
        } else {
            File(rawChoice).apply { if (!exists()) mkdirs() }
        }

        val finalTargetDir = if (s.useIncompleteDir && s.autoMoveOnComplete) targetDir else null
        return ResolvedDestination(
            saveDir = targetDir,
            finalTargetDir = finalTargetDir,
            safTreeUri = safUri
        )
    }

    private fun resolveSaveDir(customPath: String?): File {
        val path = customPath?.takeIf { it.isNotBlank() } ?: settings.value.defaultSavePath
        if (path.startsWith("content://")) {
            val posix = StorageUtils.resolveTreeUriToPosixPath(app, path)
            if (posix != null) return File(posix).apply { if (!exists()) mkdirs() }
            return File(settings.value.defaultSavePath).apply { if (!exists()) mkdirs() }
        }
        return File(path).apply { if (!exists()) mkdirs() }
    }

    private fun queryDisplayName(uri: Uri): String? {
        app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return c.getString(idx)
            }
        }
        return uri.lastPathSegment
    }
}
