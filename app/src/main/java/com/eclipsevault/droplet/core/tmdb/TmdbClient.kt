package com.eclipsevault.droplet.core.tmdb

import com.eclipsevault.droplet.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

@Serializable
data class TmdbSeasonSummary(
    val seasonNumber: Int,
    val name: String,
    val episodeCount: Int
)

@Serializable
data class TmdbEpisodeUi(
    val id: Int,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val name: String,
    val overview: String,
    val stillUrl: String,
    val airDate: String,
    val runtimeMinutes: Int,
    val voteAverage: Double
)

@Serializable
data class TmdbMediaUi(
    val id: Int,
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
    val genres: List<String>,
    val cast: List<String>,
    val directorOrCreator: String,
    val queryUsed: String,
    val detectedSeason: Int? = null,
    val detectedEpisode: Int? = null,
    val seasons: List<TmdbSeasonSummary> = emptyList(),
    val initialEpisodes: List<TmdbEpisodeUi> = emptyList()
)

sealed interface TmdbLookupState {
    data object Idle : TmdbLookupState
    data object NotConfigured : TmdbLookupState
    data class Loading(val query: String) : TmdbLookupState
    data class Found(val media: TmdbMediaUi) : TmdbLookupState
    data class NotFound(val queryUsed: String) : TmdbLookupState
    data class Error(val message: String, val queryUsed: String) : TmdbLookupState
}

@Serializable
data class TmdbCastUi(
    val name: String,
    val character: String,
    val profileUrl: String
)

@Serializable
data class TmdbCompanyUi(
    val name: String,
    val originCountry: String,
    val logoUrl: String
)

@Serializable
data class TmdbSeasonFullUi(
    val seasonNumber: Int,
    val name: String,
    val airDate: String,
    val episodeCount: Int,
    val overview: String,
    val posterUrl: String,
    val voteAverage: Double
)

@Serializable
data class TmdbVideoUi(
    val name: String,
    val site: String,
    val type: String,
    val key: String,
    val official: Boolean
)

@Serializable
data class TmdbMediaFullDetails(
    val id: Int,
    val mediaType: String,
    val title: String,
    val originalTitle: String,
    val originalLanguage: String,
    val tagline: String,
    val overview: String,
    val status: String,
    val certification: String,
    val posterUrl: String,
    val backdropUrl: String,
    val releaseDate: String,
    val lastAirDate: String,
    val runtimeMinutes: Int,
    val episodeRunTimes: List<Int>,
    val voteAverage: Double,
    val voteCount: Int,
    val popularity: Double,
    val budget: Long,
    val revenue: Long,
    val numberOfSeasons: Int,
    val numberOfEpisodes: Int,
    val inProduction: Boolean,
    val collectionName: String,
    val homepage: String,
    val imdbId: String,
    val genres: List<String>,
    val keywords: List<String>,
    val spokenLanguages: List<String>,
    val originCountries: List<String>,
    val productionCountries: List<String>,
    val productionCompanies: List<TmdbCompanyUi>,
    val networks: List<TmdbCompanyUi>,
    val directorsOrCreators: List<String>,
    val writers: List<String>,
    val producers: List<String>,
    val cast: List<TmdbCastUi>,
    val seasons: List<TmdbSeasonFullUi>,
    val videos: List<TmdbVideoUi>
)

sealed interface TmdbFullLookupState {
    data object Idle : TmdbFullLookupState
    data object Loading : TmdbFullLookupState
    data class Loaded(val details: TmdbMediaFullDetails) : TmdbFullLookupState
    data class Error(val message: String) : TmdbFullLookupState
}

data class ParsedMediaQuery(
    val title: String,
    val year: Int?
)

@Serializable
private data class TmdbMultiSearchResponse(
    val results: List<TmdbMultiItem> = emptyList()
)

@Serializable
private data class TmdbMultiItem(
    val id: Int = 0,
    @SerialName("media_type") val mediaType: String = "",
    val title: String? = null,
    val name: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    val popularity: Double = 0.0
)

@Serializable
private data class TmdbTvSearchResponse(
    val results: List<TmdbTvSearchItem> = emptyList()
)

@Serializable
private data class TmdbTvSearchItem(
    val id: Int = 0,
    val name: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    val popularity: Double = 0.0
)

@Serializable
private data class TmdbGenre(val name: String = "")

@Serializable
private data class TmdbCastMember(
    val name: String = "",
    val character: String? = null,
    @SerialName("profile_path") val profilePath: String? = null,
    val order: Int = 0
)

@Serializable
private data class TmdbCrewMember(
    val name: String = "",
    val job: String = "",
    val department: String? = null
)

@Serializable
private data class TmdbCredits(
    val cast: List<TmdbCastMember> = emptyList(),
    val crew: List<TmdbCrewMember> = emptyList()
)

@Serializable
private data class TmdbCreator(val name: String = "")

@Serializable
private data class TmdbCompanyJson(
    val name: String = "",
    @SerialName("origin_country") val originCountry: String? = null,
    @SerialName("logo_path") val logoPath: String? = null
)

@Serializable
private data class TmdbCountryJson(
    @SerialName("iso_3166_1") val iso: String = "",
    val name: String = ""
)

@Serializable
private data class TmdbLanguageJson(
    @SerialName("english_name") val englishName: String? = null,
    val name: String = ""
)

@Serializable
private data class TmdbCollectionJson(
    val id: Int = 0,
    val name: String = ""
)

@Serializable
private data class TmdbKeywordJson(val name: String = "")

@Serializable
private data class TmdbKeywordsWrapper(
    val keywords: List<TmdbKeywordJson> = emptyList(),
    val results: List<TmdbKeywordJson> = emptyList()
)

@Serializable
private data class TmdbVideoJson(
    val name: String = "",
    val site: String = "",
    val type: String = "",
    val key: String = "",
    val official: Boolean = false
)

@Serializable
private data class TmdbVideosWrapper(
    val results: List<TmdbVideoJson> = emptyList()
)

@Serializable
private data class TmdbReleaseDateEntry(
    val certification: String = ""
)

@Serializable
private data class TmdbReleaseDateCountry(
    @SerialName("iso_3166_1") val iso: String = "",
    @SerialName("release_dates") val releaseDates: List<TmdbReleaseDateEntry> = emptyList()
)

@Serializable
private data class TmdbReleaseDatesWrapper(
    val results: List<TmdbReleaseDateCountry> = emptyList()
)

@Serializable
private data class TmdbContentRatingEntry(
    @SerialName("iso_3166_1") val iso: String = "",
    val rating: String = ""
)

@Serializable
private data class TmdbContentRatingsWrapper(
    val results: List<TmdbContentRatingEntry> = emptyList()
)

@Serializable
private data class TmdbExternalIdsJson(
    @SerialName("imdb_id") val imdbId: String? = null
)

@Serializable
private data class TmdbSeasonBrief(
    @SerialName("season_number") val seasonNumber: Int = 0,
    val name: String = "",
    @SerialName("episode_count") val episodeCount: Int = 0,
    @SerialName("air_date") val airDate: String? = null,
    val overview: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0
)

@Serializable
private data class TmdbMovieDetailsResponse(
    val id: Int = 0,
    val title: String = "",
    @SerialName("original_title") val originalTitle: String? = null,
    @SerialName("original_language") val originalLanguage: String? = null,
    val tagline: String? = null,
    val overview: String? = null,
    val status: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    val runtime: Int? = null,
    val budget: Long = 0L,
    val revenue: Long = 0L,
    val popularity: Double = 0.0,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    @SerialName("vote_count") val voteCount: Int = 0,
    val homepage: String? = null,
    @SerialName("imdb_id") val imdbId: String? = null,
    @SerialName("belongs_to_collection") val belongsToCollection: TmdbCollectionJson? = null,
    val genres: List<TmdbGenre> = emptyList(),
    @SerialName("spoken_languages") val spokenLanguages: List<TmdbLanguageJson> = emptyList(),
    @SerialName("origin_country") val originCountry: List<String> = emptyList(),
    @SerialName("production_countries") val productionCountries: List<TmdbCountryJson> = emptyList(),
    @SerialName("production_companies") val productionCompanies: List<TmdbCompanyJson> = emptyList(),
    val credits: TmdbCredits? = null,
    val keywords: TmdbKeywordsWrapper? = null,
    val videos: TmdbVideosWrapper? = null,
    @SerialName("release_dates") val releaseDates: TmdbReleaseDatesWrapper? = null
)

@Serializable
private data class TmdbTvDetailsResponse(
    val id: Int = 0,
    val name: String = "",
    @SerialName("original_name") val originalName: String? = null,
    @SerialName("original_language") val originalLanguage: String? = null,
    val tagline: String? = null,
    val overview: String? = null,
    val status: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("last_air_date") val lastAirDate: String? = null,
    @SerialName("episode_run_time") val episodeRunTime: List<Int> = emptyList(),
    val popularity: Double = 0.0,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    @SerialName("vote_count") val voteCount: Int = 0,
    @SerialName("number_of_seasons") val numberOfSeasons: Int = 0,
    @SerialName("number_of_episodes") val numberOfEpisodes: Int = 0,
    @SerialName("in_production") val inProduction: Boolean = false,
    val homepage: String? = null,
    val genres: List<TmdbGenre> = emptyList(),
    @SerialName("spoken_languages") val spokenLanguages: List<TmdbLanguageJson> = emptyList(),
    @SerialName("origin_country") val originCountry: List<String> = emptyList(),
    @SerialName("production_countries") val productionCountries: List<TmdbCountryJson> = emptyList(),
    @SerialName("production_companies") val productionCompanies: List<TmdbCompanyJson> = emptyList(),
    val networks: List<TmdbCompanyJson> = emptyList(),
    @SerialName("created_by") val createdBy: List<TmdbCreator> = emptyList(),
    val seasons: List<TmdbSeasonBrief> = emptyList(),
    val credits: TmdbCredits? = null,
    val keywords: TmdbKeywordsWrapper? = null,
    val videos: TmdbVideosWrapper? = null,
    @SerialName("content_ratings") val contentRatings: TmdbContentRatingsWrapper? = null,
    @SerialName("external_ids") val externalIds: TmdbExternalIdsJson? = null
)

@Serializable
private data class TmdbSeasonDetailsResponse(
    @SerialName("season_number") val seasonNumber: Int = 1,
    val episodes: List<TmdbEpisodeJson> = emptyList()
)

@Serializable
private data class TmdbEpisodeJson(
    val id: Int = 0,
    @SerialName("season_number") val seasonNumber: Int = 1,
    @SerialName("episode_number") val episodeNumber: Int = 1,
    val name: String = "",
    val overview: String? = null,
    @SerialName("still_path") val stillPath: String? = null,
    @SerialName("air_date") val airDate: String? = null,
    val runtime: Int? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0
)

class TmdbClient(private val http: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(12, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).build()
) {
    private var discoverCache: DiscoverDiskCache? = null

    internal fun withDiscoverCache(directory: java.io.File, legacyDirectory: java.io.File): TmdbClient = apply {
        discoverCache = DiscoverDiskCache(directory, legacyDirectory)
    }

    private fun discoverGet(url: String, credential: String, refresh: Boolean = false, cacheKey: String = url): String =
        discoverCache?.readThrough(cacheKey, credential, refresh) { executeGet(url, credential) }
            ?: executeGet(url, credential)
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    @Volatile
    private var userCustomApiKey: String = ""

    fun setCustomApiKey(key: String) {
        userCustomApiKey = normalizeCredential(key)
    }

    fun effectiveApiKey(): String {
        val custom = userCustomApiKey.trim()
        if (custom.isNotEmpty() && custom != "MY_TMDB_API_KEY") return custom
        val builtIn = normalizeCredential(BuildConfig.TMDB_API_KEY)
        return if (builtIn != "MY_TMDB_API_KEY") builtIn else ""
    }

    fun isConfigured(): Boolean = effectiveApiKey().isNotEmpty()

    fun hasCustomCredential(savedKey: String): Boolean {
        val key = normalizeCredential(savedKey)
        return key.isNotEmpty() && key != "MY_TMDB_API_KEY"
    }

    suspend fun testCredential(raw: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val key = normalizeCredential(raw)
            require(key.isNotEmpty()) { "Enter a v3 API key or API Read Access Token." }
            executeGet("https://api.themoviedb.org/3/movie/11", key)
            Unit
        }
    }

    private fun normalizeCredential(raw: String): String = raw.trim().trim('"', '\'').trim()
        .replaceFirst(Regex("^Bearer\\s+", RegexOption.IGNORE_CASE), "")

    internal suspend fun fetchCatalog(
        path: String,
        parameters: Map<String, String>,
        refresh: Boolean
    ): String = withContext(Dispatchers.IO) {
        val apiKey = effectiveApiKey()
        require(apiKey.isNotBlank()) { "Add a TMDB key in Media & playback to open Discover." }
        val url = "https://api.themoviedb.org/3/".toHttpUrl().newBuilder()
            .addPathSegments(path).addQueryParameter("language", "en-US").addQueryParameter("include_adult", "false")
            .apply { parameters.toSortedMap().forEach { (key, value) -> addQueryParameter(key, value) } }.build()
        val dateFilters = parameters.keys.filter {
            it.startsWith("primary_release_date.") || it.startsWith("first_air_date.")
        }
        // Dates in the New shelf's network query change each day. Its saved page keeps the same key.
        val cacheKey = if (dateFilters.isEmpty()) url else url.newBuilder().apply {
            dateFilters.forEach(::removeAllQueryParameters)
            addQueryParameter("droplet_shelf", "new")
        }.build()
        discoverGet(url.toString(), apiKey, refresh, cacheKey.toString())
    }

    suspend fun searchAndFetchDetails(
        rawQueryOrTorrentName: String,
        filePaths: List<String> = emptyList()
    ): TmdbLookupState = withContext(Dispatchers.IO) {
        val apiKey = effectiveApiKey()
        if (apiKey.isEmpty()) {
            return@withContext TmdbLookupState.NotConfigured
        }

        val parsed = TorrentMediaParser.parse(rawQueryOrTorrentName, filePaths)
        if (parsed.cleanTitle.isBlank()) {
            return@withContext TmdbLookupState.NotFound(rawQueryOrTorrentName)
        }

        runCatching {
            // If torrent is strongly detected as a series, prefer TV search first with fallback to multi
            if (parsed.mediaHint == ParsedMediaKind.SERIES) {
                val tvUrl = "https://api.themoviedb.org/3/search/tv".toHttpUrl().newBuilder()

                    .addQueryParameter("query", parsed.cleanTitle)
                    .addQueryParameter("include_adult", "false")
                    .addQueryParameter("language", "en-US")
                    .build()
                val tvResp = json.decodeFromString<TmdbTvSearchResponse>(executeGet(tvUrl.toString(), apiKey))
                if (tvResp.results.isNotEmpty()) {
                    val bestTv = pickBestTvCandidate(tvResp.results, parsed.year, parsed.cleanTitle)
                    val media = fetchTvDetails(
                        tvId = bestTv.id,
                        apiKey = apiKey,
                        queryUsed = parsed.cleanTitle,
                        detectedSeason = parsed.seasonNumber,
                        detectedEpisode = parsed.episodeNumber
                    )
                    return@runCatching TmdbLookupState.Found(media)
                }
            }

            val searchUrl = "https://api.themoviedb.org/3/search/multi".toHttpUrl().newBuilder()

                .addQueryParameter("query", parsed.cleanTitle)
                .addQueryParameter("include_adult", "false")
                .addQueryParameter("language", "en-US")
                .build()

            val searchBody = executeGet(searchUrl.toString(), apiKey)
            val searchResult = json.decodeFromString<TmdbMultiSearchResponse>(searchBody)
            val candidates = searchResult.results.filter {
                it.mediaType == "movie" || it.mediaType == "tv"
            }

            if (candidates.isEmpty()) {
                return@runCatching TmdbLookupState.NotFound(parsed.cleanTitle)
            }

            val best = pickBestCandidate(candidates, parsed.year, parsed.mediaHint, parsed.cleanTitle)
            val media = when (best.mediaType) {
                "tv" -> fetchTvDetails(
                    tvId = best.id,
                    apiKey = apiKey,
                    queryUsed = parsed.cleanTitle,
                    detectedSeason = parsed.seasonNumber,
                    detectedEpisode = parsed.episodeNumber
                )
                else -> fetchMovieDetails(best.id, apiKey, parsed.cleanTitle)
            }
            TmdbLookupState.Found(media)
        }.getOrElse { err ->
            TmdbLookupState.Error(err.message ?: "Unable to reach TMDB", parsed.cleanTitle)
        }
    }

    suspend fun fetchTvSeasonEpisodes(tvId: Int, seasonNumber: Int): Result<List<TmdbEpisodeUi>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val apiKey = effectiveApiKey()
                require(apiKey.isNotEmpty()) { "TMDB API key not configured" }
                fetchSeasonEpisodesInternal(tvId, seasonNumber, apiKey)
            }
        }

    suspend fun enrichTvMediaSeasons(
        cached: TmdbMediaUi,
        torrentName: String,
        filePaths: List<String> = emptyList()
    ): TmdbMediaUi? = withContext(Dispatchers.IO) {
        val apiKey = effectiveApiKey()
        if (apiKey.isEmpty() || cached.mediaType != "TV Series") return@withContext null
        val parsed = TorrentMediaParser.parse(torrentName, filePaths)
        runCatching {
            fetchTvDetails(
                tvId = cached.id,
                apiKey = apiKey,
                queryUsed = cached.queryUsed,
                detectedSeason = parsed.seasonNumber,
                detectedEpisode = parsed.episodeNumber
            )
        }.getOrNull()
    }

    suspend fun fetchFullMediaDetails(
        id: Int,
        mediaType: String,
        cacheDiscover: Boolean = false
    ): Result<TmdbMediaFullDetails> = withContext(Dispatchers.IO) {
        runCatching {
            val apiKey = effectiveApiKey()
            require(apiKey.isNotEmpty()) { "TMDB API key not configured" }
            if (mediaType.equals("TV Series", ignoreCase = true) || mediaType.equals("tv", ignoreCase = true)) {
                fetchFullTvDetails(id, apiKey, cacheDiscover)
            } else {
                fetchFullMovieDetails(id, apiKey, cacheDiscover)
            }
        }
    }

    private fun fetchFullMovieDetails(movieId: Int, apiKey: String, cacheDiscover: Boolean): TmdbMediaFullDetails {
        val url = "https://api.themoviedb.org/3/movie/$movieId".toHttpUrl().newBuilder()

            .addQueryParameter("append_to_response", "credits,keywords,videos,release_dates")
            .addQueryParameter("language", "en-US")
            .build()
        val body = if (cacheDiscover) discoverGet(url.toString(), apiKey) else executeGet(url.toString(), apiKey)
        val detail = json.decodeFromString<TmdbMovieDetailsResponse>(body)
        val usCert = detail.releaseDates?.results
            ?.firstOrNull { it.iso.equals("US", ignoreCase = true) }
            ?.releaseDates
            ?.firstOrNull { it.certification.isNotBlank() }
            ?.certification
        val anyCert = detail.releaseDates?.results
            ?.asSequence()
            ?.flatMap { it.releaseDates.asSequence() }
            ?.firstOrNull { it.certification.isNotBlank() }
            ?.certification
            .orEmpty()
        val crew = detail.credits?.crew.orEmpty()
        val directors = crew
            .filter { it.job.equals("Director", ignoreCase = true) }
            .map { it.name }
            .filter { it.isNotBlank() }
            .distinct()
        val writers = crew
            .filter {
                it.department.equals("Writing", ignoreCase = true) ||
                    it.job.equals("Screenplay", ignoreCase = true) ||
                    it.job.equals("Writer", ignoreCase = true) ||
                    it.job.equals("Story", ignoreCase = true)
            }
            .map { it.name }
            .filter { it.isNotBlank() }
            .distinct()
            .take(6)
        val producers = crew
            .filter {
                it.job.equals("Producer", ignoreCase = true) ||
                    it.job.equals("Executive Producer", ignoreCase = true)
            }
            .map { it.name }
            .filter { it.isNotBlank() }
            .distinct()
            .take(6)

        return TmdbMediaFullDetails(
            id = detail.id,
            mediaType = "Movie",
            title = detail.title,
            originalTitle = detail.originalTitle.orEmpty(),
            originalLanguage = detail.originalLanguage.orEmpty().uppercase(),
            tagline = detail.tagline.orEmpty(),
            overview = detail.overview.orEmpty(),
            status = detail.status.orEmpty(),
            certification = usCert ?: anyCert,
            posterUrl = detail.posterPath?.let { "https://image.tmdb.org/t/p/w500$it" }.orEmpty(),
            backdropUrl = detail.backdropPath?.let { "https://image.tmdb.org/t/p/w1280$it" }.orEmpty(),
            releaseDate = detail.releaseDate.orEmpty(),
            lastAirDate = "",
            runtimeMinutes = detail.runtime ?: 0,
            episodeRunTimes = emptyList(),
            voteAverage = detail.voteAverage,
            voteCount = detail.voteCount,
            popularity = detail.popularity,
            budget = detail.budget,
            revenue = detail.revenue,
            numberOfSeasons = 0,
            numberOfEpisodes = 0,
            inProduction = false,
            collectionName = detail.belongsToCollection?.name.orEmpty(),
            homepage = detail.homepage.orEmpty(),
            imdbId = detail.imdbId.orEmpty(),
            genres = detail.genres.map { it.name }.filter { it.isNotBlank() },
            keywords = detail.keywords?.keywords.orEmpty().map { it.name }.filter { it.isNotBlank() }.distinct(),
            spokenLanguages = detail.spokenLanguages.map {
                (it.englishName ?: it.name).ifBlank { it.name }
            }.filter { it.isNotBlank() }.distinct(),
            originCountries = detail.originCountry.filter { it.isNotBlank() }.distinct(),
            productionCountries = detail.productionCountries.map { it.name.ifBlank { it.iso } }.filter { it.isNotBlank() },
            productionCompanies = detail.productionCompanies.filter { it.name.isNotBlank() }.map {
                TmdbCompanyUi(
                    name = it.name,
                    originCountry = it.originCountry.orEmpty(),
                    logoUrl = it.logoPath?.let { p -> "https://image.tmdb.org/t/p/w185$p" }.orEmpty()
                )
            },
            networks = emptyList(),
            directorsOrCreators = directors,
            writers = writers,
            producers = producers,
            cast = detail.credits?.cast.orEmpty()
                .sortedBy { it.order }
                .take(18)
                .filter { it.name.isNotBlank() }
                .map {
                    TmdbCastUi(
                        name = it.name,
                        character = it.character.orEmpty(),
                        profileUrl = it.profilePath?.let { p -> "https://image.tmdb.org/t/p/w185$p" }.orEmpty()
                    )
                },
            seasons = emptyList(),
            videos = detail.videos?.results.orEmpty()
                .filter { it.key.isNotBlank() && it.name.isNotBlank() }
                .sortedWith(compareByDescending<TmdbVideoJson> { it.type.equals("Trailer", true) }
                    .thenByDescending { it.site.equals("YouTube", true) }.thenByDescending { it.official })
                .take(8)
                .map {
                    TmdbVideoUi(
                        name = it.name,
                        site = it.site,
                        type = it.type,
                        key = it.key,
                        official = it.official
                    )
                }
        )
    }

    private fun fetchFullTvDetails(tvId: Int, apiKey: String, cacheDiscover: Boolean): TmdbMediaFullDetails {
        val url = "https://api.themoviedb.org/3/tv/$tvId".toHttpUrl().newBuilder()

            .addQueryParameter("append_to_response", "credits,keywords,videos,content_ratings,external_ids")
            .addQueryParameter("language", "en-US")
            .build()
        val body = if (cacheDiscover) discoverGet(url.toString(), apiKey) else executeGet(url.toString(), apiKey)
        val detail = json.decodeFromString<TmdbTvDetailsResponse>(body)
        val usCert = detail.contentRatings?.results
            ?.firstOrNull { it.iso.equals("US", ignoreCase = true) }
            ?.rating
            ?.takeIf { it.isNotBlank() }
        val anyCert = detail.contentRatings?.results
            ?.firstOrNull { it.rating.isNotBlank() }
            ?.rating
            .orEmpty()
        val crew = detail.credits?.crew.orEmpty()
        val creators = detail.createdBy.map { it.name }.filter { it.isNotBlank() }.distinct()
        val writers = crew
            .filter {
                it.department.equals("Writing", ignoreCase = true) ||
                    it.job.equals("Writer", ignoreCase = true) ||
                    it.job.equals("Story", ignoreCase = true)
            }
            .map { it.name }
            .filter { it.isNotBlank() }
            .distinct()
            .take(6)
        val producers = crew
            .filter {
                it.job.equals("Producer", ignoreCase = true) ||
                    it.job.equals("Executive Producer", ignoreCase = true)
            }
            .map { it.name }
            .filter { it.isNotBlank() }
            .distinct()
            .take(6)

        return TmdbMediaFullDetails(
            id = detail.id,
            mediaType = "TV Series",
            title = detail.name,
            originalTitle = detail.originalName.orEmpty(),
            originalLanguage = detail.originalLanguage.orEmpty().uppercase(),
            tagline = detail.tagline.orEmpty(),
            overview = detail.overview.orEmpty(),
            status = detail.status.orEmpty(),
            certification = usCert ?: anyCert,
            posterUrl = detail.posterPath?.let { "https://image.tmdb.org/t/p/w500$it" }.orEmpty(),
            backdropUrl = detail.backdropPath?.let { "https://image.tmdb.org/t/p/w1280$it" }.orEmpty(),
            releaseDate = detail.firstAirDate.orEmpty(),
            lastAirDate = detail.lastAirDate.orEmpty(),
            runtimeMinutes = detail.episodeRunTime.firstOrNull() ?: 0,
            episodeRunTimes = detail.episodeRunTime.filter { it > 0 },
            voteAverage = detail.voteAverage,
            voteCount = detail.voteCount,
            popularity = detail.popularity,
            budget = 0L,
            revenue = 0L,
            numberOfSeasons = detail.numberOfSeasons,
            numberOfEpisodes = detail.numberOfEpisodes,
            inProduction = detail.inProduction,
            collectionName = "",
            homepage = detail.homepage.orEmpty(),
            imdbId = detail.externalIds?.imdbId.orEmpty(),
            genres = detail.genres.map { it.name }.filter { it.isNotBlank() },
            keywords = detail.keywords?.results.orEmpty().map { it.name }.filter { it.isNotBlank() }.distinct(),
            spokenLanguages = detail.spokenLanguages.map {
                (it.englishName ?: it.name).ifBlank { it.name }
            }.filter { it.isNotBlank() }.distinct(),
            originCountries = detail.originCountry.filter { it.isNotBlank() }.distinct(),
            productionCountries = detail.productionCountries.map { it.name.ifBlank { it.iso } }.filter { it.isNotBlank() },
            productionCompanies = detail.productionCompanies.filter { it.name.isNotBlank() }.map {
                TmdbCompanyUi(
                    name = it.name,
                    originCountry = it.originCountry.orEmpty(),
                    logoUrl = it.logoPath?.let { p -> "https://image.tmdb.org/t/p/w185$p" }.orEmpty()
                )
            },
            networks = detail.networks.filter { it.name.isNotBlank() }.map {
                TmdbCompanyUi(
                    name = it.name,
                    originCountry = it.originCountry.orEmpty(),
                    logoUrl = it.logoPath?.let { p -> "https://image.tmdb.org/t/p/w185$p" }.orEmpty()
                )
            },
            directorsOrCreators = creators,
            writers = writers,
            producers = producers,
            cast = detail.credits?.cast.orEmpty()
                .sortedBy { it.order }
                .take(18)
                .filter { it.name.isNotBlank() }
                .map {
                    TmdbCastUi(
                        name = it.name,
                        character = it.character.orEmpty(),
                        profileUrl = it.profilePath?.let { p -> "https://image.tmdb.org/t/p/w185$p" }.orEmpty()
                    )
                },
            seasons = detail.seasons
                .sortedBy { it.seasonNumber }
                .map { s ->
                    TmdbSeasonFullUi(
                        seasonNumber = s.seasonNumber,
                        name = s.name.ifBlank { if (s.seasonNumber == 0) "Specials" else "Season ${s.seasonNumber}" },
                        airDate = s.airDate.orEmpty(),
                        episodeCount = s.episodeCount,
                        overview = s.overview.orEmpty(),
                        posterUrl = s.posterPath?.let { p -> "https://image.tmdb.org/t/p/w342$p" }.orEmpty(),
                        voteAverage = s.voteAverage
                    )
                },
            videos = detail.videos?.results.orEmpty()
                .filter { it.key.isNotBlank() && it.name.isNotBlank() }
                .sortedWith(compareByDescending<TmdbVideoJson> { it.type.equals("Trailer", true) }
                    .thenByDescending { it.site.equals("YouTube", true) }.thenByDescending { it.official })
                .take(8)
                .map {
                    TmdbVideoUi(
                        name = it.name,
                        site = it.site,
                        type = it.type,
                        key = it.key,
                        official = it.official
                    )
                }
        )
    }

    private fun pickBestTvCandidate(candidates: List<TmdbTvSearchItem>, targetYear: Int?, title: String): TmdbTvSearchItem {
        val exact = candidates.filter { it.name.equals(title, ignoreCase = true) }
        val preferred = exact.ifEmpty { candidates }
        if (targetYear != null) {
            preferred.firstOrNull { (it.firstAirDate ?: "").startsWith(targetYear.toString()) }?.let { return it }
        }
        return preferred.maxByOrNull { it.popularity } ?: preferred.first()
    }

    private fun pickBestCandidate(
        candidates: List<TmdbMultiItem>,
        targetYear: Int?,
        hint: ParsedMediaKind,
        title: String
    ): TmdbMultiItem {
        val typed = when (hint) {
            ParsedMediaKind.SERIES -> candidates.filter { it.mediaType == "tv" }.ifEmpty { candidates }
            ParsedMediaKind.MOVIE -> candidates.filter { it.mediaType == "movie" }.ifEmpty { candidates }
            ParsedMediaKind.UNKNOWN -> candidates
        }
        val preferred = typed.filter { (it.title ?: it.name).equals(title, ignoreCase = true) }.ifEmpty { typed }
        if (targetYear != null) {
            val yearMatch = preferred.firstOrNull { item ->
                val date = item.releaseDate ?: item.firstAirDate ?: ""
                date.startsWith(targetYear.toString())
            }
            if (yearMatch != null) return yearMatch
        }
        return preferred.maxByOrNull { it.popularity } ?: preferred.first()
    }

    private fun fetchMovieDetails(movieId: Int, apiKey: String, queryUsed: String): TmdbMediaUi {
        val url = "https://api.themoviedb.org/3/movie/$movieId".toHttpUrl().newBuilder()

            .addQueryParameter("append_to_response", "credits")
            .addQueryParameter("language", "en-US")
            .build()
        val detail = json.decodeFromString<TmdbMovieDetailsResponse>(executeGet(url.toString(), apiKey))
        val director = detail.credits?.crew
            ?.firstOrNull { it.job.equals("Director", ignoreCase = true) }
            ?.name
            .orEmpty()
        val cast = detail.credits?.cast
            ?.sortedBy { it.order }
            ?.take(6)
            ?.map { it.name }
            .orEmpty()
        return TmdbMediaUi(
            id = detail.id,
            mediaType = "Movie",
            title = detail.title,
            tagline = detail.tagline.orEmpty(),
            overview = detail.overview.orEmpty(),
            posterUrl = detail.posterPath?.let { "https://image.tmdb.org/t/p/w500$it" }.orEmpty(),
            backdropUrl = detail.backdropPath?.let { "https://image.tmdb.org/t/p/w780$it" }.orEmpty(),
            releaseDate = detail.releaseDate.orEmpty(),
            runtimeMinutes = detail.runtime ?: 0,
            voteAverage = detail.voteAverage,
            voteCount = detail.voteCount,
            genres = detail.genres.map { it.name }.filter { it.isNotBlank() },
            cast = cast,
            directorOrCreator = director,
            queryUsed = queryUsed
        )
    }

    private fun fetchTvDetails(
        tvId: Int,
        apiKey: String,
        queryUsed: String,
        detectedSeason: Int?,
        detectedEpisode: Int?
    ): TmdbMediaUi {
        val url = "https://api.themoviedb.org/3/tv/$tvId".toHttpUrl().newBuilder()

            .addQueryParameter("append_to_response", "credits")
            .addQueryParameter("language", "en-US")
            .build()
        val detail = json.decodeFromString<TmdbTvDetailsResponse>(executeGet(url.toString(), apiKey))
        val creator = detail.createdBy.firstOrNull()?.name.orEmpty()
        val cast = detail.credits?.cast
            ?.sortedBy { it.order }
            ?.take(6)
            ?.map { it.name }
            .orEmpty()
        val seasons = detail.seasons
            .filter { it.episodeCount > 0 }
            .sortedBy { it.seasonNumber }
            .map { s ->
                TmdbSeasonSummary(
                    seasonNumber = s.seasonNumber,
                    name = s.name.ifBlank { if (s.seasonNumber == 0) "Specials" else "Season ${s.seasonNumber}" },
                    episodeCount = s.episodeCount
                )
            }
        val seasonToFetch = detectedSeason
            ?: seasons.firstOrNull { it.seasonNumber >= 1 }?.seasonNumber
            ?: seasons.firstOrNull()?.seasonNumber
        val initialEpisodes = if (seasonToFetch != null) {
            runCatching { fetchSeasonEpisodesInternal(detail.id, seasonToFetch, apiKey) }.getOrElse { emptyList() }
        } else {
            emptyList()
        }

        return TmdbMediaUi(
            id = detail.id,
            mediaType = "TV Series",
            title = detail.name,
            tagline = detail.tagline.orEmpty(),
            overview = detail.overview.orEmpty(),
            posterUrl = detail.posterPath?.let { "https://image.tmdb.org/t/p/w500$it" }.orEmpty(),
            backdropUrl = detail.backdropPath?.let { "https://image.tmdb.org/t/p/w780$it" }.orEmpty(),
            releaseDate = detail.firstAirDate.orEmpty(),
            runtimeMinutes = detail.episodeRunTime.firstOrNull() ?: 0,
            voteAverage = detail.voteAverage,
            voteCount = detail.voteCount,
            genres = detail.genres.map { it.name }.filter { it.isNotBlank() },
            cast = cast,
            directorOrCreator = creator,
            queryUsed = queryUsed,
            detectedSeason = detectedSeason,
            detectedEpisode = detectedEpisode,
            seasons = seasons,
            initialEpisodes = initialEpisodes
        )
    }

    private fun fetchSeasonEpisodesInternal(
        tvId: Int,
        seasonNumber: Int,
        apiKey: String
    ): List<TmdbEpisodeUi> {
        val url = "https://api.themoviedb.org/3/tv/$tvId/season/$seasonNumber".toHttpUrl().newBuilder()

            .addQueryParameter("language", "en-US")
            .build()
        val resp = json.decodeFromString<TmdbSeasonDetailsResponse>(executeGet(url.toString(), apiKey))
        return resp.episodes.map { ep ->
            TmdbEpisodeUi(
                id = ep.id,
                seasonNumber = ep.seasonNumber,
                episodeNumber = ep.episodeNumber,
                name = ep.name.ifBlank { "Episode ${ep.episodeNumber}" },
                overview = ep.overview.orEmpty(),
                stillUrl = ep.stillPath?.let { "https://image.tmdb.org/t/p/w500$it" }.orEmpty(),
                airDate = ep.airDate.orEmpty(),
                runtimeMinutes = ep.runtime ?: 0,
                voteAverage = ep.voteAverage
            )
        }.sortedBy { it.episodeNumber }
    }

    private fun executeGet(url: String, credential: String): String {
        val jwt = credential.count { it == '.' } == 2
        val requestUrl = url.toHttpUrl().newBuilder().apply {
            if (!jwt) addQueryParameter("api_key", credential)
        }.build()
        val req = Request.Builder().url(requestUrl).apply {
            if (jwt) header("Authorization", "Bearer $credential")
        }.build()
        http.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                error(when (resp.code) {
                    401, 403 -> "TMDB rejected the credential. Check your v3 API key or API Read Access Token in Settings."
                    429 -> "TMDB rate limit reached. Try again shortly."
                    else -> "TMDB returned HTTP ${resp.code}."
                })
            }
            return body
        }
    }

    companion object {
        fun parseMediaQueryFromTorrentName(rawName: String): ParsedMediaQuery {
            val parsed = TorrentMediaParser.parse(rawName)
            return ParsedMediaQuery(title = parsed.cleanTitle, year = parsed.year)
        }
    }
}
