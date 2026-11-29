package com.eclipsevault.droplet.data.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface TorrentDao {
    @Query("SELECT * FROM torrents ORDER BY addedAtMillis DESC")
    fun observeAll(): Flow<List<TorrentMetaEntity>>

    @Query("SELECT * FROM torrents WHERE infoHash = :infoHash LIMIT 1")
    fun observeByHash(infoHash: String): Flow<TorrentMetaEntity?>

    @Query("SELECT * FROM torrents ORDER BY addedAtMillis DESC")
    suspend fun getAll(): List<TorrentMetaEntity>

    @Query("SELECT * FROM torrents WHERE infoHash = :infoHash LIMIT 1")
    suspend fun getByHash(infoHash: String): TorrentMetaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: TorrentMetaEntity)

    @Query("UPDATE torrents SET isPaused = :paused, updatedAtMillis = :updatedAt WHERE infoHash = :infoHash")
    suspend fun setPaused(infoHash: String, paused: Boolean, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE torrents SET sequentialDownload = :sequential, updatedAtMillis = :updatedAt WHERE infoHash = :infoHash")
    suspend fun setSequential(infoHash: String, sequential: Boolean, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE torrents SET firstLastPiecePriority = :enabled, updatedAtMillis = :updatedAt WHERE infoHash = :infoHash")
    suspend fun setFirstLastPiece(infoHash: String, enabled: Boolean, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE torrents SET downloadLimitKiB = :downKiB, uploadLimitKiB = :upKiB, updatedAtMillis = :updatedAt WHERE infoHash = :infoHash")
    suspend fun setLimits(infoHash: String, downKiB: Int, upKiB: Int, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE torrents SET name = :name, updatedAtMillis = :updatedAt WHERE infoHash = :infoHash")
    suspend fun updateName(infoHash: String, name: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE torrents SET category = :category, updatedAtMillis = :updatedAt WHERE infoHash = :infoHash")
    suspend fun updateCategory(infoHash: String, category: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE torrents SET forceStart = :forceStart, updatedAtMillis = :updatedAt WHERE infoHash = :infoHash")
    suspend fun updateForceStart(infoHash: String, forceStart: Boolean, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE torrents SET superSeeding = :superSeeding, updatedAtMillis = :updatedAt WHERE infoHash = :infoHash")
    suspend fun updateSuperSeeding(infoHash: String, superSeeding: Boolean, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE torrents SET savePath = :savePath, updatedAtMillis = :updatedAt WHERE infoHash = :infoHash")
    suspend fun updateSavePath(infoHash: String, savePath: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE torrents SET savePath = :path, targetSavePath = '', updatedAtMillis = :updatedAt WHERE infoHash = :infoHash")
    suspend fun completeStorageMove(infoHash: String, path: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE torrents SET targetSavePath = :targetPath, updatedAtMillis = :updatedAt WHERE infoHash = :infoHash")
    suspend fun updateTargetSavePath(infoHash: String, targetPath: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE torrents SET safExported = :exported, updatedAtMillis = :updatedAt WHERE infoHash = :infoHash")
    suspend fun updateSafExported(infoHash: String, exported: Boolean, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE torrents SET seedRatioLimitOverride = :ratio, seedTimeLimitOverrideMinutes = :timeMinutes, updatedAtMillis = :updatedAt WHERE infoHash = :infoHash")
    suspend fun updateSeedLimits(
        infoHash: String,
        ratio: Float,
        timeMinutes: Int,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("UPDATE torrents SET category = '' WHERE category = :categoryName")
    suspend fun clearCategoryAssignments(categoryName: String)

    @Query(
        """
        UPDATE torrents SET
            name = :name,
            totalSizeBytes = :totalSizeBytes,
            downloadedBytes = :downloadedBytes,
            uploadedBytes = :uploadedBytes,
            progress = :progress,
            stateName = :stateName,
            lastError = :lastError,
            queuePosition = :queuePosition,
            updatedAtMillis = :updatedAt
        WHERE infoHash = :infoHash
        """
    )
    suspend fun updateRuntimeState(
        infoHash: String,
        name: String,
        totalSizeBytes: Long,
        downloadedBytes: Long,
        uploadedBytes: Long,
        progress: Float,
        stateName: String,
        lastError: String?,
        queuePosition: Int,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("DELETE FROM torrents WHERE infoHash = :infoHash")
    suspend fun deleteByHash(infoHash: String)

    @Query("""
        UPDATE torrents SET completionHandled = 1
        WHERE infoHash = :infoHash AND addedAtMillis = :addedAtMillis AND completionHandled = 0
    """)
    suspend fun claimCompletion(infoHash: String, addedAtMillis: Long): Int
}

@Dao
interface TmdbCacheDao {
    @Query("SELECT * FROM tmdb_cache WHERE infoHash = :infoHash LIMIT 1")
    suspend fun getByHash(infoHash: String): TmdbCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: TmdbCacheEntity)

    @Query("DELETE FROM tmdb_cache WHERE infoHash = :infoHash")
    suspend fun deleteByHash(infoHash: String)

    @Query("SELECT snapshotJson FROM tmdb_details_cache WHERE cacheKey = :key")
    suspend fun getDetails(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDetails(entry: TmdbDetailsCacheEntity)
}

@Dao
interface EpisodeMappingDao {
    @Query("SELECT * FROM episode_mappings")
    suspend fun getAll(): List<EpisodeMappingEntity>

    @Query("SELECT * FROM episode_mappings WHERE infoHash = :infoHash")
    fun observeByHash(infoHash: String): Flow<List<EpisodeMappingEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(mapping: EpisodeMappingEntity)

    @Query("DELETE FROM episode_mappings WHERE infoHash = :infoHash AND fileIndex = :fileIndex")
    suspend fun delete(infoHash: String, fileIndex: Int)

    @Query("DELETE FROM episode_mappings WHERE infoHash = :infoHash")
    suspend fun deleteAllForHash(infoHash: String)
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY name COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY name COLLATE NOCASE ASC")
    suspend fun getAll(): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE name = :name LIMIT 1")
    suspend fun getByName(name: String): CategoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: CategoryEntity)

    @Query("DELETE FROM categories WHERE name = :name")
    suspend fun delete(name: String)
}

@Dao
interface RssDao {
    @Query("SELECT * FROM rss_feeds ORDER BY title COLLATE NOCASE ASC")
    fun observeFeeds(): Flow<List<RssFeedEntity>>

    @Query("SELECT * FROM rss_feeds ORDER BY title COLLATE NOCASE ASC")
    suspend fun getFeeds(): List<RssFeedEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFeed(feed: RssFeedEntity): Long

    @Query("DELETE FROM rss_feeds WHERE id = :id")
    suspend fun deleteFeed(id: Long)

    @Query("DELETE FROM rss_articles WHERE feedId = :feedId")
    suspend fun deleteArticlesForFeed(feedId: Long)

    @Query("SELECT * FROM rss_articles ORDER BY publishedAtMillis DESC")
    fun observeAllArticles(): Flow<List<RssArticleEntity>>

    @Query("SELECT * FROM rss_articles WHERE feedId = :feedId ORDER BY publishedAtMillis DESC")
    fun observeArticlesForFeed(feedId: Long): Flow<List<RssArticleEntity>>

    @Query("SELECT * FROM rss_articles WHERE articleId = :articleId LIMIT 1")
    suspend fun getArticle(articleId: String): RssArticleEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertArticlesIgnore(articles: List<RssArticleEntity>)

    @Query("UPDATE rss_articles SET isRead = :isRead WHERE articleId = :articleId")
    suspend fun setArticleRead(articleId: String, isRead: Boolean)

    @Query("UPDATE rss_articles SET isRead = 1 WHERE feedId = :feedId")
    suspend fun markFeedArticlesRead(feedId: Long)

    @Query("UPDATE rss_articles SET autoQueued = 1, isRead = 1 WHERE articleId = :articleId")
    suspend fun markArticleQueued(articleId: String)
}

@Dao
interface WatchImportedDao {
    @Query("SELECT EXISTS(SELECT 1 FROM watch_imported WHERE documentUriOrName = :key)")
    suspend fun exists(key: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: WatchImportedEntity)
}

@Dao
interface BannedPeerDao {
    @Query("SELECT * FROM banned_peers ORDER BY bannedAtMillis DESC")
    fun observeAll(): Flow<List<BannedPeerEntity>>

    @Query("SELECT * FROM banned_peers ORDER BY bannedAtMillis DESC")
    suspend fun getAll(): List<BannedPeerEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: BannedPeerEntity)

    @Query("DELETE FROM banned_peers WHERE ip = :ip")
    suspend fun delete(ip: String)

    @Query("DELETE FROM banned_peers")
    suspend fun clearAll()
}

@Database(
    entities = [
        TorrentMetaEntity::class,
        TmdbCacheEntity::class,
        TmdbDetailsCacheEntity::class,
        EpisodeMappingEntity::class,
        CategoryEntity::class,
        RssFeedEntity::class,
        RssArticleEntity::class,
        WatchImportedEntity::class,
        BannedPeerEntity::class
    ],
    version = 7,
    exportSchema = false
)
abstract class DropletDatabase : RoomDatabase() {
    abstract fun torrentDao(): TorrentDao
    abstract fun tmdbCacheDao(): TmdbCacheDao
    abstract fun episodeMappingDao(): EpisodeMappingDao
    abstract fun categoryDao(): CategoryDao
    abstract fun rssDao(): RssDao
    abstract fun watchImportedDao(): WatchImportedDao
    abstract fun bannedPeerDao(): BannedPeerDao

    companion object {
        @Volatile
        private var instance: DropletDatabase? = null

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `episode_mappings` (
                        `infoHash` TEXT NOT NULL,
                        `fileIndex` INTEGER NOT NULL,
                        `seasonNumber` INTEGER NOT NULL,
                        `episodeNumber` INTEGER NOT NULL,
                        PRIMARY KEY(`infoHash`, `fileIndex`)
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE torrents ADD COLUMN `category` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE torrents ADD COLUMN `forceStart` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE torrents ADD COLUMN `superSeeding` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE torrents ADD COLUMN `targetSavePath` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE torrents ADD COLUMN `safExportTreeUri` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE torrents ADD COLUMN `safExported` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE torrents ADD COLUMN `seedRatioLimitOverride` REAL NOT NULL DEFAULT -1.0")
                db.execSQL("ALTER TABLE torrents ADD COLUMN `seedTimeLimitOverrideMinutes` INTEGER NOT NULL DEFAULT -1")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `categories` (
                        `name` TEXT NOT NULL,
                        `colorHex` TEXT NOT NULL,
                        `savePath` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`name`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `rss_feeds` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `url` TEXT NOT NULL,
                        `autoDownload` INTEGER NOT NULL,
                        `includeRegex` TEXT NOT NULL,
                        `excludeRegex` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `savePath` TEXT NOT NULL,
                        `lastRefreshedMillis` INTEGER NOT NULL,
                        `lastError` TEXT
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `rss_articles` (
                        `articleId` TEXT NOT NULL,
                        `feedId` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `link` TEXT NOT NULL,
                        `torrentOrMagnetUrl` TEXT NOT NULL,
                        `publishedAtMillis` INTEGER NOT NULL,
                        `isRead` INTEGER NOT NULL,
                        `autoQueued` INTEGER NOT NULL,
                        PRIMARY KEY(`articleId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `watch_imported` (
                        `documentUriOrName` TEXT NOT NULL,
                        `importedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`documentUriOrName`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `banned_peers` (
                        `ip` TEXT NOT NULL,
                        `reason` TEXT NOT NULL,
                        `bannedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`ip`)
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE torrents ADD COLUMN queuePosition INTEGER NOT NULL DEFAULT -1")
            }
        }

        internal val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE torrents ADD COLUMN completionHandled INTEGER NOT NULL DEFAULT 0")
                db.execSQL("""
                    UPDATE torrents SET completionHandled = 1
                    WHERE stateName IN ('FINISHED', 'SEEDING')
                       OR (totalSizeBytes > 0 AND downloadedBytes >= totalSizeBytes)
                """.trimIndent())
            }
        }

        internal val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tmdb_cache ADD COLUMN snapshotJson TEXT")
                db.execSQL("""
                    CREATE TABLE tmdb_details_cache (
                        cacheKey TEXT NOT NULL PRIMARY KEY,
                        snapshotJson TEXT NOT NULL
                    )
                """.trimIndent())
            }
        }

        fun getInstance(context: Context): DropletDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    DropletDatabase::class.java,
                    "droplet.db"
                )
                    .addMigrations(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
