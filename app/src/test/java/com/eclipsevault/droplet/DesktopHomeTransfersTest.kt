package com.eclipsevault.droplet

import com.eclipsevault.droplet.core.desktop.DesktopJob
import com.eclipsevault.droplet.core.torrent.TorrentFilter
import com.eclipsevault.droplet.core.torrent.TorrentSort
import com.eclipsevault.droplet.ui.screens.visibleDesktopTransfers
import org.junit.Assert.assertEquals
import org.junit.Test

class DesktopHomeTransfersTest {
    @Test fun desktopRowsUseHomeFiltersAndSort() {
        val downloads = listOf(
            DesktopJob("slow", "Ubuntu Server", "Downloading", downloadBytesPerSecond = 10),
            DesktopJob("metadata", "Ubuntu Desktop", "Fetching metadata", downloadBytesPerSecond = 20),
            DesktopJob("paused", "Ubuntu Studio", "Paused"),
            DesktopJob("other", "Debian", "Downloading", downloadBytesPerSecond = 30)
        )
        assertEquals(listOf("metadata", "slow"), visibleDesktopTransfers(
            downloads, TorrentFilter.DOWNLOADING, TorrentSort.DOWNLOAD_SPEED, " ubuntu "
        ).map { it.id })
        assertEquals(listOf("paused"), visibleDesktopTransfers(
            downloads, TorrentFilter.PAUSED, TorrentSort.NAME, ""
        ).map { it.id })
    }
}
