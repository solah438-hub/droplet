package com.eclipsevault.droplet.core.tmdb

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

@Serializable
data class DiscoverTitle(
    val id: Int,
    val kind: String,
    val title: String,
    val originalTitle: String = "",
    val year: String = "",
    val poster: String = "",
    val backdrop: String = "",
    val synopsis: String = "",
    val rating: Double = 0.0,
    val language: String = ""
) {
    val key get() = "$kind:$id"
    val isSeries get() = kind == "tv"
}

data class DiscoverPage(val titles: List<DiscoverTitle>, val hasMore: Boolean = false)

data class DiscoverShelf(val id: String, val title: String)

class DiscoverCatalog(private val tmdb: TmdbClient) {
    val shelves = listOf(
        DiscoverShelf("today", "Today’s top picks"),
        DiscoverShelf("watchlist", "My watchlist"),
        DiscoverShelf("for-you", "Inspired by your watchlist & downloads"),
        DiscoverShelf("popular", "Popular movies & series"),
        DiscoverShelf("new", "New movies & series"),
        DiscoverShelf("kr", "Korean dramas"),
        DiscoverShelf("jp", "Japanese dramas"),
        DiscoverShelf("tr", "Turkish dramas"),
        DiscoverShelf("pk", "Pakistani dramas"),
        DiscoverShelf("gb", "British dramas"),
        DiscoverShelf("period", "Period dramas & films"),
        DiscoverShelf("action", "Action & adventure"),
        DiscoverShelf("crime", "Crime movies & series"),
        DiscoverShelf("procedural", "Procedural dramas & films"),
        DiscoverShelf("science", "Science fiction"),
        DiscoverShelf("fantasy", "Fantasy"),
        DiscoverShelf("mystery", "Mystery movies & series"),
        DiscoverShelf("documentary", "Documentaries")
    )

    fun shelf(id: String): DiscoverShelf? = shelves.firstOrNull { it.id == id }

    suspend fun page(
        id: String,
        page: Int,
        watchlist: List<DiscoverTitle>,
        seeds: List<DiscoverTitle>,
        refresh: Boolean = false
    ): DiscoverPage {
        if (id == "watchlist") return DiscoverPage(watchlist)
        if (id == "for-you") {
            val refs = (watchlist.take(3) + seeds.take(4)).distinctBy { it.key }
            if (refs.isEmpty()) return DiscoverPage(emptyList())
            val excluded = (watchlist + seeds).mapTo(mutableSetOf()) { it.key }
            return merge(refs.map { ref -> { recommendations(ref.kind, ref.id, page, refresh) } })
                .let { it.copy(titles = it.titles.filterNot { title -> title.key in excluded }) }
        }
        if (id == "today") return fetch("trending/all/day", null, page, refresh = refresh)
        val country = when (id) {
            "kr" -> "KR"
            "jp" -> "JP"
            "tr" -> "TR"
            "pk" -> "PK"
            "gb" -> "GB"
            else -> null
        }
        if (country != null) {
            return fetch("discover/tv", "tv", page, mapOf("with_origin_country" to country, "with_genres" to "18"), refresh)
        }
        val filters = when (id) {
            "period" -> keyword("period drama", refresh)
            "procedural" -> keyword("police procedural", refresh) ?: keyword("procedural", refresh)
            "science" -> keyword("science fiction", refresh)
            "fantasy" -> keyword("fantasy", refresh)
            else -> null
        }
        return when (id) {
            "popular" -> pair(page, refresh = refresh)
            "new" -> {
                val now = Calendar.getInstance()
                val format = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                val today = format.format(now.time)
                now.add(Calendar.DAY_OF_YEAR, -120)
                val since = format.format(now.time)
                pair(page, mapOf("primary_release_date.gte" to since, "primary_release_date.lte" to today),
                    mapOf("first_air_date.gte" to since, "first_air_date.lte" to today), refresh)
            }
            "period" -> {
                if (filters == null) genres(page, "36", "10768", refresh)
                else pair(page, mapOf("with_keywords" to filters), mapOf("with_keywords" to filters), refresh)
            }
            "action" -> genres(page, "28|12", "10759", refresh)
            "crime" -> genres(page, "80", "80", refresh)
            "procedural" -> {
                if (filters == null) DiscoverPage(emptyList())
                else pair(page, mapOf("with_keywords" to filters), mapOf("with_keywords" to filters), refresh)
            }
            "science" -> {
                if (filters == null) genres(page, "878", "10765", refresh)
                else pair(page, mapOf("with_genres" to "878"), mapOf("with_genres" to "10765", "with_keywords" to filters), refresh)
            }
            "fantasy" -> {
                if (filters == null) genres(page, "14", "10765", refresh)
                else pair(page, mapOf("with_genres" to "14"), mapOf("with_genres" to "10765", "with_keywords" to filters), refresh)
            }
            "mystery" -> genres(page, "9648", "9648", refresh)
            "documentary" -> genres(page, "99", "99", refresh)
            else -> DiscoverPage(emptyList())
        }
    }

    suspend fun findDownloadedTitle(rawName: String): DiscoverTitle? {
        val parsed = TorrentMediaParser.parse(rawName)
        if (parsed.cleanTitle.length < 3) return null
        val matches = fetch("search/multi", null, 1, mapOf("query" to parsed.cleanTitle)).titles
        val exact = matches.filter { it.title.equals(parsed.cleanTitle, true) || it.originalTitle.equals(parsed.cleanTitle, true) }
        return exact.firstOrNull {
            (parsed.year == null || it.isSeries || it.year == parsed.year.toString()) &&
                (parsed.mediaHint != ParsedMediaKind.SERIES || it.isSeries)
        }
    }

    suspend fun recommendations(kind: String, id: Int, page: Int, refresh: Boolean = false): DiscoverPage =
        fetch("$kind/$id/recommendations", kind, page, refresh = refresh).let {
            if (it.titles.isEmpty() && page == 1) fetch("$kind/$id/similar", kind, page, refresh = refresh) else it
        }

    suspend fun details(kind: String, id: Int): TmdbMediaFullDetails =
        tmdb.fetchFullMediaDetails(id, kind, cacheDiscover = true).getOrThrow()

    private suspend fun genres(page: Int, movies: String, tv: String, refresh: Boolean) =
        pair(page, mapOf("with_genres" to movies), mapOf("with_genres" to tv), refresh)

    private suspend fun pair(
        page: Int,
        movies: Map<String, String> = emptyMap(),
        tv: Map<String, String> = emptyMap(),
        refresh: Boolean
    ): DiscoverPage =
        merge(listOf(
            { fetch("discover/movie", "movie", page, movies, refresh) },
            { fetch("discover/tv", "tv", page, tv, refresh) }
        ))

    private suspend fun keyword(name: String, refresh: Boolean): String? {
        val response = JSONObject(tmdb.fetchCatalog("search/keyword", mapOf("query" to name), refresh))
        val rows = response.optJSONArray("results") ?: return null
        val exact = (0 until rows.length()).mapNotNull(rows::optJSONObject).firstOrNull { it.optString("name").equals(name, true) }
        return exact?.optInt("id")?.takeIf { it > 0 }?.toString()
    }

    private suspend fun fetch(
        path: String,
        kind: String?,
        page: Int,
        filters: Map<String, String> = emptyMap(),
        refresh: Boolean = false
    ): DiscoverPage {
        val response = JSONObject(tmdb.fetchCatalog(path, filters + mapOf("page" to page.toString()), refresh))
        val rows = response.optJSONArray("results") ?: error("TMDB returned an unexpected catalog.")
        val titles = (0 until rows.length()).mapNotNull { index -> rows.optJSONObject(index)?.toDiscoverTitle(kind) }
        return DiscoverPage(titles.distinctBy { it.key }, page < response.optInt("total_pages").coerceAtMost(500))
    }

    private suspend fun merge(loaders: List<suspend () -> DiscoverPage>): DiscoverPage = supervisorScope {
        val attempted = loaders.map { load ->
            async {
                try { Result.success(load()) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (error: Exception) { Result.failure(error) }
            }
        }.awaitAll()
        val loaded = attempted.mapNotNull { it.getOrNull() }
        if (loaded.isEmpty()) throw attempted.firstNotNullOf { it.exceptionOrNull() }
        val longest = loaded.maxOf { it.titles.size }
        val titles = (0 until longest).flatMap { index -> loaded.mapNotNull { it.titles.getOrNull(index) } }
        DiscoverPage(titles.distinctBy { it.key }, loaded.any { it.hasMore })
    }
}

internal fun JSONObject.toDiscoverTitle(kind: String? = null): DiscoverTitle? {
    val type = kind ?: optString("media_type")
    if (type !in setOf("movie", "tv") || optBoolean("adult")) return null
    val id = optInt("id").takeIf { it > 0 } ?: return null
    val isTv = type == "tv"
    val title = optString(if (isTv) "name" else "title").trim().takeIf { it.isNotBlank() } ?: return null
    fun image(key: String, size: String): String {
        val path = optString(key)
        return if (path.startsWith('/')) "https://image.tmdb.org/t/p/" + size + path else ""
    }
    return DiscoverTitle(id, type, title, optString(if (isTv) "original_name" else "original_title"),
        optString(if (isTv) "first_air_date" else "release_date").take(4),
        image("poster_path", "w342"), image("backdrop_path", "w780"),
        optString("overview"), optDouble("vote_average", 0.0), optString("original_language"))
}

internal val discoverWatchlistJson = Json { ignoreUnknownKeys = true }
