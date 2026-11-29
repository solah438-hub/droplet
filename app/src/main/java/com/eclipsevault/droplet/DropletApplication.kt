package com.eclipsevault.droplet

import android.app.Application
import android.content.res.Configuration
import com.eclipsevault.droplet.core.desktop.DesktopHandoff
import com.eclipsevault.droplet.core.rss.RssManager
import com.eclipsevault.droplet.core.search.TorrentSearchClient
import com.eclipsevault.droplet.core.stream.TorrentStreamServer
import com.eclipsevault.droplet.core.tmdb.TmdbClient
import com.eclipsevault.droplet.core.torrent.TorrentEngine
import com.eclipsevault.droplet.core.torrent.TransferAnalytics
import com.eclipsevault.droplet.core.update.AppUpdates
import com.eclipsevault.droplet.data.db.DropletDatabase
import com.eclipsevault.droplet.data.repository.TorrentRepository
import com.eclipsevault.droplet.data.settings.SettingsRepository
import com.eclipsevault.droplet.widget.TransferWidgets
import com.eclipsevault.droplet.widget.WidgetAppearance
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class DropletApplication : Application() {
    private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val configurationVersion = MutableStateFlow(0)
    val database: DropletDatabase by lazy { DropletDatabase.getInstance(this) }
    val torrentRepository: TorrentRepository by lazy { TorrentRepository(database) }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(this) }
    val torrentEngine: TorrentEngine by lazy { TorrentEngine(this, torrentRepository, settingsRepository) }
    internal val transferAnalytics by lazy { TransferAnalytics(this) }
    val desktopHandoff: DesktopHandoff by lazy { DesktopHandoff(this) }
    val appUpdates: AppUpdates by lazy { AppUpdates(this) }
    val tmdbClient: TmdbClient by lazy {
        TmdbClient().withDiscoverCache(filesDir.resolve("discover_metadata"), cacheDir.resolve("discover_metadata"))
    }
    val rssManager: RssManager by lazy { RssManager() }
    val torrentSearchClient: TorrentSearchClient by lazy { TorrentSearchClient() }
    val torrentStreamServer: TorrentStreamServer by lazy {
        TorrentStreamServer(
            resolveFile = { hash, idx -> torrentEngine.resolveTorrentFile(hash, idx) },
            prepareByteRange = { hash, idx, offset, len ->
                torrentEngine.prepareStreamByteRange(hash, idx, offset, len)
            }
        )
    }

    override fun onCreate() {
        super.onCreate()
        widgetScope.launch {
            settingsRepository.settingsFlow.map(::WidgetAppearance).distinctUntilChanged()
                .combine(configurationVersion) { theme, _ -> theme }
                .collect { TransferWidgets.applyAppearance(this@DropletApplication, it) }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        configurationVersion.update { it + 1 }
    }

    override fun onTerminate() {
        runCatching { torrentStreamServer.stop() }
        super.onTerminate()
    }
}
