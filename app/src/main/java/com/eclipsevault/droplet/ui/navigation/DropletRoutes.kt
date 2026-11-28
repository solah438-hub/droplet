package com.eclipsevault.droplet.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
data object TorrentsRoute

@Serializable
data class TorrentDetailRoute(val infoHash: String)

@Serializable
data object CreateTorrentRoute

@Serializable
data object RssFeedsRoute

@Serializable
data object DiscoverRoute

@Serializable
data class DiscoverShelfRoute(val id: String, val mediaKind: String = "")

@Serializable
data class DiscoverTitleRoute(val kind: String, val id: Int)

@Serializable
data object TorrentSearchRoute

@Serializable
data object DirectDownloadsRoute

@Serializable
data object SettingsRoute

@Serializable
data class SettingsCategoryRoute(val category: String)

@Serializable
data object ChangelogRoute

@Serializable
data object StorageDashboardRoute

@Serializable
data object TransferAnalyticsRoute

object SettingsCategories {
    const val GENERAL = "general"
    const val LIVING_THEME = "living_theme"
    const val APPEARANCE = "appearance"
    const val TRANSFER_DEFAULTS = "transfer_defaults"
    const val TRACKER_DEFAULTS = "tracker_defaults"
    const val APP_BEHAVIOR = "app_behavior"
    const val MEDIA = "media"
    const val SHORTCUT = "shortcut"
    const val DIRECT = "direct"
    const val NETWORK = "network"
    const val PROXY = "proxy"
    const val IP_FILTER = "ip_filter"
    const val BANDWIDTH = "bandwidth"
    const val POWER = "power"
    const val PROFILES = "profiles"
    const val SCHEDULE = "schedule"
    const val NOTIFICATIONS = "notifications"
    const val CATEGORIES = "categories"
    const val WATCH_FOLDER = "watch_folder"
    const val DIAGNOSTICS = "diagnostics"
    const val BACKUP = "backup"
    const val ABOUT = "about"
}
