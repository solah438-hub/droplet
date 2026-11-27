package com.eclipsevault.droplet

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.eclipsevault.droplet.core.AppIdentity
import com.eclipsevault.droplet.core.Formatters
import com.eclipsevault.droplet.core.tmdb.TmdbClient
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
