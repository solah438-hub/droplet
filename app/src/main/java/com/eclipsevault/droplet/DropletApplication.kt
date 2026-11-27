package com.eclipsevault.droplet

import android.app.Application
import com.eclipsevault.droplet.core.desktop.DesktopHandoff
import com.eclipsevault.droplet.core.rss.RssManager
import com.eclipsevault.droplet.core.search.TorrentSearchClient
import com.eclipsevault.droplet.core.stream.TorrentStreamServer
import com.eclipsevault.droplet.core.tmdb.TmdbClient
import com.eclipsevault.droplet.core.torrent.TorrentEngine
import com.eclipsevault.droplet.core.update.AppUpdates
import com.eclipsevault.droplet.data.db.DropletDatabase
import com.eclipsevault.droplet.data.repository.TorrentRepository
import com.eclipsevault.droplet.data.settings.SettingsRepository

class DropletApplication : Application() {
    val database: DropletDatabase by lazy { DropletDatabase.getInstance(this) }
    val torrentRepository: TorrentRepository by lazy { TorrentRepository(database) }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(this) }
    val torrentEngine: TorrentEngine by lazy { TorrentEngine(this, torrentRepository, settingsRepository) }
    val desktopHandoff: DesktopHandoff by lazy { DesktopHandoff(this) }
    val appUpdates: AppUpdates by lazy { AppUpdates(this) }
    val tmdbClient: TmdbClient by lazy { TmdbClient() }
    val rssManager: RssManager by lazy { RssManager() }
    val torrentSearchClient: TorrentSearchClient by lazy { TorrentSearchClient(cacheDir) }
    val torrentStreamServer: TorrentStreamServer by lazy {
        TorrentStreamServer(
            resolveFile = { hash, idx -> torrentEngine.resolveTorrentFile(hash, idx) },
            prepareByteRange = { hash, idx, offset, len ->
                torrentEngine.prepareStreamByteRange(hash, idx, offset, len)
            }
        )
    }

    override fun onTerminate() {
        runCatching { torrentStreamServer.stop() }
        super.onTerminate()
    }
}
