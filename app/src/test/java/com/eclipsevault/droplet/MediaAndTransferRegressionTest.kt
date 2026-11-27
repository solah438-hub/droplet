package com.eclipsevault.droplet

import com.eclipsevault.droplet.core.stream.openSubtitlesMovieHash
import com.eclipsevault.droplet.core.tmdb.TmdbClient
import com.eclipsevault.droplet.core.tmdb.TmdbLookupState
import com.eclipsevault.droplet.core.torrent.SwarmPieceKey
import com.eclipsevault.droplet.core.torrent.SwarmPieceSlice
import com.eclipsevault.droplet.core.torrent.readVerifiedSwarmPiece
import com.eclipsevault.droplet.data.settings.DropletSettings
import com.eclipsevault.droplet.data.settings.effectiveTransferSettings
import com.eclipsevault.droplet.data.settings.speedWindowContains
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.RandomAccessFile
import java.util.Calendar

class MediaAndTransferRegressionTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun tmdbSendsBearerAndPrefersAnExactMatch() = runBlocking {
        val seen = mutableListOf<String>()
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("Bearer test.read.token", request.header("Authorization"))
            assertNull(request.url.queryParameter("api_key"))
            val path = request.url.encodedPath
            seen.add(path)
            val body = if (path == "/3/search/multi") """
                {"results":[{"id":21,"media_type":"movie","title":"Title Two","popularity":6000},
                {"id":42,"media_type":"movie","title":"Title","popularity":20}]}
            """.trimIndent() else """
                {"id":42,"title":"Title","poster_path":"/movie.jpg","overview":"Synopsis",
                "genres":null,"credits":{"cast":[{"name":"Cast Member","character":null}]}}
            """.trimIndent()
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200)
                .message("OK").body(body.toResponseBody("application/json".toMediaType())).build()
        }.build()
        val client = TmdbClient(http)
        client.setCustomApiKey(" Bearer test.read.token ")
        val match = client.searchAndFetchDetails("Title") as TmdbLookupState.Found
        assertEquals(42, match.media.id)
        assertEquals("https://image.tmdb.org/t/p/w500/movie.jpg", match.media.posterUrl)
        val more = client.fetchFullMediaDetails(match.media.id, match.media.mediaType).getOrThrow()
        assertEquals("Cast Member", more.cast.single().name)
        assertEquals(listOf("/3/search/multi", "/3/movie/42", "/3/movie/42"), seen)
    }

    @Test fun tmdbV3UsesQueryKeyAndSurfacesRejectedCredential() = runBlocking {
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("abc-legacy", request.url.queryParameter("api_key"))
            assertNull(request.header("Authorization"))
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(401)
                .message("Unauthorized").body("{}".toResponseBody()).build()
        }.build()
        val failure = TmdbClient(http).testCredential(" \"abc-legacy\" ").exceptionOrNull()
        assertTrue(failure?.message.orEmpty().contains("rejected the credential"))
    }

    @Test fun overnightSpeedWindowKeepsStricterGlobalCaps() {
        assertFalse(speedWindowContains(20 * 60, 22 * 60, 7 * 60))
        assertTrue(speedWindowContains(0, 22 * 60, 7 * 60))
        assertFalse(speedWindowContains(7 * 60, 22 * 60, 7 * 60))
        val now = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 0)
        }.timeInMillis
        val result = DropletSettings(maxUploadSpeedKiB = 20, speedScheduleEnabled = true).effectiveTransferSettings(now)
        assertEquals(1024, result.maxDownloadSpeedKiB)
        assertEquals(20, result.maxUploadSpeedKiB)
        assertFalse(result.onlineSubtitlesEnabled)
        assertFalse(result.directDownloadsEnabled)
    }

    @Test fun swarmReuseRejectsChangedDataAndOutOfRootFiles() {
        val root = temp.newFolder("swarm").canonicalFile
        val file = java.io.File(root, "a.bin")
        file.writeText("xabc")
        val key = SwarmPieceKey("a9993e364706816aba3e25717850c26c9cd0d89d", 3)
        assertArrayEquals("abc".toByteArray(), readVerifiedSwarmPiece(root, key, listOf(SwarmPieceSlice("a.bin", 1, 3))))
        assertNull(readVerifiedSwarmPiece(root, key, listOf(SwarmPieceSlice("a.bin", 0, 3))))
        temp.newFile("outside").writeText("abc")
        assertNull(readVerifiedSwarmPiece(root, key, listOf(SwarmPieceSlice("../outside", 0, 3))))
    }

    @Test fun subtitleFingerprintUsesStartEndAndFileLength() {
        val file = temp.newFile("clip.mp4")
        RandomAccessFile(file, "rw").use { it.setLength(131_073) }
        assertEquals("0000000000020001", openSubtitlesMovieHash(file))
        RandomAccessFile(file, "rw").use {
            it.writeByte(1)
            it.seek(131_072)
            it.writeByte(1)
        }
        assertEquals("0100000000020002", openSubtitlesMovieHash(file))
    }
}
