package com.eclipsevault.droplet.data.repository

import com.eclipsevault.droplet.core.tmdb.TmdbMediaUi
import com.eclipsevault.droplet.core.tmdb.TmdbEpisodeUi
import com.eclipsevault.droplet.core.tmdb.TmdbMediaFullDetails
import com.eclipsevault.droplet.core.torrent.TorrentItemUi
import com.eclipsevault.droplet.core.torrent.TorrentState
import com.eclipsevault.droplet.data.db.BannedPeerEntity
import com.eclipsevault.droplet.data.db.CategoryEntity
import com.eclipsevault.droplet.data.db.DropletDatabase
import com.eclipsevault.droplet.data.db.EpisodeMappingEntity
import com.eclipsevault.droplet.data.db.RssArticleEntity
import com.eclipsevault.droplet.data.db.RssFeedEntity
import com.eclipsevault.droplet.data.db.TmdbCacheEntity
import com.eclipsevault.droplet.data.db.TmdbDetailsCacheEntity
import com.eclipsevault.droplet.data.db.TorrentMetaEntity
import com.eclipsevault.droplet.data.db.WatchImportedEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json

data class CachedTorrentTmdb(val media: TmdbMediaUi, val needsSeriesDetails: Boolean)

class TorrentRepository(database: DropletDatabase) {
    private val torrentDao = database.torrentDao()
    private val tmdbDao = database.tmdbCacheDao()
    private val episodeMappingDao = database.episodeMappingDao()
    private val categoryDao = database.categoryDao()
    private val rssDao = database.rssDao()
    private val watchImportedDao = database.watchImportedDao()
    private val bannedPeerDao = database.bannedPeerDao()
    private val tmdbJson = Json { ignoreUnknownKeys = true }

    fun observeTorrents(): Flow<List<TorrentMetaEntity>> = torrentDao.observeAll()

    fun observeTorrent(infoHash: String): Flow<TorrentMetaEntity?> = torrentDao.observeByHash(infoHash)

    fun observeEpisodeMappings(infoHash: String): Flow<List<EpisodeMappingEntity>> =
        episodeMappingDao.observeByHash(infoHash)

    suspend fun getAllEpisodeMappings(): List<EpisodeMappingEntity> = episodeMappingDao.getAll()

    suspend fun saveEpisodeMapping(infoHash: String, fileIndex: Int, seasonNumber: Int, episodeNumber: Int) {
        episodeMappingDao.upsert(
            EpisodeMappingEntity(
                infoHash = infoHash,
                fileIndex = fileIndex,
                seasonNumber = seasonNumber,
                episodeNumber = episodeNumber
            )
        )
    }

    suspend fun clearEpisodeMapping(infoHash: String, fileIndex: Int) {
        episodeMappingDao.delete(infoHash, fileIndex)
    }

    suspend fun getAllTorrents(): List<TorrentMetaEntity> = torrentDao.getAll()

    suspend fun getTorrent(infoHash: String): TorrentMetaEntity? = torrentDao.getByHash(infoHash)

    suspend fun claimCompletion(infoHash: String, addedAtMillis: Long): Boolean =
        torrentDao.claimCompletion(infoHash, addedAtMillis) == 1

    suspend fun saveTorrent(entity: TorrentMetaEntity) {
        torrentDao.upsert(entity)
    }

    suspend fun updatePaused(infoHash: String, paused: Boolean) {
        torrentDao.setPaused(infoHash, paused)
    }

    suspend fun updateSequential(infoHash: String, sequential: Boolean) {
        torrentDao.setSequential(infoHash, sequential)
    }

    suspend fun updateFirstLastPiece(infoHash: String, enabled: Boolean) {
        torrentDao.setFirstLastPiece(infoHash, enabled)
    }

    suspend fun updateLimits(infoHash: String, downKiB: Int, upKiB: Int) {
        torrentDao.setLimits(infoHash, downKiB, upKiB)
    }

    suspend fun updateName(infoHash: String, name: String) {
        torrentDao.updateName(infoHash, name)
    }

    suspend fun updateCategory(infoHash: String, category: String) {
        torrentDao.updateCategory(infoHash, category)
    }

    suspend fun updateForceStart(infoHash: String, forceStart: Boolean) {
        torrentDao.updateForceStart(infoHash, forceStart)
    }

    suspend fun updateSuperSeeding(infoHash: String, superSeeding: Boolean) {
        torrentDao.updateSuperSeeding(infoHash, superSeeding)
    }

    suspend fun updateSavePath(infoHash: String, savePath: String) {
        torrentDao.updateSavePath(infoHash, savePath)
    }

    suspend fun completeStorageMove(infoHash: String, path: String) {
        torrentDao.completeStorageMove(infoHash, path)
    }

    suspend fun updateTargetSavePath(infoHash: String, targetPath: String) {
        torrentDao.updateTargetSavePath(infoHash, targetPath)
    }

    suspend fun updateSafExported(infoHash: String, exported: Boolean) {
        torrentDao.updateSafExported(infoHash, exported)
    }

    suspend fun updateSeedLimits(infoHash: String, ratio: Float, timeMinutes: Int) {
        torrentDao.updateSeedLimits(infoHash, ratio, timeMinutes)
    }

    suspend fun syncLiveSnapshots(items: List<TorrentItemUi>) {
        for (item in items) {
            torrentDao.updateRuntimeState(
                infoHash = item.infoHash,
                name = item.name,
                totalSizeBytes = item.totalSizeBytes,
                downloadedBytes = item.downloadedBytes,
                uploadedBytes = item.uploadedBytes,
                progress = item.progress,
                stateName = item.state.name,
                lastError = item.errorMessage,
                queuePosition = item.queuePosition
            )
        }
    }

    suspend fun deleteTorrent(infoHash: String) {
        torrentDao.deleteByHash(infoHash)
        tmdbDao.deleteByHash(infoHash)
        episodeMappingDao.deleteAllForHash(infoHash)
    }

    // Categories
    fun observeCategories(): Flow<List<CategoryEntity>> = categoryDao.observeAll()
    suspend fun getAllCategories(): List<CategoryEntity> = categoryDao.getAll()
    suspend fun getCategoryByName(name: String): CategoryEntity? = categoryDao.getByName(name)
    suspend fun saveCategory(entity: CategoryEntity) = categoryDao.upsert(entity)
    suspend fun deleteCategory(name: String) {
        torrentDao.clearCategoryAssignments(name)
        categoryDao.delete(name)
    }

    // RSS Feeds & Articles
    fun observeRssFeeds(): Flow<List<RssFeedEntity>> = rssDao.observeFeeds()
    suspend fun getAllRssFeeds(): List<RssFeedEntity> = rssDao.getFeeds()
    suspend fun saveRssFeed(feed: RssFeedEntity): Long = rssDao.upsertFeed(feed)
    suspend fun deleteRssFeed(id: Long) {
        rssDao.deleteArticlesForFeed(id)
        rssDao.deleteFeed(id)
    }

    fun observeAllRssArticles(): Flow<List<RssArticleEntity>> = rssDao.observeAllArticles()
    fun observeRssArticlesForFeed(feedId: Long): Flow<List<RssArticleEntity>> = rssDao.observeArticlesForFeed(feedId)
    suspend fun getRssArticle(articleId: String): RssArticleEntity? = rssDao.getArticle(articleId)
    suspend fun insertRssArticles(articles: List<RssArticleEntity>) = rssDao.insertArticlesIgnore(articles)
    suspend fun setRssArticleRead(articleId: String, isRead: Boolean) = rssDao.setArticleRead(articleId, isRead)
    suspend fun markFeedArticlesRead(feedId: Long) = rssDao.markFeedArticlesRead(feedId)
    suspend fun markRssArticleQueued(articleId: String) = rssDao.markArticleQueued(articleId)

    // Watch Folder History
    suspend fun hasWatchImported(key: String): Boolean = watchImportedDao.exists(key)
    suspend fun markWatchImported(key: String) = watchImportedDao.upsert(WatchImportedEntity(key))

    // Banned Peers
    fun observeBannedPeers(): Flow<List<BannedPeerEntity>> = bannedPeerDao.observeAll()
    suspend fun getBannedPeers(): List<BannedPeerEntity> = bannedPeerDao.getAll()
    suspend fun banPeerIp(ip: String, reason: String = "Manually banned") =
        bannedPeerDao.upsert(BannedPeerEntity(ip = ip.trim(), reason = reason))
    suspend fun unbanPeerIp(ip: String) = bannedPeerDao.delete(ip.trim())
    suspend fun clearBannedPeers() = bannedPeerDao.clearAll()

    suspend fun getCachedTmdb(infoHash: String): CachedTorrentTmdb? {
        val row = tmdbDao.getByHash(infoHash) ?: return null
        decodeTmdb<TmdbMediaUi>(row.snapshotJson)?.let { return CachedTorrentTmdb(it, false) }
        val summary = TmdbMediaUi(
            id = row.tmdbId,
            mediaType = row.mediaType,
            title = row.title,
            tagline = row.tagline,
            overview = row.overview,
            posterUrl = row.posterUrl,
            backdropUrl = row.backdropUrl,
            releaseDate = row.releaseDate,
            runtimeMinutes = row.runtimeMinutes,
            voteAverage = row.voteAverage,
            voteCount = row.voteCount,
            genres = row.genresCsv.split("|").filter { it.isNotBlank() },
            cast = row.castCsv.split("|").filter { it.isNotBlank() },
            directorOrCreator = row.director,
            queryUsed = row.queryUsed
        )
        return CachedTorrentTmdb(summary, row.mediaType == "TV Series")
    }

    suspend fun cacheTmdb(infoHash: String, media: TmdbMediaUi) {
        tmdbDao.upsert(
            TmdbCacheEntity(
                infoHash = infoHash,
                tmdbId = media.id,
                mediaType = media.mediaType,
                title = media.title,
                tagline = media.tagline,
                overview = media.overview,
                posterUrl = media.posterUrl,
                backdropUrl = media.backdropUrl,
                releaseDate = media.releaseDate,
                runtimeMinutes = media.runtimeMinutes,
                voteAverage = media.voteAverage,
                voteCount = media.voteCount,
                genresCsv = media.genres.joinToString("|"),
                castCsv = media.cast.joinToString("|"),
                director = media.directorOrCreator,
                queryUsed = media.queryUsed,
                fetchedAtMillis = System.currentTimeMillis(),
                snapshotJson = tmdbJson.encodeToString(media)
            )
        )
    }

    suspend fun getCachedTmdbSeason(tvId: Int, season: Int): List<TmdbEpisodeUi>? =
        decodeTmdb(tmdbDao.getDetails("season:$tvId:$season"))

    suspend fun cacheTmdbSeason(tvId: Int, season: Int, episodes: List<TmdbEpisodeUi>) {
        tmdbDao.upsertDetails(TmdbDetailsCacheEntity("season:$tvId:$season", tmdbJson.encodeToString(episodes)))
    }

    suspend fun getCachedFullTmdb(id: Int, type: String): TmdbMediaFullDetails? =
        decodeTmdb(tmdbDao.getDetails(fullTmdbKey(id, type)))

    suspend fun cacheFullTmdb(id: Int, type: String, details: TmdbMediaFullDetails) {
        tmdbDao.upsertDetails(TmdbDetailsCacheEntity(fullTmdbKey(id, type), tmdbJson.encodeToString(details)))
    }

    private fun fullTmdbKey(id: Int, type: String): String {
        val kind = if (type.equals("TV Series", true) || type.equals("tv", true)) "tv" else "movie"
        return "full:$kind:$id"
    }

    private inline fun <reified T> decodeTmdb(snapshot: String?): T? =
        snapshot?.let { runCatching { tmdbJson.decodeFromString<T>(it) }.getOrNull() }

    fun toFallbackUiItem(entity: TorrentMetaEntity): TorrentItemUi {
        val state = runCatching { TorrentState.valueOf(entity.stateName) }
            .getOrDefault(if (entity.isPaused) TorrentState.PAUSED else TorrentState.QUEUED)
        val effectiveState = if (entity.isPaused) TorrentState.PAUSED else state
        val safeProgress = if (entity.progress.isFinite()) entity.progress.coerceIn(0f, 1f) else 0f
        val rawRatio = if (entity.downloadedBytes > 0L) {
            entity.uploadedBytes.toFloat() / entity.downloadedBytes.toFloat()
        } else 0f
        val safeRatio = if (rawRatio.isFinite() && rawRatio >= 0f) rawRatio else 0f
        return TorrentItemUi(
            infoHash = entity.infoHash,
            name = entity.name,
            state = effectiveState,
            progress = safeProgress,
            totalSizeBytes = entity.totalSizeBytes,
            downloadedBytes = entity.downloadedBytes,
            uploadedBytes = entity.uploadedBytes,
            downloadSpeedBytes = 0L,
            uploadSpeedBytes = 0L,
            etaSeconds = if (safeProgress >= 0.999f) 0L else -1L,
            connectedSeeds = 0,
            totalSeeds = 0,
            connectedPeers = 0,
            totalPeers = 0,
            ratio = safeRatio,
            addedAtMillis = entity.addedAtMillis,
            savePath = entity.savePath,
            sequential = entity.sequentialDownload,
            firstLastPiecePriority = entity.firstLastPiecePriority,
            errorMessage = entity.lastError,
            queuePosition = -1,
            category = entity.category,
            forceStart = entity.forceStart,
            superSeeding = entity.superSeeding,
            seedingTimeSeconds = 0L
        )
    }
}
