package com.eclipsevault.droplet.data.settings

import android.content.Context
import android.os.Environment
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataMigration
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.eclipsevault.droplet.ui.theme.AppThemeMode
import com.eclipsevault.droplet.ui.theme.LivingAppearance
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.File
import java.io.IOException

private val livingDefaultChecked = booleanPreferencesKey("living_default_checked")
private val Context.dropletDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "droplet_settings",
    produceMigrations = { context ->
        listOf(object : DataMigration<Preferences> {
            override suspend fun shouldMigrate(currentData: Preferences) = currentData[livingDefaultChecked] != true

            override suspend fun migrate(currentData: Preferences): Preferences {
                @Suppress("DEPRECATION")
                val app = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
                return currentData.toMutablePreferences().apply {
                    val key = SettingsRepository.KEY_LIVING_APPEARANCE
                    if (this[key] == null && app != null && app.firstInstallTime > 0 && app.firstInstallTime == app.lastUpdateTime) {
                        this[key] = LivingAppearance.encode(LivingAppearance.freshInstall())
                    }
                    this[livingDefaultChecked] = true
                }
            }

            override suspend fun cleanUp() = Unit
        })
    }
)

enum class EncryptionMode(val label: String) {
    ENABLED("Enabled (Prefer encrypted)"),
    FORCED("Forced (Encrypted only)"),
    DISABLED("Disabled")
}

enum class ProxyTypeOption(val label: String) {
    NONE("None"),
    SOCKS4("SOCKS4"),
    SOCKS5("SOCKS5"),
    HTTP("HTTP")
}

enum class TorrentDetailMode(val label: String) {
    MEDIA("TMDB Media"),
    STANDARD("Standard")
}

data class DropletSettings(
    // Appearance
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val compactListMode: Boolean = false,
    val detailMode: TorrentDetailMode = TorrentDetailMode.MEDIA,
    val discoverWatchlist: String = "",
    val livingAppearance: LivingAppearance = LivingAppearance(),
    val detailModeOnboarded: Boolean = false,
    val speedScheduleEnabled: Boolean = false,
    val speedScheduleStart: Int = 1320,
    val speedScheduleEnd: Int = 420,
    val scheduledDownloadKiB: Int = 1024,
    val scheduledUploadKiB: Int = 128,
    val directDownloadsEnabled: Boolean = false,
    val onlineSubtitlesEnabled: Boolean = false,
    val openSubtitlesKey: String = "",
    val subDlKey: String = "",
    val tmdbApiKey: String = "",
    // Custom Nav Bar App Shortcut
    val customAppPackage: String = "",
    val customAppLabel: String = "",
    val showDiscoverInNavigation: Boolean = true,
    // General & Storage
    val defaultSavePath: String = "",
    val defaultSaveTreeUri: String = "",
    val downloadFolderConfirmed: Boolean = false,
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
    // Automation: Watch Folder & Trackers & Search
    val customDefaultTrackers: String = "",
    val autoInjectDefaultTrackers: Boolean = false,
    val watchFolderEnabled: Boolean = false,
    val watchFolderTreeUri: String = "",
    val watchFolderDeleteAfterImport: Boolean = false,
    val watchFolderIntervalMinutes: Int = 15,
    // Network & Peer Discovery
    val enableDht: Boolean = true,
    val enablePex: Boolean = true,
    val enableLsd: Boolean = true,
    val enableUpnp: Boolean = true,
    val enableUtp: Boolean = true,
    val enableWebTorrentDiscovery: Boolean = true,
    val randomPortOnStart: Boolean = true,
    val listenPort: Int = 6881,
    val encryptionMode: EncryptionMode = EncryptionMode.ENABLED,
    val anonymousMode: Boolean = false,
    val validateHttpsTrackers: Boolean = true,
    val bindNetworkInterface: String = "",
    val vpnKillSwitch: Boolean = false,
    // Proxy
    val proxyType: ProxyTypeOption = ProxyTypeOption.NONE,
    val proxyHost: String = "",
    val proxyPort: Int = 1080,
    val proxyRequiresAuth: Boolean = false,
    val proxyUsername: String = "",
    val proxyPassword: String = "",
    val proxyHostnames: Boolean = true,
    val proxyPeerConnections: Boolean = true,
    val proxyTrackerConnections: Boolean = true,
    // IP Filter
    val ipFilterEnabled: Boolean = false,
    val ipFilterFilePath: String = "",
    // Bandwidth & Queue & Seeding Limits
    val maxDownloadSpeedKiB: Int = 0, // 0 = unlimited
    val maxUploadSpeedKiB: Int = 0,
    val maxActiveDownloads: Int = 4,
    val autoRecoverStalled: Boolean = false,
    val maxActiveSeeds: Int = 4,
    val maxActiveTorrents: Int = 8,
    val maxConnections: Int = 200,
    val seedRatioLimit: Float = 0f,          // 0f = unlimited
    val seedTimeLimitMinutes: Int = 0,       // 0 = unlimited
    val removeTorrentOnSeedLimit: Boolean = false,
    // Power & Scheduling
    val wifiOnly: Boolean = false,
    val meteredLimitMiB: Int = 0,
    val meteredOverrideUntilMillis: Long = 0L,
    val transferProfileId: String? = null,
    val transferProfileExpires: Long = 0L,
    val previousTransferProfileId: String? = null,
    val previousTransferProfileExpires: Long = 0L,
    val savedTransferProfileId: String? = null,
    val chargingOnly: Boolean = false,
    val pauseOnLowBattery: Boolean = true,
    val lowBatteryThreshold: Int = 15,
    val autoStopServiceWhenIdle: Boolean = false,
    val keepCpuAwakeWhileDownloading: Boolean = false,
    val keepWifiAwakeWhileDownloading: Boolean = false,
    val scheduleEnabled: Boolean = false,
    val scheduleStartMinute: Int = 0,   // 00:00
    val scheduleEndMinute: Int = 360,   // 06:00
    // Notifications
    val notifyFinished: Boolean = true,
    val notifyErrors: Boolean = true,
    val showDetailedServiceNotification: Boolean = true
)

class SettingsRepository(private val context: Context) {

    val defaultAppDownloadDir: File by lazy {
        val ext = runCatching { context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) }.getOrNull()
        val base = ext ?: File(context.filesDir, "DropletDownloads")
        runCatching { if (!base.exists()) base.mkdirs() }
        base
    }

    val defaultIncompleteDir: File by lazy {
        val base = File(defaultAppDownloadDir, ".incomplete")
        runCatching { if (!base.exists()) base.mkdirs() }
        base
    }

    val settingsFlow: Flow<DropletSettings> = context.dropletDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            DropletSettings(
                themeMode = prefs[KEY_THEME_MODE]?.let { runCatching { AppThemeMode.valueOf(it) }.getOrNull() }
                    ?: AppThemeMode.SYSTEM,
                dynamicColor = prefs[KEY_DYNAMIC_COLOR] ?: false,
                compactListMode = prefs[KEY_COMPACT_LIST] ?: false,
                detailMode = prefs[KEY_DETAIL_MODE]?.let { runCatching { TorrentDetailMode.valueOf(it) }.getOrNull() }
                    ?: TorrentDetailMode.MEDIA,
                discoverWatchlist = prefs[KEY_DISCOVER_WATCHLIST] ?: "",
                livingAppearance = LivingAppearance.decode(prefs[KEY_LIVING_APPEARANCE].orEmpty()),
                detailModeOnboarded = prefs[KEY_DETAIL_MODE_ONBOARDED] == true || prefs[LEGACY_DETAIL_MODE_ONBOARDED] == true,
                speedScheduleEnabled = prefs[KEY_SPEED_SCHEDULE] ?: false,
                speedScheduleStart = prefs[KEY_SPEED_START] ?: 1320,
                speedScheduleEnd = prefs[KEY_SPEED_END] ?: 420,
                scheduledDownloadKiB = prefs[KEY_SPEED_DOWN] ?: 1024,
                scheduledUploadKiB = prefs[KEY_SPEED_UP] ?: 128,
                directDownloadsEnabled = prefs[KEY_DIRECT_DOWNLOADS] ?: false,
                onlineSubtitlesEnabled = prefs[KEY_ONLINE_SUBTITLES] ?: false,
                openSubtitlesKey = prefs[KEY_OPEN_SUBTITLES_KEY] ?: "",
                subDlKey = prefs[KEY_SUBDL_KEY] ?: "",
                tmdbApiKey = prefs[KEY_TMDB_API_KEY] ?: "",
                customAppPackage = prefs[KEY_CUSTOM_APP_PACKAGE] ?: "",
                customAppLabel = prefs[KEY_CUSTOM_APP_LABEL] ?: "",
                showDiscoverInNavigation = prefs[KEY_SHOW_DISCOVER_IN_NAVIGATION] ?: true,
                defaultSavePath = prefs[KEY_DEFAULT_SAVE_PATH]?.takeIf { it.isNotBlank() }
                    ?: defaultAppDownloadDir.absolutePath,
                defaultSaveTreeUri = prefs[KEY_DEFAULT_SAVE_TREE_URI] ?: "",
                downloadFolderConfirmed = prefs[KEY_DOWNLOAD_FOLDER_CONFIRMED] == true,
                useIncompleteDir = prefs[KEY_USE_INCOMPLETE_DIR] ?: false,
                incompleteSavePath = prefs[KEY_INCOMPLETE_SAVE_PATH]?.takeIf { it.isNotBlank() }
                    ?: defaultIncompleteDir.absolutePath,
                autoMoveOnComplete = prefs[KEY_AUTO_MOVE_ON_COMPLETE] ?: false,
                pauseOnLowStorage = prefs[KEY_PAUSE_ON_LOW_STORAGE] ?: true,
                lowStorageThresholdMb = prefs[KEY_LOW_STORAGE_THRESHOLD_MB] ?: 512,
                keepTorrentFiles = prefs[KEY_KEEP_TORRENT_FILES] ?: true,
                autoStartOnBoot = prefs[KEY_AUTO_START_BOOT] ?: false,
                confirmExitSwipe = prefs[KEY_CONFIRM_EXIT] ?: true,
                keepSeedingOnComplete = prefs[KEY_KEEP_SEEDING] ?: true,
                sequentialByDefault = prefs[KEY_SEQUENTIAL_DEFAULT] ?: false,
                clipboardAutoDetect = prefs[KEY_CLIPBOARD_AUTO_DETECT] ?: true,
                customDefaultTrackers = prefs[KEY_CUSTOM_DEFAULT_TRACKERS] ?: "",
                autoInjectDefaultTrackers = prefs[KEY_AUTO_INJECT_DEFAULT_TRACKERS] ?: false,
                watchFolderEnabled = prefs[KEY_WATCH_FOLDER_ENABLED] ?: false,
                watchFolderTreeUri = prefs[KEY_WATCH_FOLDER_TREE_URI] ?: "",
                watchFolderDeleteAfterImport = prefs[KEY_WATCH_FOLDER_DELETE] ?: false,
                watchFolderIntervalMinutes = prefs[KEY_WATCH_FOLDER_INTERVAL_MIN] ?: 15,
                enableDht = prefs[KEY_DHT] ?: true,
                enablePex = prefs[KEY_PEX] ?: true,
                enableLsd = prefs[KEY_LSD] ?: true,
                enableUpnp = prefs[KEY_UPNP] ?: true,
                enableUtp = prefs[KEY_UTP] ?: true,
                enableWebTorrentDiscovery = prefs[KEY_WEBTORRENT_DISCOVERY] ?: true,
                randomPortOnStart = prefs[KEY_RANDOM_PORT] ?: true,
                listenPort = prefs[KEY_LISTEN_PORT] ?: 6881,
                encryptionMode = prefs[KEY_ENCRYPTION]?.let { runCatching { EncryptionMode.valueOf(it) }.getOrNull() }
                    ?: EncryptionMode.ENABLED,
                anonymousMode = prefs[KEY_ANONYMOUS] ?: false,
                validateHttpsTrackers = prefs[KEY_VALIDATE_HTTPS] ?: true,
                bindNetworkInterface = prefs[KEY_BIND_NETWORK_INTERFACE] ?: "",
                vpnKillSwitch = prefs[KEY_VPN_KILL_SWITCH] ?: false,
                proxyType = prefs[KEY_PROXY_TYPE]?.let { runCatching { ProxyTypeOption.valueOf(it) }.getOrNull() }
                    ?: ProxyTypeOption.NONE,
                proxyHost = prefs[KEY_PROXY_HOST] ?: "",
                proxyPort = prefs[KEY_PROXY_PORT] ?: 1080,
                proxyRequiresAuth = prefs[KEY_PROXY_AUTH] ?: false,
                proxyUsername = prefs[KEY_PROXY_USER] ?: "",
                proxyPassword = prefs[KEY_PROXY_PASS] ?: "",
                proxyHostnames = prefs[KEY_PROXY_HOSTNAMES] ?: true,
                proxyPeerConnections = prefs[KEY_PROXY_PEER_CONNS] ?: true,
                proxyTrackerConnections = prefs[KEY_PROXY_TRACKER_CONNS] ?: true,
                ipFilterEnabled = prefs[KEY_IP_FILTER_ENABLED] ?: false,
                ipFilterFilePath = prefs[KEY_IP_FILTER_PATH] ?: "",
                maxDownloadSpeedKiB = prefs[KEY_MAX_DOWN_KIB] ?: 0,
                maxUploadSpeedKiB = prefs[KEY_MAX_UP_KIB] ?: 0,
                maxActiveDownloads = prefs[KEY_MAX_ACTIVE_DOWN] ?: 4,
                autoRecoverStalled = prefs[KEY_AUTO_RECOVER_STALLED] ?: false,
                maxActiveSeeds = prefs[KEY_MAX_ACTIVE_SEEDS] ?: 4,
                maxActiveTorrents = prefs[KEY_MAX_ACTIVE_TORRENTS] ?: 8,
                maxConnections = prefs[KEY_MAX_CONNECTIONS] ?: 200,
                seedRatioLimit = prefs[KEY_SEED_RATIO_LIMIT] ?: 0f,
                seedTimeLimitMinutes = prefs[KEY_SEED_TIME_LIMIT_MIN] ?: 0,
                removeTorrentOnSeedLimit = prefs[KEY_REMOVE_ON_SEED_LIMIT] ?: false,
                wifiOnly = prefs[KEY_WIFI_ONLY] ?: false,
                meteredLimitMiB = (prefs[KEY_METERED_LIMIT_MIB] ?: 0).coerceIn(0, 100_000),
                meteredOverrideUntilMillis = prefs[KEY_METERED_OVERRIDE_UNTIL] ?: 0L,
                transferProfileId = prefs[TransferProfiles.active],
                transferProfileExpires = prefs[TransferProfiles.expires] ?: 0L,
                previousTransferProfileId = prefs[TransferProfiles.previous],
                previousTransferProfileExpires = prefs[TransferProfiles.previousExpires] ?: 0L,
                savedTransferProfileId = prefs[TransferProfiles.saved],
                chargingOnly = prefs[KEY_CHARGING_ONLY] ?: false,
                pauseOnLowBattery = prefs[KEY_LOW_BATTERY_PAUSE] ?: true,
                lowBatteryThreshold = prefs[KEY_LOW_BATTERY_THRESHOLD] ?: 15,
                autoStopServiceWhenIdle = prefs[KEY_AUTO_STOP_IDLE] ?: false,
                keepCpuAwakeWhileDownloading = prefs[KEY_KEEP_CPU_AWAKE] ?: false,
                keepWifiAwakeWhileDownloading = prefs[KEY_KEEP_WIFI_AWAKE] ?: false,
                scheduleEnabled = prefs[KEY_SCHEDULE_ENABLED] ?: false,
                scheduleStartMinute = prefs[KEY_SCHEDULE_START] ?: 0,
                scheduleEndMinute = prefs[KEY_SCHEDULE_END] ?: 360,
                notifyFinished = prefs[KEY_NOTIFY_FINISHED] ?: true,
                notifyErrors = prefs[KEY_NOTIFY_ERRORS] ?: true,
                showDetailedServiceNotification = prefs[KEY_NOTIFY_SERVICE_DETAIL] ?: true
            )
        }

    suspend fun update(transform: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.dropletDataStore.edit(transform)
    }

    suspend fun resetPreferences() {
        context.dropletDataStore.edit { prefs ->
            val confirmed = prefs[KEY_DETAIL_MODE_ONBOARDED] == true || prefs[LEGACY_DETAIL_MODE_ONBOARDED] == true
            val folderConfirmed = prefs[KEY_DOWNLOAD_FOLDER_CONFIRMED] == true
            val folderPath = prefs[KEY_DEFAULT_SAVE_PATH]
            val folderTree = prefs[KEY_DEFAULT_SAVE_TREE_URI]
            prefs.clear()
            if (confirmed) prefs[KEY_DETAIL_MODE_ONBOARDED] = true
            if (folderConfirmed) {
                prefs[KEY_DOWNLOAD_FOLDER_CONFIRMED] = true
                folderPath?.let { prefs[KEY_DEFAULT_SAVE_PATH] = it }
                folderTree?.let { prefs[KEY_DEFAULT_SAVE_TREE_URI] = it }
            }
        }
    }

    companion object {
        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        val KEY_DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val KEY_COMPACT_LIST = booleanPreferencesKey("compact_list")
        val KEY_DETAIL_MODE = stringPreferencesKey("detail_mode")
        val KEY_DISCOVER_WATCHLIST = stringPreferencesKey("discover_watchlist")
        val KEY_LIVING_APPEARANCE = stringPreferencesKey("living_appearance")
        private val LEGACY_DETAIL_MODE_ONBOARDED = booleanPreferencesKey("detail_mode_onboarded")
        val KEY_DETAIL_MODE_ONBOARDED = booleanPreferencesKey("detail_mode_setup_confirmed")
        val KEY_SPEED_SCHEDULE = booleanPreferencesKey("speed_schedule")
        val KEY_SPEED_START = intPreferencesKey("speed_start")
        val KEY_SPEED_END = intPreferencesKey("speed_end")
        val KEY_SPEED_DOWN = intPreferencesKey("speed_down")
        val KEY_SPEED_UP = intPreferencesKey("speed_up")
        val KEY_DIRECT_DOWNLOADS = booleanPreferencesKey("direct_downloads")
        val KEY_ONLINE_SUBTITLES = booleanPreferencesKey("online_subtitles")
        val KEY_OPEN_SUBTITLES_KEY = stringPreferencesKey("open_subtitles_key")
        val KEY_SUBDL_KEY = stringPreferencesKey("subdl_key")
        val KEY_TMDB_API_KEY = stringPreferencesKey("tmdb_api_key")
        val KEY_CUSTOM_APP_PACKAGE = stringPreferencesKey("custom_app_package")
        val KEY_CUSTOM_APP_LABEL = stringPreferencesKey("custom_app_label")
        val KEY_SHOW_DISCOVER_IN_NAVIGATION = booleanPreferencesKey("show_discover_in_navigation")
        val KEY_DEFAULT_SAVE_PATH = stringPreferencesKey("default_save_path")
        val KEY_DEFAULT_SAVE_TREE_URI = stringPreferencesKey("default_save_tree_uri")
        val KEY_DOWNLOAD_FOLDER_CONFIRMED = booleanPreferencesKey("download_folder_confirmed")
        val KEY_USE_INCOMPLETE_DIR = booleanPreferencesKey("use_incomplete_dir")
        val KEY_INCOMPLETE_SAVE_PATH = stringPreferencesKey("incomplete_save_path")
        val KEY_AUTO_MOVE_ON_COMPLETE = booleanPreferencesKey("auto_move_on_complete")
        val KEY_PAUSE_ON_LOW_STORAGE = booleanPreferencesKey("pause_on_low_storage")
        val KEY_LOW_STORAGE_THRESHOLD_MB = intPreferencesKey("low_storage_threshold_mb")
        val KEY_KEEP_TORRENT_FILES = booleanPreferencesKey("keep_torrent_files")
        val KEY_AUTO_START_BOOT = booleanPreferencesKey("auto_start_boot")
        val KEY_CONFIRM_EXIT = booleanPreferencesKey("confirm_exit")
        val KEY_KEEP_SEEDING = booleanPreferencesKey("keep_seeding")
        val KEY_SEQUENTIAL_DEFAULT = booleanPreferencesKey("sequential_default")
        val KEY_CLIPBOARD_AUTO_DETECT = booleanPreferencesKey("clipboard_auto_detect")
        val KEY_CUSTOM_DEFAULT_TRACKERS = stringPreferencesKey("custom_default_trackers")
        val KEY_AUTO_INJECT_DEFAULT_TRACKERS = booleanPreferencesKey("auto_inject_default_trackers")
        val KEY_WATCH_FOLDER_ENABLED = booleanPreferencesKey("watch_folder_enabled")
        val KEY_WATCH_FOLDER_TREE_URI = stringPreferencesKey("watch_folder_tree_uri")
        val KEY_WATCH_FOLDER_DELETE = booleanPreferencesKey("watch_folder_delete")
        val KEY_WATCH_FOLDER_INTERVAL_MIN = intPreferencesKey("watch_folder_interval_min")
        val KEY_DHT = booleanPreferencesKey("enable_dht")
        val KEY_PEX = booleanPreferencesKey("enable_pex")
        val KEY_LSD = booleanPreferencesKey("enable_lsd")
        val KEY_UPNP = booleanPreferencesKey("enable_upnp")
        val KEY_UTP = booleanPreferencesKey("enable_utp")
        val KEY_WEBTORRENT_DISCOVERY = booleanPreferencesKey("enable_webtorrent_discovery")
        val KEY_RANDOM_PORT = booleanPreferencesKey("random_port")
        val KEY_LISTEN_PORT = intPreferencesKey("listen_port")
        val KEY_ENCRYPTION = stringPreferencesKey("encryption_mode")
        val KEY_ANONYMOUS = booleanPreferencesKey("anonymous_mode")
        val KEY_VALIDATE_HTTPS = booleanPreferencesKey("validate_https_trackers")
        val KEY_BIND_NETWORK_INTERFACE = stringPreferencesKey("bind_network_interface")
        val KEY_VPN_KILL_SWITCH = booleanPreferencesKey("vpn_kill_switch")
        val KEY_PROXY_TYPE = stringPreferencesKey("proxy_type")
        val KEY_PROXY_HOST = stringPreferencesKey("proxy_host")
        val KEY_PROXY_PORT = intPreferencesKey("proxy_port")
        val KEY_PROXY_AUTH = booleanPreferencesKey("proxy_auth")
        val KEY_PROXY_USER = stringPreferencesKey("proxy_user")
        val KEY_PROXY_PASS = stringPreferencesKey("proxy_pass")
        val KEY_PROXY_HOSTNAMES = booleanPreferencesKey("proxy_hostnames")
        val KEY_PROXY_PEER_CONNS = booleanPreferencesKey("proxy_peer_connections")
        val KEY_PROXY_TRACKER_CONNS = booleanPreferencesKey("proxy_tracker_connections")
        val KEY_IP_FILTER_ENABLED = booleanPreferencesKey("ip_filter_enabled")
        val KEY_IP_FILTER_PATH = stringPreferencesKey("ip_filter_path")
        val KEY_MAX_DOWN_KIB = intPreferencesKey("max_down_kib")
        val KEY_MAX_UP_KIB = intPreferencesKey("max_up_kib")
        val KEY_MAX_ACTIVE_DOWN = intPreferencesKey("max_active_down")
        val KEY_AUTO_RECOVER_STALLED = booleanPreferencesKey("auto_recover_stalled")
        val KEY_MAX_ACTIVE_SEEDS = intPreferencesKey("max_active_seeds")
        val KEY_MAX_ACTIVE_TORRENTS = intPreferencesKey("max_active_torrents")
        val KEY_MAX_CONNECTIONS = intPreferencesKey("max_connections")
        val KEY_SEED_RATIO_LIMIT = floatPreferencesKey("seed_ratio_limit")
        val KEY_SEED_TIME_LIMIT_MIN = intPreferencesKey("seed_time_limit_min")
        val KEY_REMOVE_ON_SEED_LIMIT = booleanPreferencesKey("remove_on_seed_limit")
        val KEY_WIFI_ONLY = booleanPreferencesKey("wifi_only")
        val KEY_METERED_LIMIT_MIB = intPreferencesKey("metered_limit_mib")
        val KEY_METERED_OVERRIDE_UNTIL = longPreferencesKey("metered_override_until")
        val KEY_CHARGING_ONLY = booleanPreferencesKey("charging_only")
        val KEY_LOW_BATTERY_PAUSE = booleanPreferencesKey("low_battery_pause")
        val KEY_LOW_BATTERY_THRESHOLD = intPreferencesKey("low_battery_threshold")
        val KEY_AUTO_STOP_IDLE = booleanPreferencesKey("auto_stop_idle")
        val KEY_KEEP_CPU_AWAKE = booleanPreferencesKey("keep_cpu_awake")
        val KEY_KEEP_WIFI_AWAKE = booleanPreferencesKey("keep_wifi_awake")
        val KEY_SCHEDULE_ENABLED = booleanPreferencesKey("schedule_enabled")
        val KEY_SCHEDULE_START = intPreferencesKey("schedule_start")
        val KEY_SCHEDULE_END = intPreferencesKey("schedule_end")
        val KEY_NOTIFY_FINISHED = booleanPreferencesKey("notify_finished")
        val KEY_NOTIFY_ERRORS = booleanPreferencesKey("notify_errors")
        val KEY_NOTIFY_SERVICE_DETAIL = booleanPreferencesKey("notify_service_detail")
    }
}
