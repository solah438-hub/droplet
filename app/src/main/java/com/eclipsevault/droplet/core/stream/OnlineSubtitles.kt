package com.eclipsevault.droplet.core.stream

import android.content.Context
import androidx.media3.common.MimeTypes
import com.eclipsevault.droplet.BuildConfig
import com.eclipsevault.droplet.core.tmdb.ParsedMediaKind
import com.eclipsevault.droplet.core.tmdb.TorrentMediaParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

enum class SubtitleProvider(val label: String) {
    OPEN_SUBTITLES("OpenSubtitles"), SUBDL("SubDL")
}

data class SubtitleMatch(
    val label: String,
    val language: String,
    val reference: String,
    val format: String,
    val exact: Boolean = false
)

data class LocalSubtitle(val file: File, val language: String, val mime: String, val label: String)

class OnlineSubtitleClient(private val context: Context) {
    private val client = OkHttpClient.Builder().callTimeout(25, TimeUnit.SECONDS)
        .followSslRedirects(false).build()
    private val open = "https://api.opensubtitles.com/api/v1/".toHttpUrl()
    private val subDl = "https://api.subdl.com/api/v1/subtitles".toHttpUrl()
    private val subDlFiles = "https://dl.subdl.com/".toHttpUrl()

    suspend fun search(
        provider: SubtitleProvider,
        key: String,
        fileName: String,
        language: String,
        hashFile: File?,
        titleOverride: String? = null
    ): List<SubtitleMatch> = withContext(Dispatchers.IO) {
        val parsed = TorrentMediaParser.parse(fileName)
        val title = titleOverride?.trim()?.takeIf { it.isNotEmpty() }
            ?: parsed.cleanTitle.ifBlank { fileName.substringBeforeLast('.') }
        val isSeries = parsed.mediaHint == ParsedMediaKind.SERIES
        when (provider) {
            SubtitleProvider.OPEN_SUBTITLES -> {
                val hash = hashFile?.let(::openSubtitlesMovieHash)
                val url = open.resolve("subtitles")!!.newBuilder()
                    .addQueryParameter("languages", language.lowercase(Locale.ROOT))
                    .addQueryParameter("query", title)
                    .apply {
                        if (hash != null) addQueryParameter("moviehash", hash)
                        parsed.seasonNumber?.let { addQueryParameter("season_number", it.toString()) }
                        parsed.episodeNumber?.let { addQueryParameter("episode_number", it.toString()) }
                        if (!isSeries) parsed.year?.let { addQueryParameter("year", it.toString()) }
                    }
                    .build()
                val response = json(openRequest(url, key).build(), provider)
                response.optJSONArray("data").objects().mapNotNull { row ->
                    val attributes = row.optJSONObject("attributes") ?: return@mapNotNull null
                    val file = attributes.optJSONArray("files")?.optJSONObject(0) ?: return@mapNotNull null
                    val id = file.optLong("file_id")
                    if (id <= 0) return@mapNotNull null
                    val label = attributes.optString("release").ifBlank { file.optString("file_name", title) }
                    SubtitleMatch(label, attributes.optString("language", language), id.toString(),
                        subtitleExtension(file.optString("file_name")) ?: "srt", attributes.optBoolean("moviehash_match"))
                }.sortedByDescending { it.exact }
            }
            SubtitleProvider.SUBDL -> {
                val request = subDl.newBuilder().addQueryParameter("api_key", key)
                    .addQueryParameter("film_name", title)
                    .addQueryParameter("languages", language.uppercase(Locale.ROOT))
                    .addQueryParameter("unpack", "1")
                    .apply {
                        if (isSeries) addQueryParameter("type", "tv")
                        else if (parsed.mediaHint == ParsedMediaKind.MOVIE) addQueryParameter("type", "movie")
                        if (!isSeries) parsed.year?.let { addQueryParameter("year", it.toString()) }
                        parsed.seasonNumber?.let { addQueryParameter("season_number", it.toString()) }
                        parsed.episodeNumber?.let { addQueryParameter("episode_number", it.toString()) }
                    }.build()
                val response = json(Request.Builder().url(request).build(), provider)
                check(response.optBoolean("status")) {
                    "SubDL could not complete the search. Check your key or try a different title."
                }
                response.optJSONArray("subtitles").objects().flatMap { row ->
                    val release = row.optString("release_name").ifBlank { row.optString("name", title) }
                    val files = row.optJSONArray("unpack_files").objects().filter { file ->
                        val season = file.optInt("season")
                        val episode = file.optInt("episode")
                        (parsed.seasonNumber == null || season == 0 || parsed.seasonNumber == season) &&
                            (parsed.episodeNumber == null || episode == 0 || parsed.episodeNumber == episode)
                    }
                    val raw = files.mapNotNull { file ->
                        val path = file.optString("url").takeIf { it.startsWith("/subtitle/") } ?: return@mapNotNull null
                        val ext = subtitleExtension(file.optString("name")) ?: subtitleExtension("." + file.optString("format"))
                            ?: return@mapNotNull null
                        SubtitleMatch(file.optString("name").ifBlank { release }, file.optString("language", language), path, ext)
                    }
                    if (raw.isNotEmpty()) raw else if (row.optBoolean("full_season")) emptyList()
                    else listOfNotNull(row.optString("url").takeIf { it.startsWith("/subtitle/") }?.let {
                        SubtitleMatch(release, row.optString("language", language), it, "zip")
                    })
                }
            }
        }.distinctBy { it.reference }.take(40)
    }

    suspend fun download(provider: SubtitleProvider, key: String, match: SubtitleMatch): LocalSubtitle =
        withContext(Dispatchers.IO) {
            val url = when (provider) {
                SubtitleProvider.OPEN_SUBTITLES -> {
                    val body = JSONObject().put("file_id", match.reference.toLong()).put("sub_format", "srt")
                    val request = openRequest(open.resolve("download")!!, key)
                        .post(body.toString().toRequestBody("application/json".toMediaType())).build()
                    val link = json(request, provider).optString("link").toHttpUrlOrNull()
                    check(link?.isHttps == true) { "OpenSubtitles returned an invalid download link." }
                    link
                }
                SubtitleProvider.SUBDL -> {
                    val link = subDlFiles.resolve(match.reference)
                    check(link?.host == subDlFiles.host && link.isHttps) { "SubDL returned an invalid download link." }
                    link
                }
            }
            val request = Request.Builder().url(url).build()
            val saved = client.newCall(request).execute().use { response ->
                val body = response.body ?: error("The subtitle download was empty.")
                check(response.isSuccessful) { provider.label + " download failed (HTTP " + response.code + ")." }
                val bytes = body.byteStream().use(InputStream::readSubtitleBytes)
                if (match.format == "zip" || bytes.take(2) == listOf(80.toByte(), 75.toByte())) {
                    unpackSingle(bytes)
                } else {
                    val extension = if (provider == SubtitleProvider.OPEN_SUBTITLES) "srt" else match.format
                    extension to bytes
                }
            }
            val mime = when (saved.first) {
                "vtt" -> MimeTypes.TEXT_VTT
                "ass", "ssa" -> MimeTypes.TEXT_SSA
                else -> MimeTypes.APPLICATION_SUBRIP
            }
            val directory = File(context.cacheDir, "online-subtitles").apply { mkdirs() }
            val file = File.createTempFile("subtitle-", "." + saved.first, directory)
            file.writeBytes(saved.second)
            LocalSubtitle(file, match.language.lowercase(Locale.ROOT), mime, match.label)
        }

    private fun openRequest(url: HttpUrl, key: String): Request.Builder =
        Request.Builder().url(url).header("Api-Key", key)
            .header("User-Agent", "Droplet v" + BuildConfig.VERSION_NAME).header("Accept", "application/json")

    private fun json(request: Request, provider: SubtitleProvider): JSONObject =
        client.newCall(request).execute().use {
            check(it.isSuccessful) {
                when (it.code) {
                    401, 403 -> provider.label + " rejected the API credential or download request."
                    406, 429 -> provider.label + " download quota or rate limit reached."
                    else -> provider.label + " returned HTTP " + it.code + "."
                }
            }
            val body = it.body ?: error("Empty subtitle provider response.")
            JSONObject(body.byteStream().use(InputStream::readSubtitleBytes).toString(Charsets.UTF_8))
        }

    private fun unpackSingle(bytes: ByteArray): Pair<String, ByteArray> {
        val matches = mutableListOf<Pair<String, ByteArray>>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            repeat(12) {
                val entry = zip.nextEntry ?: return@use
                val format = subtitleExtension(entry.name)
                if (!entry.isDirectory && format != null) {
                    check(matches.isEmpty()) { "This archive contains multiple subtitle tracks. Choose a single-file result." }
                    matches.add(format to zip.readSubtitleBytes())
                } else if (!entry.isDirectory) {
                    zip.readSubtitleBytes()
                }
                zip.closeEntry()
            }
            error("This subtitle archive contains too many files.")
        }
        return matches.singleOrNull() ?: error("This archive contains no supported text subtitle.")
    }
}

private fun subtitleExtension(name: String): String? =
    name.substringAfterLast('.', "").lowercase(Locale.ROOT).takeIf { it in setOf("srt", "vtt", "ssa", "ass") }

private fun JSONArray?.objects(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

private fun InputStream.readSubtitleBytes(): ByteArray {
    val output = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = read(buffer)
        if (count == -1) break
        check(output.size() + count <= 2 * 1024 * 1024) { "Subtitle response exceeds 2 MiB." }
        output.write(buffer, 0, count)
    }
    return output.toByteArray()
}

internal fun openSubtitlesMovieHash(file: File): String? = runCatching {
    RandomAccessFile(file, "r").use { reader ->
        val size = reader.length()
        val chunk = ByteArray(65_536)
        if (size < chunk.size * 2L) return null
        var hash = size
        for (offset in listOf(0L, size - chunk.size)) {
            reader.seek(offset)
            reader.readFully(chunk)
            val bytes = ByteBuffer.wrap(chunk).order(ByteOrder.LITTLE_ENDIAN)
            while (bytes.hasRemaining()) hash += bytes.long
        }
        java.lang.Long.toHexString(hash).padStart(16, '0')
    }
}.getOrNull()
