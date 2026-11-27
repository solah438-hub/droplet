package com.eclipsevault.droplet.core.search

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.StringReader
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory

enum class TorrentSearchSource(val label: String) {
    ALL("All Sources"),
    INTERNET_ARCHIVE("Internet Archive"),
    ACADEMIC("Academic Torrents"),
    TORZNAB("Custom Torznab")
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

class TorrentSearchClient(private val cacheDirectory: java.io.File? = null) {

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    private val academic by lazy { cacheDirectory?.let { AcademicTorrentIndex(it, client) } }

    suspend fun search(
        query: String,
        source: TorrentSearchSource,
        torznabUrl: String,
        torznabApiKey: String
    ): Result<List<SearchResultUi>> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return@withContext Result.success(emptyList())

        val results = mutableListOf<SearchResultUi>()
        var lastError: Throwable? = null
        var succeeded = false

        if (source == TorrentSearchSource.ALL || source == TorrentSearchSource.INTERNET_ARCHIVE) {
            runCatching { searchInternetArchive(cleanQuery) }
                .onSuccess { succeeded = true; results.addAll(it) }
                .onFailure { lastError = it }
        }

        if (source == TorrentSearchSource.ALL || source == TorrentSearchSource.ACADEMIC) {
            runCatching { checkNotNull(academic).search(cleanQuery) }
                .onSuccess { succeeded = true; results.addAll(it) }
                .onFailure { lastError = it }
        }

        if ((source == TorrentSearchSource.ALL || source == TorrentSearchSource.TORZNAB) &&
            torznabUrl.isNotBlank()
        ) {
            runCatching { searchTorznab(cleanQuery, torznabUrl, torznabApiKey) }
                .onSuccess { succeeded = true; results.addAll(it) }
                .onFailure { lastError = it }
        } else if (source == TorrentSearchSource.TORZNAB && torznabUrl.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("Configure your Torznab / Jackett / Prowlarr URL in Settings first")
            )
        }

        if (!succeeded && lastError != null) {
            Result.failure(lastError!!)
        } else {
            Result.success(results.distinctBy { it.downloadUrl }.sortedByDescending { it.seeders })
        }
    }

    private fun searchInternetArchive(query: String): List<SearchResultUi> {
        val url = "https://archive.org/advancedsearch.php".toHttpUrlOrNull()!!
            .newBuilder()
            .addQueryParameter("q", "$query AND mediatype:(software OR movies OR audio OR data)")
            .addQueryParameter("fl[]", "identifier")
            .addQueryParameter("fl[]", "title")
            .addQueryParameter("fl[]", "item_size")
            .addQueryParameter("fl[]", "downloads")
            .addQueryParameter("fl[]", "mediatype")
            .addQueryParameter("rows", "25")
            .addQueryParameter("page", "1")
            .addQueryParameter("output", "json")
            .build()

        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Droplet-BitTorrent/1.4")
            .build()

        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("Internet Archive HTTP ${resp.code}")
            val body = resp.body?.string() ?: error("Empty search response")
            val json = JSONObject(body)
            val docs = json.optJSONObject("response")?.optJSONArray("docs") ?: return emptyList()
            val list = ArrayList<SearchResultUi>(docs.length())
            for (i in 0 until docs.length()) {
                val doc = docs.optJSONObject(i) ?: continue
                val id = doc.optString("identifier").takeIf { it.isNotBlank() } ?: continue
                val title = doc.optString("title", id).ifBlank { id }
                val size = doc.optLong("item_size", 0L).coerceAtLeast(0L)
                val mediaType = doc.optString("mediatype", "")
                val torrentUrl = "https://archive.org/download/$id/${id}_archive.torrent"
                list.add(
                    SearchResultUi(
                        id = "ia_$id",
                        title = title,
                        downloadUrl = torrentUrl,
                        isMagnet = false,
                        sizeBytes = size,
                        seeders = -1,
                        leechers = -1,
                        source = "Internet Archive",
                        categoryLabel = mediaType
                    )
                )
            }
            return list
        }
    }

    private fun searchTorznab(query: String, baseUrl: String, apiKey: String): List<SearchResultUi> {
        val parsed = baseUrl.trim().toHttpUrlOrNull()
            ?: error("Invalid Torznab URL")
        val url = parsed.newBuilder()
            .addQueryParameter("t", "search")
            .addQueryParameter("q", query)
            .apply {
                if (apiKey.isNotBlank()) addQueryParameter("apikey", apiKey.trim())
            }
            .build()

        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Droplet-BitTorrent/1.4")
            .build()

        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("Torznab HTTP ${resp.code}")
            val xml = resp.body?.string() ?: error("Empty Torznab response")
            return parseTorznabXml(xml)
        }
    }

    fun parseTorznabXml(xml: String): List<SearchResultUi> {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            isExpandEntityReferences = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
        val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(xml)))
        val items = doc.getElementsByTagName("item")
        val out = mutableListOf<SearchResultUi>()

        for (i in 0 until items.length) {
            val itemEl = items.item(i) as? Element ?: continue
            var title = ""
            var link = ""
            var enclosure = ""
            var magnet = ""
            var size = 0L
            var seeders = -1
            var leechers = -1
            var category = ""

            val children = itemEl.childNodes
            for (j in 0 until children.length) {
                val node = children.item(j)
                if (node.nodeType != Node.ELEMENT_NODE) continue
                val el = node as Element
                when (el.tagName.lowercase()) {
                    "title" -> title = el.textContent?.trim().orEmpty()
                    "link" -> if (link.isBlank()) link = el.textContent?.trim().orEmpty()
                    "size" -> if (size == 0L) size = el.textContent?.trim()?.toLongOrNull() ?: 0L
                    "category" -> if (category.isBlank()) category = el.textContent?.trim().orEmpty()
                    "enclosure" -> {
                        val u = el.getAttribute("url").orEmpty()
                        val len = el.getAttribute("length").toLongOrNull() ?: 0L
                        if (u.startsWith("magnet:", ignoreCase = true)) magnet = u else enclosure = u
                        if (len > 0L && size == 0L) size = len
                    }
                    "torznab:attr", "newznab:attr" -> {
                        val attrName = el.getAttribute("name").orEmpty().lowercase()
                        val attrVal = el.getAttribute("value").orEmpty()
                        when (attrName) {
                            "seeders" -> seeders = attrVal.toIntOrNull() ?: seeders
                            "peers" -> {
                                val peers = attrVal.toIntOrNull() ?: -1
                                if (peers >= 0) leechers = (peers - maxOf(seeders, 0)).coerceAtLeast(0)
                            }
                            "leechers" -> leechers = attrVal.toIntOrNull() ?: leechers
                            "size" -> size = attrVal.toLongOrNull() ?: size
                            "magneturl" -> if (attrVal.startsWith("magnet:", ignoreCase = true)) magnet = attrVal
                        }
                    }
                }
            }

            val dl = when {
                magnet.isNotBlank() -> magnet
                enclosure.isNotBlank() -> enclosure
                else -> link
            }
            if (title.isNotBlank() && dl.isNotBlank()) {
                out.add(
                    SearchResultUi(
                        id = "tz_${out.size}_${title.hashCode()}",
                        title = title.trim(),
                        downloadUrl = dl.trim(),
                        isMagnet = dl.trim().startsWith("magnet:", ignoreCase = true),
                        sizeBytes = size,
                        seeders = seeders,
                        leechers = leechers,
                        source = "Torznab",
                        categoryLabel = category
                    )
                )
            }
        }
        return out
    }
}
