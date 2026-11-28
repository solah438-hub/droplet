package com.eclipsevault.droplet

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.eclipsevault.droplet.core.torrent.isTransferCompletion
import com.eclipsevault.droplet.core.torrent.transferAlertName
import com.eclipsevault.droplet.data.db.DropletDatabase
import com.eclipsevault.droplet.data.db.TorrentMetaEntity
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class TransferAlertsTest {
    @Test fun skipsRestoredFilesEmptySelectionsAndUnfinishedTransfers() {
        assertTrue(isTransferCompletion(true, true, 100, 100, 5))
        assertFalse(isTransferCompletion(true, true, 100, 100, 0))
        assertFalse(isTransferCompletion(true, true, 0, 0, 5))
        assertFalse(isTransferCompletion(true, false, 100, 100, 5))
        assertFalse(isTransferCompletion(true, true, 100, 99, 5))
        assertFalse(isTransferCompletion(false, true, 100, 100, 5))
    }

    @Test fun replacesHashPlaceholdersWithAReadableNameOrNoName() {
        val hash = "ab12".repeat(10)
        assertEquals("Ubuntu 26.04", transferAlertName(hash, hash.uppercase(), " Ubuntu 26.04 "))
        assertNull(transferAlertName(hash, " ", hash, "0123".repeat(16)))
    }

    @Test fun onlyOneCompletionCanBeClaimedPerTorrentEntry() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, DropletDatabase::class.java).build()
        try {
            val dao = database.torrentDao()
            val transfer = TorrentMetaEntity(
                infoHash = "transfer",
                name = "Transfer",
                savePath = "",
                magnetOrSourceUri = "",
                addedAtMillis = 1,
                isPaused = false,
                sequentialDownload = false,
                firstLastPiecePriority = false
            )
            dao.upsert(transfer)
            assertEquals(1, List(4) { async { dao.claimCompletion("transfer", 1) } }.awaitAll().sum())
            dao.setPaused("transfer", true)
            assertTrue(dao.getByHash("transfer")!!.completionHandled)
            dao.deleteByHash("transfer")
            dao.upsert(transfer.copy(addedAtMillis = 2))
            assertEquals(0, dao.claimCompletion("transfer", 1))
            assertEquals(1, dao.claimCompletion("transfer", 2))
        } finally {
            database.close()
        }
    }

    @Test fun upgradeMarksExistingCompletedDownloadsAndKeepsIncompleteOnesEligible() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .callback(object : SupportSQLiteOpenHelper.Callback(5) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE torrents (id INTEGER, stateName TEXT, totalSizeBytes INTEGER, downloadedBytes INTEGER)")
                    db.execSQL("INSERT INTO torrents VALUES (1, 'SEEDING', 100, 100), (2, 'PAUSED', 50, 50), (3, 'PAUSED', 50, 10), (4, 'METADATA', 0, 0)")
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, old: Int, new: Int) = Unit
            })
            .build()
        FrameworkSQLiteOpenHelperFactory().create(config).use { helper ->
            val db = helper.writableDatabase
            DropletDatabase.MIGRATION_5_6.migrate(db)
            db.query("SELECT completionHandled FROM torrents ORDER BY id").use { cursor ->
                val handled = buildList { while (cursor.moveToNext()) add(cursor.getInt(0)) }
                assertEquals(listOf(1, 1, 0, 0), handled)
            }
        }
    }
}
