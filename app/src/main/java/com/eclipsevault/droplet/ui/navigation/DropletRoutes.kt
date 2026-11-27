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
data object TorrentSearchRoute

@Serializable
data object SettingsRoute

@Serializable
data class SettingsCategoryRoute(val category: String)

@Serializable
data object ChangelogRoute

object SettingsCategories {
    const val GENERAL = "general"
    const val APPEARANCE = "appearance"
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
