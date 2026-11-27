package com.eclipsevault.droplet.core.search

import android.util.AtomicFile
import android.util.Xml
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.InputStream
import java.util.Locale

internal class AcademicTorrentIndex(directory: File, private val http: OkHttpClient) {
    private val cache = AtomicFile(File(directory, "academic-torrents-index.xml"))

    @Synchronized
    fun search(query: String): List<SearchResultUi> {
        if (!cache.baseFile.isFile || System.currentTimeMillis() - cache.baseFile.lastModified() > 24 * 60 * 60 * 1000L) {
            runCatching { refresh() }.getOrElse { if (!cache.baseFile.isFile) throw it }
        }
        return cache.openRead().use { read(it, query) }
    }

    private fun refresh() {
        val request = Request.Builder().url("https://academictorrents.com/database.xml").build()
        http.newCall(request).execute().use { response ->
            val body = response.body ?: error("Academic Torrents returned no index.")
            check(response.isSuccessful) { "Academic Torrents HTTP " + response.code }
            val output = cache.startWrite()
            try {
                body.byteStream().use { input ->
                    val buffer = ByteArray(32 * 1024)
                    var total = 0
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        check(total <= 16 * 1024 * 1024) { "Academic Torrents index exceeds the download limit." }
                        output.write(buffer, 0, count)
                    }
                }
                cache.finishWrite(output)
            } catch (failure: Exception) {
                cache.failWrite(output)
                throw failure
            }
        }
    }

    private fun read(input: InputStream, query: String): List<SearchResultUi> {
        val words = query.lowercase(Locale.ROOT).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(input, null)
        val out = mutableListOf<SearchResultUi>()
        var itemDepth = -1
        var title = ""
        var hash = ""
        var size = 0L
        while (parser.next() != XmlPullParser.END_DOCUMENT && out.size < 50) {
            if (parser.eventType == XmlPullParser.START_TAG) {
                if (parser.name == "item") {
                    itemDepth = parser.depth
                    title = ""
                    hash = ""
                    size = 0
                } else if (itemDepth >= 0 && parser.depth == itemDepth + 1) {
                    when (parser.name) {
                        "title" -> title = parser.nextText()
                        "infohash" -> hash = parser.nextText().trim()
                        "guid" -> if (hash.isEmpty()) hash = parser.nextText().trim().substringAfterLast('/')
                        "size" -> size = parser.nextText().trim().toLongOrNull() ?: 0L
                        "enclosure" -> size = parser.getAttributeValue(null, "length")?.toLongOrNull() ?: size
                    }
                }
            } else if (parser.eventType == XmlPullParser.END_TAG && parser.name == "item" && itemDepth == parser.depth) {
                itemDepth = -1
                if (hash.matches(Regex("[a-fA-F0-9]{40}")) && words.all { title.contains(it, ignoreCase = true) }) {
                    out.add(SearchResultUi("academic_" + hash, title, "https://academictorrents.com/download/" + hash + ".torrent",
                        false, size, -1, -1, "Academic Torrents", "Research"))
                }
            }
        }
        return out
    }
}
