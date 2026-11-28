package com.eclipsevault.droplet.core.backup

import android.util.Base64
import com.eclipsevault.droplet.core.AppIdentity
import com.eclipsevault.droplet.data.db.BannedPeerEntity
import com.eclipsevault.droplet.data.db.CategoryEntity
import com.eclipsevault.droplet.data.db.EpisodeMappingEntity
import com.eclipsevault.droplet.data.db.RssFeedEntity
import com.eclipsevault.droplet.data.db.TorrentMetaEntity
import com.eclipsevault.droplet.data.settings.DropletSettings
import com.eclipsevault.droplet.core.torrent.TorrentQueueSnapshot
import com.eclipsevault.droplet.data.settings.EncryptionMode
import com.eclipsevault.droplet.data.settings.ProxyTypeOption
import com.eclipsevault.droplet.data.settings.TorrentDetailMode
import com.eclipsevault.droplet.ui.theme.AppThemeMode
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class BackupTorrentEntry(
    val infoHash: String,
    val name: String,
    val savePath: String,
    val magnetOrSourceUri: String,
    val isPaused: Boolean,
    val sequentialDownload: Boolean,
    val firstLastPiecePriority: Boolean,
    val downloadLimitKiB: Int = 0,
    val uploadLimitKiB: Int = 0,
    val category: String = "",
    val forceStart: Boolean = false,
    val superSeeding: Boolean = false,
    val targetSavePath: String = "",
    val safExportTreeUri: String = "",
    val seedRatioLimitOverride: Float = -1f,
    val seedTimeLimitOverrideMinutes: Int = -1,
    val torrentFileBase64: String = "",
    val filePriorities: List<Int> = emptyList(),
    val queuePosition: Int = -1
)

@Serializable
data class BackupCategoryEntry(
    val name: String,
    val colorHex: String,
    val savePath: String = ""
)

@Serializable
data class BackupEpisodeMappingEntry(
    val infoHash: String,
    val fileIndex: Int,
    val seasonNumber: Int,
    val episodeNumber: Int
)

@Serializable
data class BackupRssFeedEntry(
    val title: String,
    val url: String,
    val autoDownload: Boolean = false,
    val includeRegex: String = "",
    val excludeRegex: String = "",
    val category: String = "",
    val savePath: String = ""
)

@Serializable
data class BackupBannedPeerEntry(
    val ip: String,
    val reason: String = ""
)

@Serializable
data class BackupSettingsSnapshot(
    val livingAppearance: String = "",
    val themeMode: String = AppThemeMode.SYSTEM.name,
    val dynamicColor: Boolean = false,
    val compactListMode: Boolean = false,
    val detailMode: String = TorrentDetailMode.MEDIA.name,
    val tmdbApiKey: String = "",
    val customAppPackage: String = "",
    val customAppLabel: String = "",
    val showDiscoverInNavigation: Boolean = true,
    val defaultSavePath: String = "",
    val useIncompleteDir: Boolean = false,
    val incompleteSavePath: String = "",
    val autoMoveOnComplete: Boolean = false,
    val pauseOnLowStorage: Boolean = true,
    val lowStorageThresholdMb: Int = 512,
    val keepTorrentFiles: Boolean = true,
    val autoStartOnBoot: Boolean = false,
    val confirmExitSwipe: Boolean = true,
    val keepSeedingOnComplete: Boolean = true,
    val sequentialByDefault: Boolean = false,
    val clipboardAutoDetect: Boolean = true,
    val customDefaultTrackers: String = "",
    val autoInjectDefaultTrackers: Boolean = false,
    val watchFolderEnabled: Boolean = false,
    val watchFolderDeleteAfterImport: Boolean = false,
    val watchFolderIntervalMinutes: Int = 15,
    val enableDht: Boolean = true,
    val enablePex: Boolean = true,
    val enableLsd: Boolean = true,
    val enableUpnp: Boolean = true,
    val enableUtp: Boolean = true,
    val enableWebTorrentDiscovery: Boolean = true,
    val randomPortOnStart: Boolean = true,
    val listenPort: Int = 6881,
    val encryptionMode: String = EncryptionMode.ENABLED.name,
    val anonymousMode: Boolean = false,
    val validateHttpsTrackers: Boolean = true,
    val bindNetworkInterface: String = "",
    val vpnKillSwitch: Boolean = false,
    val proxyType: String = ProxyTypeOption.NONE.name,
    val proxyHost: String = "",
    val proxyPort: Int = 1080,
    val proxyRequiresAuth: Boolean = false,
    val proxyHostnames: Boolean = true,
    val proxyPeerConnections: Boolean = true,
    val proxyTrackerConnections: Boolean = true,
    val maxDownloadSpeedKiB: Int = 0,
    val maxUploadSpeedKiB: Int = 0,
    val maxActiveDownloads: Int = 4,
    val autoRecoverStalled: Boolean = false,
    val maxActiveSeeds: Int = 4,
    val maxActiveTorrents: Int = 8,
    val maxConnections: Int = 200,
    val seedRatioLimit: Float = 0f,
    val seedTimeLimitMinutes: Int = 0,
    val removeTorrentOnSeedLimit: Boolean = false,
    val wifiOnly: Boolean = false,
    val meteredLimitMiB: Int = 0,
    val chargingOnly: Boolean = false,
    val pauseOnLowBattery: Boolean = true,
    val lowBatteryThreshold: Int = 15,
    val autoStopServiceWhenIdle: Boolean = false,
    val keepCpuAwakeWhileDownloading: Boolean = false,
    val keepWifiAwakeWhileDownloading: Boolean = false,
    val scheduleEnabled: Boolean = false,
    val scheduleStartMinute: Int = 0,
    val speedScheduleEnabled: Boolean = false,
    val speedScheduleStart: Int = 1320,
    val speedScheduleEnd: Int = 420,
    val scheduledDownloadKiB: Int = 1024,
    val scheduledUploadKiB: Int = 128,
    val directDownloadsEnabled: Boolean = false,
    val onlineSubtitlesEnabled: Boolean = false,
    val scheduleEndMinute: Int = 360,
    val notifyFinished: Boolean = true,
    val notifyErrors: Boolean = true,
    val showDetailedServiceNotification: Boolean = true
)

@Serializable
data class DropletBackupPayload(
    val schemaVersion: Int = 1,
    val appVersion: String = AppIdentity.VERSION_NAME,
    val exportedAtMillis: Long = System.currentTimeMillis(),
    val settings: BackupSettingsSnapshot = BackupSettingsSnapshot(),
    val categories: List<BackupCategoryEntry> = emptyList(),
    val torrents: List<BackupTorrentEntry> = emptyList(),
    val episodeMappings: List<BackupEpisodeMappingEntry> = emptyList(),
    val rssFeeds: List<BackupRssFeedEntry> = emptyList(),
    val bannedPeers: List<BackupBannedPeerEntry> = emptyList()
)

object BackupManager {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun exportToJson(
        settings: DropletSettings,
        categories: List<CategoryEntity>,
        torrents: List<TorrentMetaEntity>,
        episodeMappings: List<EpisodeMappingEntity>,
        rssFeeds: List<RssFeedEntity>,
        bannedPeers: List<BannedPeerEntity>,
        queueState: Map<String, TorrentQueueSnapshot> = emptyMap(),
        torrentBytesProvider: (String) -> ByteArray?
    ): String {
        val payload = DropletBackupPayload(
            settings = settings.toBackupSnapshot(),
            categories = categories.map { BackupCategoryEntry(it.name, it.colorHex, it.savePath) },
            torrents = torrents.map { t ->
                val snapshot = queueState[t.infoHash]
                val raw = snapshot?.torrentBytes ?: torrentBytesProvider(t.infoHash)
                BackupTorrentEntry(
                    infoHash = t.infoHash,
                    name = t.name,
                    savePath = t.savePath,
                    magnetOrSourceUri = t.magnetOrSourceUri.ifBlank { snapshot?.magnetUri.orEmpty() },
                    isPaused = t.isPaused,
                    sequentialDownload = t.sequentialDownload,
                    firstLastPiecePriority = t.firstLastPiecePriority,
                    downloadLimitKiB = t.downloadLimitKiB,
                    uploadLimitKiB = t.uploadLimitKiB,
                    category = t.category,
                    forceStart = t.forceStart,
                    superSeeding = t.superSeeding,
                    targetSavePath = t.targetSavePath,
                    safExportTreeUri = t.safExportTreeUri,
                    seedRatioLimitOverride = t.seedRatioLimitOverride,
                    seedTimeLimitOverrideMinutes = t.seedTimeLimitOverrideMinutes,
                    torrentFileBase64 = if (raw != null && raw.isNotEmpty()) {
                        Base64.encodeToString(raw, Base64.NO_WRAP)
                    } else "",
                    filePriorities = snapshot?.filePriorities.orEmpty(),
                    queuePosition = snapshot?.queuePosition ?: t.queuePosition
                )
            },
            episodeMappings = episodeMappings.map {
                BackupEpisodeMappingEntry(it.infoHash, it.fileIndex, it.seasonNumber, it.episodeNumber)
            },
            rssFeeds = rssFeeds.map {
                BackupRssFeedEntry(
                    title = it.title,
                    url = it.url,
                    autoDownload = it.autoDownload,
                    includeRegex = it.includeRegex,
                    excludeRegex = it.excludeRegex,
                    category = it.category,
                    savePath = it.savePath
                )
            },
            bannedPeers = bannedPeers.map { BackupBannedPeerEntry(it.ip, it.reason) }
        )
        return json.encodeToString(payload)
    }

    fun parseBackupJson(rawJson: String): Result<DropletBackupPayload> = runCatching {
        json.decodeFromString<DropletBackupPayload>(rawJson)
    }

    private fun DropletSettings.toBackupSnapshot() = BackupSettingsSnapshot(
        livingAppearance = com.eclipsevault.droplet.ui.theme.LivingAppearance.encode(livingAppearance),
        themeMode = themeMode.name,
        dynamicColor = dynamicColor,
        compactListMode = compactListMode,
        detailMode = detailMode.name,
        tmdbApiKey = tmdbApiKey,
        customAppPackage = customAppPackage,
        customAppLabel = customAppLabel,
        showDiscoverInNavigation = showDiscoverInNavigation,
        defaultSavePath = defaultSavePath,
        useIncompleteDir = useIncompleteDir,
        incompleteSavePath = incompleteSavePath,
        autoMoveOnComplete = autoMoveOnComplete,
        pauseOnLowStorage = pauseOnLowStorage,
        lowStorageThresholdMb = lowStorageThresholdMb,
        keepTorrentFiles = keepTorrentFiles,
        autoStartOnBoot = autoStartOnBoot,
        confirmExitSwipe = confirmExitSwipe,
        keepSeedingOnComplete = keepSeedingOnComplete,
        sequentialByDefault = sequentialByDefault,
        clipboardAutoDetect = clipboardAutoDetect,
        customDefaultTrackers = customDefaultTrackers,
        autoInjectDefaultTrackers = autoInjectDefaultTrackers,
        watchFolderEnabled = watchFolderEnabled,
        watchFolderDeleteAfterImport = watchFolderDeleteAfterImport,
        watchFolderIntervalMinutes = watchFolderIntervalMinutes,
        enableDht = enableDht,
        enablePex = enablePex,
        enableLsd = enableLsd,
        enableUpnp = enableUpnp,
        enableUtp = enableUtp,
        enableWebTorrentDiscovery = enableWebTorrentDiscovery,
        randomPortOnStart = randomPortOnStart,
        listenPort = listenPort,
        encryptionMode = encryptionMode.name,
        anonymousMode = anonymousMode,
        validateHttpsTrackers = validateHttpsTrackers,
        bindNetworkInterface = bindNetworkInterface,
        vpnKillSwitch = vpnKillSwitch,
        proxyType = proxyType.name,
        proxyHost = proxyHost,
        proxyPort = proxyPort,
        proxyRequiresAuth = proxyRequiresAuth,
        proxyHostnames = proxyHostnames,
        proxyPeerConnections = proxyPeerConnections,
        proxyTrackerConnections = proxyTrackerConnections,
        maxDownloadSpeedKiB = maxDownloadSpeedKiB,
        maxUploadSpeedKiB = maxUploadSpeedKiB,
        maxActiveDownloads = maxActiveDownloads,
        autoRecoverStalled = autoRecoverStalled,
        maxActiveSeeds = maxActiveSeeds,
        maxActiveTorrents = maxActiveTorrents,
        maxConnections = maxConnections,
        seedRatioLimit = seedRatioLimit,
        seedTimeLimitMinutes = seedTimeLimitMinutes,
        removeTorrentOnSeedLimit = removeTorrentOnSeedLimit,
        wifiOnly = wifiOnly,
        meteredLimitMiB = meteredLimitMiB,
        chargingOnly = chargingOnly,
        pauseOnLowBattery = pauseOnLowBattery,
        lowBatteryThreshold = lowBatteryThreshold,
        autoStopServiceWhenIdle = autoStopServiceWhenIdle,
        keepCpuAwakeWhileDownloading = keepCpuAwakeWhileDownloading,
        keepWifiAwakeWhileDownloading = keepWifiAwakeWhileDownloading,
        scheduleEnabled = scheduleEnabled,
        scheduleStartMinute = scheduleStartMinute,
        speedScheduleEnabled = speedScheduleEnabled,
        speedScheduleStart = speedScheduleStart,
        speedScheduleEnd = speedScheduleEnd,
        scheduledDownloadKiB = scheduledDownloadKiB,
        scheduledUploadKiB = scheduledUploadKiB,
        directDownloadsEnabled = directDownloadsEnabled,
        onlineSubtitlesEnabled = onlineSubtitlesEnabled,
        scheduleEndMinute = scheduleEndMinute,
        notifyFinished = notifyFinished,
        notifyErrors = notifyErrors,
        showDetailedServiceNotification = showDetailedServiceNotification
    )
}
