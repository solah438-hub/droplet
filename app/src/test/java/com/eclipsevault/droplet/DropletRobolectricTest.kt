package com.eclipsevault.droplet

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.eclipsevault.droplet.core.AppIdentity
import com.eclipsevault.droplet.core.Formatters
import com.eclipsevault.droplet.core.tmdb.TmdbClient
import com.eclipsevault.droplet.data.settings.SettingsRepository
import kotlinx.coroutines.flow.first
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DropletRobolectricTest {

    @Test
    fun mediaCredentialsSurviveRecreatingSettingsAndUnrelatedWrites() = kotlinx.coroutines.runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = SettingsRepository(context)
        store.update {
            it[SettingsRepository.KEY_TMDB_API_KEY] = "fixture-tmdb"
            it[SettingsRepository.KEY_OPEN_SUBTITLES_KEY] = "fixture-open"
            it[SettingsRepository.KEY_SUBDL_KEY] = "fixture-subdl"
        }
        val reopened = SettingsRepository(context)
        reopened.update { it[SettingsRepository.KEY_COMPACT_LIST] = true }
        val settings = reopened.settingsFlow.first()
        assertEquals("fixture-tmdb", settings.tmdbApiKey)
        assertEquals("fixture-open", settings.openSubtitlesKey)
        assertEquals("fixture-subdl", settings.subDlKey)
    }

    @Test
    fun publicTorrentResultsAcceptOnlyValidatedMagnets() {
        val hash = "abcdef0123456789abcdef0123456789abcdef01"
        val knaben = org.json.JSONObject("""{"hits":[
          {"title":"Debian","hash":"$hash","bytes":1234,"seeders":42,"peers":5,
           "magnetUrl":"magnet:?xt=urn:btih:$hash&tr=udp%3A%2F%2Ftracker.example.org%3A6969&ws=https://example.org/file"},
          {"title":"Malformed","hash":"not-a-hash"}
        ]}""")
        val torrent = com.eclipsevault.droplet.core.search.parsePublicResults(knaben,
            com.eclipsevault.droplet.core.search.TorrentSearchSource.KNABEN).single()
        assertEquals(hash, torrent.id)
        assertEquals(42, torrent.seeders)
        assertEquals(1234L, torrent.sizeBytes)
        assertTrue(torrent.downloadUrl.contains("&tr="))
        assertTrue(!torrent.downloadUrl.contains("&ws="))
        val bitsearch = org.json.JSONObject("""{"results":[{"title":"Debian","infohash":"$hash","size":1234}]}""")
        val other = com.eclipsevault.droplet.core.search.parsePublicResults(bitsearch,
            com.eclipsevault.droplet.core.search.TorrentSearchSource.BITSEARCH).single()
        assertEquals(hash, other.id)
        assertEquals("magnet:?xt=urn:btih:$hash", other.downloadUrl)
    }

    @Test
    fun discoverCatalogUsesApplicationAuthenticationForTvShelves() = kotlinx.coroutines.runBlocking {
        val http = okhttp3.OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            assertEquals("/3/discover/tv", req.url.encodedPath)
            assertEquals("PK", req.url.queryParameter("with_origin_country"))
            assertEquals("18", req.url.queryParameter("with_genres"))
            assertEquals("Bearer example.read.token", req.header("Authorization"))
            val body = """{"total_pages":2,"results":[{"id":7,"name":"Drama","poster_path":"/poster.jpg"},
              {"id":9,"name":"Excluded","adult":true}]}"""
            okhttp3.Response.Builder().request(req).protocol(okhttp3.Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody()).build()
        }.build()
        val client = TmdbClient(http).apply { setCustomApiKey("example.read.token") }
        val catalog = com.eclipsevault.droplet.core.tmdb.DiscoverCatalog(client)
        val result = catalog.page("pk", 1, emptyList(), emptyList())
        assertTrue(result.hasMore)
        assertEquals("tv:7", result.titles.single().key)
        assertEquals("https://image.tmdb.org/t/p/w342/poster.jpg", result.titles.single().poster)
    }


    @Test
    fun `verify app name and identity`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Droplet", context.getString(R.string.app_name))
        assertEquals("Ahmed Solah", AppIdentity.CREATOR_NAME)
        val currentRelease = AppIdentity.releaseHistory.single { it.isCurrent }
        assertEquals(currentRelease.codename, AppIdentity.VERSION_CODENAME)
        assertEquals(currentRelease.codename, context.getString(R.string.version_codename))
        assertEquals(currentRelease.versionName, AppIdentity.VERSION_NAME)
        assertEquals(currentRelease.versionCode, AppIdentity.VERSION_CODE)
        assertTrue(AppIdentity.releaseHistory.size >= 8)
    }

    @Test
    fun `normalize magnet and infohash inputs`() {
        val hexHash = "0123456789abcdef0123456789abcdef01234567"
        assertEquals(
            "magnet:?xt=urn:btih:$hexHash",
            Formatters.normalizeMagnetOrHash(hexHash)
        )
        assertEquals(
            "magnet:?xt=urn:btih:$hexHash&dn=test",
            Formatters.normalizeMagnetOrHash("magnet:?xt=urn:btih:$hexHash&dn=test")
        )
        assertNull(Formatters.normalizeMagnetOrHash("not-a-valid-hash"))
    }

    @Test
    fun `parse media query from torrent name`() {
        val (title, year) = TmdbClient.parseMediaQueryFromTorrentName("Interstellar.2014.1080p.BluRay.x264")
        assertEquals("Interstellar", title)
        assertEquals(2014, year)
    }
}
