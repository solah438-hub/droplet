package com.eclipsevault.droplet.core.rss

import com.eclipsevault.droplet.data.db.RssArticleEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.StringReader
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory

data class ParsedRssFeedResult(
    val feedTitle: String?,
    val articles: List<RssArticleEntity>
)

data class RssRuleDecision(val matches: Boolean, val reason: String)

class RssManager {

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    suspend fun fetchFeed(feedId: Long, url: String): Result<ParsedRssFeedResult> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url(url.trim())
                .header("User-Agent", "Droplet-BitTorrent/1.4")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("HTTP ${response.code}: ${response.message}")
                }
                val xml = response.body?.string()?.takeIf { it.isNotBlank() }
                    ?: error("Empty RSS response")
                parseFeedXml(feedId, xml)
            }
        }
    }

    suspend fun downloadTorrentFile(url: String): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url(url.trim())
                .header("User-Agent", "Droplet-BitTorrent/1.4")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("HTTP ${response.code} downloading .torrent")
                }
                val bytes = response.body?.bytes() ?: error("Empty .torrent body")
                if (bytes.isEmpty()) error("Downloaded empty .torrent file")
                bytes
            }
        }
    }

    fun parseFeedXml(feedId: Long, xml: String): ParsedRssFeedResult {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            isExpandEntityReferences = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
        val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(xml)))
        val root = doc.documentElement ?: return ParsedRssFeedResult(null, emptyList())

        var channelTitle: String? = null
        val rootName = root.tagName.lowercase()
        if (rootName == "feed") {
            channelTitle = directChildText(root, "title")
        } else {
            val channel = firstDirectChild(root, "channel")
            channelTitle = if (channel != null) directChildText(channel, "title") else directChildText(root, "title")
        }

        val articles = mutableListOf<RssArticleEntity>()
        val itemElements = collectElementsByTagNames(root, setOf("item", "entry"))
        for (itemEl in itemElements) {
            var itemTitle = ""
            var itemLink = ""
            var itemGuid = ""
            var itemEnclosure = ""
            var itemMagnet = ""
            var itemPubDate = 0L

            val children = itemEl.childNodes
            for (i in 0 until children.length) {
                val node = children.item(i)
                if (node.nodeType != Node.ELEMENT_NODE) continue
                val el = node as Element
                val name = el.tagName.lowercase()
                when (name) {
                    "title" -> {
                        val t = el.textContent?.trim().orEmpty()
                        if (t.isNotEmpty()) itemTitle = t
                    }
                    "guid", "id" -> {
                        val t = el.textContent?.trim().orEmpty()
                        if (t.isNotEmpty()) itemGuid = t
                    }
                    "magneturi", "torrent:magneturi" -> {
                        val t = el.textContent?.trim().orEmpty()
                        if (t.isNotEmpty()) itemMagnet = t
                    }
                    "pubdate", "updated", "published", "dc:date" -> {
                        if (itemPubDate == 0L) {
                            val t = el.textContent?.trim().orEmpty()
                            if (t.isNotEmpty()) itemPubDate = parseDateMillis(t)
                        }
                    }
                    "enclosure", "media:content", "content" -> {
                        val encUrl = el.getAttribute("url").orEmpty()
                        val encType = el.getAttribute("type").orEmpty()
                        if (encUrl.startsWith("magnet:", ignoreCase = true)) {
                            itemMagnet = encUrl
                        } else if (encUrl.isNotBlank() && (
                                encType.contains("torrent", ignoreCase = true) ||
                                    encUrl.contains(".torrent", ignoreCase = true) ||
                                    itemEnclosure.isBlank()
                                )
                        ) {
                            itemEnclosure = encUrl
                        }
                    }
                    "link" -> {
                        val href = el.getAttribute("href").orEmpty()
                        val rel = el.getAttribute("rel").orEmpty()
                        val type = el.getAttribute("type").orEmpty()
                        if (href.isNotBlank()) {
                            if (href.startsWith("magnet:", ignoreCase = true)) {
                                itemMagnet = href
                            } else if (rel == "enclosure" || type.contains("torrent", ignoreCase = true)) {
                                itemEnclosure = href
                            } else if (itemLink.isBlank()) {
                                itemLink = href
                            }
                        } else {
                            val textLink = el.textContent?.trim().orEmpty()
                            if (textLink.isNotBlank() && itemLink.isBlank()) {
                                itemLink = textLink
                            }
                        }
                    }
                }
            }

            val downloadUrl = when {
                itemMagnet.startsWith("magnet:", ignoreCase = true) -> itemMagnet
                itemLink.startsWith("magnet:", ignoreCase = true) -> itemLink
                itemEnclosure.isNotBlank() -> itemEnclosure
                itemLink.contains(".torrent", ignoreCase = true) -> itemLink
                else -> itemLink
            }
            if (itemTitle.isNotBlank() && downloadUrl.isNotBlank()) {
                val rawKey = "$feedId|${itemGuid.ifBlank { itemTitle }}|$downloadUrl"
                articles.add(
                    RssArticleEntity(
                        articleId = sha1Hex(rawKey),
                        feedId = feedId,
                        title = itemTitle.trim(),
                        link = itemLink.ifBlank { downloadUrl },
                        torrentOrMagnetUrl = downloadUrl.trim(),
                        publishedAtMillis = if (itemPubDate > 0L) itemPubDate else System.currentTimeMillis()
                    )
                )
            }
        }
        return ParsedRssFeedResult(channelTitle?.takeIf { it.isNotBlank() }, articles)
    }

    private fun firstDirectChild(parent: Element, tagNameLower: String): Element? {
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val n = children.item(i)
            if (n.nodeType == Node.ELEMENT_NODE) {
                val el = n as Element
                if (el.tagName.equals(tagNameLower, ignoreCase = true)) return el
            }
        }
        return null
    }

    private fun directChildText(parent: Element, tagNameLower: String): String? {
        return firstDirectChild(parent, tagNameLower)?.textContent?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun collectElementsByTagNames(root: Element, namesLower: Set<String>): List<Element> {
        val result = mutableListOf<Element>()
        fun walk(el: Element) {
            val children = el.childNodes
            for (i in 0 until children.length) {
                val n = children.item(i)
                if (n.nodeType == Node.ELEMENT_NODE) {
                    val childEl = n as Element
                    if (childEl.tagName.lowercase() in namesLower) {
                        result.add(childEl)
                    } else {
                        walk(childEl)
                    }
                }
            }
        }
        walk(root)
        return result
    }

    fun matchesFilters(title: String, includeRegex: String, excludeRegex: String): Boolean =
        explainFilters(title, includeRegex, excludeRegex).matches

    fun explainFilters(title: String, includeRegex: String, excludeRegex: String): RssRuleDecision {
        val include = when {
            includeRegex.isBlank() -> null
            else -> runCatching { Regex(includeRegex, RegexOption.IGNORE_CASE) }.getOrNull()
                ?: return RssRuleDecision(false, "Invalid include pattern")
        }
        val exclude = when {
            excludeRegex.isBlank() -> null
            else -> runCatching { Regex(excludeRegex, RegexOption.IGNORE_CASE) }.getOrNull()
                ?: return RssRuleDecision(false, "Invalid exclude pattern")
        }
        return when {
            include != null && !include.containsMatchIn(title) -> RssRuleDecision(false, "Title did not match the include pattern")
            exclude?.containsMatchIn(title) == true -> RssRuleDecision(false, "Title matched the exclude pattern")
            include != null -> RssRuleDecision(true, "Title matched the include pattern")
            else -> RssRuleDecision(true, "No include pattern required and no exclusion matched")
        }
    }

    private fun parseDateMillis(raw: String): Long {
        val patterns = listOf(
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "EEE, dd MMM yyyy HH:mm:ss z",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd HH:mm:ss"
        )
        for (pattern in patterns) {
            runCatching {
                val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                return sdf.parse(raw)?.time ?: continue
            }
        }
        return 0L
    }

    private fun sha1Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
