package com.eclipsevault.droplet

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.eclipsevault.droplet.core.storage.cleanupFiles
import com.eclipsevault.droplet.core.tmdb.DiscoverDiskCache
import com.eclipsevault.droplet.core.torrent.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TransferToolsTest {
    @get:Rule val files = TemporaryFolder()

    @Test fun discoverCacheSurvivesRecreationAndKeepsCredentialsSeparate() {
        val directory = files.newFolder()
        val original = DiscoverDiskCache(directory)
        val body = """{"results":[{"id":123}]}"""
        val refreshed = """{"results":[]}"""
        assertEquals(body, original.readThrough("catalog", "first") { body })
        directory.listFiles().orEmpty().forEach { it.setLastModified(1_000L) }
        val reopened = DiscoverDiskCache(directory)
        assertEquals(body, reopened.readThrough("catalog", "first") { error("Saved result went to network") })
        assertEquals(refreshed, reopened.readThrough("catalog", "second") { refreshed })
        assertThrows(IOException::class.java) {
            reopened.readThrough("catalog", "first", refresh = true) { throw IOException("offline") }
        }
        assertEquals(body, reopened.readThrough("catalog", "first") { error("Failed refresh removed saved results") })
        assertEquals(refreshed, reopened.readThrough("catalog", "first", refresh = true) { refreshed })
        assertEquals(refreshed, DiscoverDiskCache(directory).readThrough("catalog", "first") { error("Refresh was not saved") })
        assertEquals(2, directory.listFiles()?.size)
        assertTrue(directory.listFiles().orEmpty().all { !it.name.contains("first") && !it.name.contains("second") })
    }

    @Test fun previousDiscoverCacheIsMovedIntoPermanentStorageOnRead() {
        val legacy = files.newFolder()
        val permanent = files.newFolder()
        val body = """{"results":[{"id":123}]}"""
        DiscoverDiskCache(legacy).readThrough("catalog", "key") { body }
        assertEquals(body, DiscoverDiskCache(permanent, legacy).readThrough("catalog", "key") { error("Old result went to network") })
        assertEquals(body, DiscoverDiskCache(permanent).readThrough("catalog", "key") { error("Old result was not persisted") })
    }

    @Test fun stalledRecoveryRespectsProgressRulesAndBackoff() {
        val recovery = StalledRecovery()
        val original = torrent("stalled")
        assertNull(recovery.next(listOf(original), true, 0L))
        assertNull(recovery.next(listOf(original), true, 89_999L))
        assertEquals("stalled", recovery.next(listOf(original), true, 90_000L))
        assertNull(recovery.next(listOf(original), true, 150_000L))
        assertEquals("stalled", recovery.next(listOf(original), true, 270_000L))
        assertNull(recovery.next(listOf(original.copy(downloadedBytes = 1)), true, 640_000L))
        assertNull(recovery.next(listOf(original), false, 800_000L))
        assertNull(recovery.next(listOf(original.copy(state = TorrentState.PAUSED)), true, 900_000L))
    }

    @Test fun analyticsDoesNotDoubleCountDuplicateOrRegressedSessionSamples() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val analytics = TransferAnalytics(context)
        val day = 1_760_000_000_000L
        val start = SessionStatsUi(isRunning = true, sessionGeneration = 1L, sessionDownloadedBytes = 50L, sessionUploadedBytes = 5L)
        analytics.sample(start, day)
        analytics.sample(start, day)
        analytics.sample(start.copy(sessionDownloadedBytes = 0L), day)
        analytics.sample(start.copy(sessionDownloadedBytes = 70L), day)
        analytics.sample(start.copy(sessionGeneration = 2L, sessionDownloadedBytes = 6L, sessionUploadedBytes = 3L), day)
        val rows = analytics.usage.value
        assertEquals(76L, rows.sumOf { it.downloaded })
        assertEquals(8L, rows.sumOf { it.uploaded })
        assertEquals(rows, TransferAnalytics(context).usage.value)
        assertTrue(transferUsageCsv(rows).contains(",76,8"))
    }

    @Test fun storageCleanupPreviewOnlyIncludesMatchedFiles() {
        val folder = files.newFolder()
        folder.resolve("old.resume").writeText("stale")
        folder.resolve("content.mkv").writeText("content")
        folder.resolve("directory.resume").mkdir()
        val preview = cleanupFiles(folder, "Unused state") { it.extension == "resume" }
        assertEquals(1, preview.size)
        assertEquals(5L, preview.single().bytes)
        assertTrue(preview.single().path.endsWith("old.resume"))
    }

    private fun torrent(hash: String) = TorrentItemUi(
        hash, "Transfer", TorrentState.DOWNLOADING, .2f, 100, 0, 0, 0, 0, -1, 0, 0, 0, 0, 0f, 0, "", false, false
    )
}
