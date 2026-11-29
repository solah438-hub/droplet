package com.eclipsevault.droplet.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "torrents")
data class TorrentMetaEntity(
    @PrimaryKey val infoHash: String,
    val name: String,
    val savePath: String,
    val magnetOrSourceUri: String,
    val addedAtMillis: Long,
    val isPaused: Boolean,
    val sequentialDownload: Boolean,
    val firstLastPiecePriority: Boolean,
    val downloadLimitKiB: Int = 0,
    val uploadLimitKiB: Int = 0,
    val totalSizeBytes: Long = 0L,
    val downloadedBytes: Long = 0L,
    val uploadedBytes: Long = 0L,
    val progress: Float = 0f,
    val stateName: String = "QUEUED",
    val lastError: String? = null,
    val updatedAtMillis: Long = addedAtMillis,
    val category: String = "",
    val forceStart: Boolean = false,
    val superSeeding: Boolean = false,
    val targetSavePath: String = "",
    val safExportTreeUri: String = "",
    val safExported: Boolean = false,
    val seedRatioLimitOverride: Float = -1f,
    val seedTimeLimitOverrideMinutes: Int = -1,
    @ColumnInfo(defaultValue = "-1") val queuePosition: Int = -1,
    @ColumnInfo(defaultValue = "0") val completionHandled: Boolean = false
)

@Entity(tableName = "tmdb_cache")
data class TmdbCacheEntity(
    @PrimaryKey val infoHash: String,
    val tmdbId: Int,
    val mediaType: String,
    val title: String,
    val tagline: String,
    val overview: String,
    val posterUrl: String,
    val backdropUrl: String,
    val releaseDate: String,
    val runtimeMinutes: Int,
    val voteAverage: Double,
    val voteCount: Int,
    val genresCsv: String,
    val castCsv: String,
    val director: String,
    val queryUsed: String,
    val fetchedAtMillis: Long,
    val snapshotJson: String? = null
)

@Entity(tableName = "tmdb_details_cache")
data class TmdbDetailsCacheEntity(
    @PrimaryKey val cacheKey: String,
    val snapshotJson: String
)

@Entity(
    tableName = "episode_mappings",
    primaryKeys = ["infoHash", "fileIndex"]
)
data class EpisodeMappingEntity(
    val infoHash: String,
    val fileIndex: Int,
    val seasonNumber: Int,
    val episodeNumber: Int
)

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val name: String,
    val colorHex: String,
    val savePath: String = "",
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "rss_feeds")
data class RssFeedEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val url: String,
    val autoDownload: Boolean = false,
    val includeRegex: String = "",
    val excludeRegex: String = "",
    val category: String = "",
    val savePath: String = "",
    val lastRefreshedMillis: Long = 0L,
    val lastError: String? = null
)

@Entity(tableName = "rss_articles")
data class RssArticleEntity(
    @PrimaryKey val articleId: String,
    val feedId: Long,
    val title: String,
    val link: String,
    val torrentOrMagnetUrl: String,
    val publishedAtMillis: Long,
    val isRead: Boolean = false,
    val autoQueued: Boolean = false
)

@Entity(tableName = "watch_imported")
data class WatchImportedEntity(
    @PrimaryKey val documentUriOrName: String,
    val importedAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "banned_peers")
data class BannedPeerEntity(
    @PrimaryKey val ip: String,
    val reason: String = "Manually banned",
    val bannedAtMillis: Long = System.currentTimeMillis()
)
