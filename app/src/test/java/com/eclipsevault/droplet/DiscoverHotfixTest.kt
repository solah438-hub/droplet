package com.eclipsevault.droplet

import android.content.Context
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.eclipsevault.droplet.core.tmdb.TmdbVideoUi
import com.eclipsevault.droplet.ui.navigation.rememberSectionScroll
import com.eclipsevault.droplet.ui.screens.discoverTrailerDocument
import com.eclipsevault.droplet.ui.screens.discoverTrailerKey
import com.eclipsevault.droplet.ui.screens.DiscoverTrailerActivity
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DiscoverHotfixTest {
    @get:Rule val compose = createComposeRule()

    @Test fun scrollSurvivesChildNavigationAndResetsForNewSectionEntry() {
        val owner = mutableStateOf<String?>("section-1")
        val showList = mutableStateOf(true)
        lateinit var state: LazyListState
        compose.setContent {
            val section = rememberSectionScroll(owner.value)
            SideEffect { state = section }
            if (showList.value) {
                LazyColumn(Modifier.height(240.dp), state = section) {
                    items(30) { Text("Row $it", Modifier.height(48.dp)) }
                }
            } else {
                Text("A child page")
            }
        }
        compose.runOnIdle { state.requestScrollToItem(8, 7) }
        compose.runOnIdle {
            assertEquals(8, state.firstVisibleItemIndex)
            showList.value = false
        }
        compose.runOnIdle { showList.value = true }
        compose.runOnIdle {
            assertEquals(8, state.firstVisibleItemIndex)
            assertEquals(7, state.firstVisibleItemScrollOffset)
            owner.value = null
            showList.value = false
        }
        compose.runOnIdle {
            owner.value = "section-2"
            showList.value = true
        }
        compose.runOnIdle { assertEquals(0, state.firstVisibleItemIndex) }
    }

    @Test fun trailerSelectsAValidOfficialEmbedWithControlsAndFullscreen() {
        val videos = listOf(
            TmdbVideoUi("Invalid", "YouTube", "Trailer", "invalid", true),
            TmdbVideoUi("Teaser", "YouTube", "Teaser", "abcdefghijk", true),
            TmdbVideoUi("Fan trailer", "YouTube", "Trailer", "lmnopqrstuv", false),
            TmdbVideoUi("Official trailer", "YouTube", "Trailer", "M7lc1UVf-VE", true)
        )
        val key = requireNotNull(discoverTrailerKey(videos))
        assertEquals("M7lc1UVf-VE", key)
        val document = discoverTrailerDocument(key, "https://com.eclipsevault.droplet")
        assertTrue(document.contains("/embed/M7lc1UVf-VE"))
        assertTrue(document.contains("playsinline=1"))
        assertTrue(document.contains("strict-origin-when-cross-origin"))
        assertTrue(document.contains("controls=1"))
        assertTrue(document.contains("allowfullscreen"))
        assertThrows(IllegalArgumentException::class.java) {
            discoverTrailerDocument("foo<script>", "https://com.eclipsevault.droplet")
        }
    }

    @Test fun trailerUsesAnUnforcedNativeWebViewAndHostsFullscreenVideo() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = DiscoverTrailerActivity.intent(context, "M7lc1UVf-VE", "Trailer", Color.BLACK, Color.WHITE)
        val controller = Robolectric.buildActivity(DiscoverTrailerActivity::class.java, intent).setup()
        try {
            val activity = controller.get()
            val player = activity.findViewById<ViewGroup>(android.R.id.content)
                .findViewWithTag<WebView>(DiscoverTrailerActivity.WEB_VIEW_TAG)
            assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, player.layoutParams.width)
            assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, player.layoutParams.height)
            assertEquals(View.LAYER_TYPE_NONE, player.layerType)
            val fullscreen = View(activity)
            var hidden = false
            val chrome = requireNotNull(player.webChromeClient)
            chrome.onShowCustomView(fullscreen) { hidden = true }
            assertNotNull(fullscreen.parent)
            chrome.onHideCustomView()
            assertNull(fullscreen.parent)
            assertTrue(hidden)
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
