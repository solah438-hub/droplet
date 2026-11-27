package com.eclipsevault.droplet.core.search

import com.eclipsevault.droplet.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class TorrentSearchSource(val label: String) {
    ALL("All sources"),
    KNABEN("Knaben"),
    BITSEARCH("Bitsearch")
}

data class SearchResultUi(
    val id: String,
    val title: String,
    val downloadUrl: String,
    val isMagnet: Boolean,
    val sizeBytes: Long,
    val seeders: Int,
    val leechers: Int,
    val source: String,
    val categoryLabel: String = ""
)

data class PublicTorrentResults(val items: List<SearchResultUi>, val unavailableSources: List<String>)

class TorrentSearchClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .callTimeout(18, TimeUnit.SECONDS).build()
) {
    suspend fun search(query: String, source: TorrentSearchSource): PublicTorrentResults = supervisorScope {
        val clean = query.trim().take(180)
        val providers = if (source == TorrentSearchSource.ALL) {
            listOf(TorrentSearchSource.KNABEN, TorrentSearchSource.BITSEARCH)
        } else listOf(source)
        if (clean.isBlank()) return@supervisorScope PublicTorrentResults(emptyList(), emptyList())
        val responses = providers.map { provider ->
            async {
                provider to try {
                    Result.success(withContext(Dispatchers.IO) { fetch(provider, clean) })
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Result.failure(error)
                }
            }
        }.awaitAll()
        if (responses.all { it.second.isFailure }) {
            error(responses.singleOrNull()?.second?.exceptionOrNull()?.message
                ?: "Public torrent indexes are unavailable. Try again shortly.")
        }
        val results = responses.flatMap { it.second.getOrDefault(emptyList()) }
            .sortedByDescending { it.seeders }.distinctBy { it.id }
        PublicTorrentResults(results, responses.filter { it.second.isFailure }.map { it.first.label })
    }

    private fun fetch(provider: TorrentSearchSource, query: String): List<SearchResultUi> {
        val request = Request.Builder().header("User-Agent", "Droplet/" + BuildConfig.VERSION_NAME)
            .header("Accept", "application/json")
        when (provider) {
            TorrentSearchSource.KNABEN -> {
                val body = JSONObject().put("query", query).put("search_field", "title")
                    .put("search_type", "100%").put("size", 45).put("hide_unsafe", true).put("hide_xxx", true)
                request.url("https://api.knaben.org/v1").post(body.toString().toRequestBody("application/json".toMediaType()))
            }
            TorrentSearchSource.BITSEARCH -> request.url("https://bitsearch.eu/api/v1/search".toHttpUrl()
                .newBuilder().addQueryParameter("q", query).addQueryParameter("sort", "seeders")
                .addQueryParameter("limit", "45").build())
            TorrentSearchSource.ALL -> error("Choose a provider.")
        }
        return client.newCall(request.build()).execute().use { response ->
            if (!response.isSuccessful) {
                val reason = if (response.code == 429) " reached its request limit." else " returned HTTP " + response.code + "."
                error(provider.label + reason)
            }
            val body = response.body ?: error(provider.label + " returned an empty response.")
            check(body.contentLength() <= 2_097_152) { "Torrent search response is too large." }
            val bytes = body.source()
            check(!bytes.request(2_097_153L)) { "Torrent search response is too large." }
            parsePublicResults(JSONObject(bytes.readUtf8()), provider)
        }
    }
}

private val publicInfoHash = Regex("[0-9a-f]{40}", RegexOption.IGNORE_CASE)
private val magnetHash = Regex("(?:[?&])xt=urn:btih:([0-9a-f]{40})(?:&|$)", RegexOption.IGNORE_CASE)

internal fun parsePublicResults(payload: JSONObject, provider: TorrentSearchSource): List<SearchResultUi> {
    val knaben = provider == TorrentSearchSource.KNABEN
    val rows: JSONArray = payload.optJSONArray(if (knaben) "hits" else "results")
        ?: error(provider.label + " returned an unexpected response.")
    return (0 until minOf(rows.length(), 100)).mapNotNull { index ->
        val row = rows.optJSONObject(index) ?: return@mapNotNull null
        val title = row.optString("title").trim().take(300)
        val category = row.optString("category").take(80)
        if (title.isBlank() || category.contains("adult", true) || category.contains("xxx", true)) return@mapNotNull null
        val provided = if (knaben) row.optString("magnetUrl") else ""
        val knownHash = row.optString(if (knaben) "hash" else "infohash").takeIf(publicInfoHash::matches)
        val providedHash = magnetHash.find(provided)?.groupValues?.get(1)
        val hash = (knownHash ?: providedHash)?.lowercase(Locale.ROOT) ?: return@mapNotNull null
        // Only import the identified content and approved tracker parameters. Search providers cannot specify web seeds.
        val magnet = buildString {
            append("magnet:?xt=urn:btih:").append(hash)
            if (provided.startsWith("magnet:?", true) && providedHash.equals(hash, true)) {
                provided.substringAfter('?').split('&').asSequence().filter { it.startsWith("tr=") }
                    .filter { it.length <= 600 }.take(25).forEach { append('&').append(it) }
            }
        }
        SearchResultUi(hash, title, magnet, true, row.optLong(if (knaben) "bytes" else "size").coerceAtLeast(0),
            row.optInt("seeders", -1), row.optInt(if (knaben) "peers" else "leechers", -1), provider.label, category)
    }
}
