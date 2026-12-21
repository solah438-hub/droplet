package com.eclipsevault.droplet

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.eclipsevault.droplet.core.tmdb.TmdbClient
import com.eclipsevault.droplet.data.settings.DropletSettings
import com.eclipsevault.droplet.ui.components.FloatingPillBar
import com.eclipsevault.droplet.ui.icons.DropletIcons
import com.eclipsevault.droplet.ui.theme.DropletTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DiscoverAccessTest {
    @get:Rule val compose = createComposeRule()

    @Test fun selectionIndicatorTravelsBetweenTabs() {
        val selected = mutableStateOf(0)
        compose.setContent {
            DropletTheme {
                FloatingPillBar(
                    isTorrentsSelected = selected.value == 0,
                    isSettingsSelected = selected.value == 2,
                    hasActiveDownloads = false,
                    isSearchSelected = selected.value == 1,
                    exploreLabel = "Discover",
                    exploreIcon = DropletIcons.Apps,
                    onSelectTorrents = { selected.value = 0 },
                    onCustomAppClick = { selected.value = 1 },
                    onCustomAppLongClick = {},
                    onSelectSettings = { selected.value = 2 }
                )
            }
        }

        val indicator = compose.onNodeWithTag("nav_indicator")
        val highlight = indicator.fetchSemanticsNode().boundsInRoot
        val tab = compose.onNodeWithTag("nav_torrents").fetchSemanticsNode().boundsInRoot
        assertTrue("The highlight fills its tab", highlight.width > tab.width * .85f)
        val start = highlight.left
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("nav_settings").performClick()
        compose.mainClock.advanceTimeBy(144)
        val during = indicator.fetchSemanticsNode().boundsInRoot.left
        compose.mainClock.advanceTimeBy(400)
        val end = indicator.fetchSemanticsNode().boundsInRoot.left
        assertTrue("The pill should move before reaching Settings", start < during && during < end)
        compose.onNodeWithTag("nav_settings").assertIsSelected()
        compose.onNodeWithTag("nav_custom_app").performClick()
        compose.mainClock.advanceTimeBy(144)
        val onReturn = indicator.fetchSemanticsNode().boundsInRoot.left
        compose.mainClock.advanceTimeBy(400)
        val middle = indicator.fetchSemanticsNode().boundsInRoot.left
        assertTrue("The same pill moves back to Discover", middle < onReturn && onReturn < end && start < middle)
        compose.onNodeWithTag("nav_custom_app").assertIsSelected()
        compose.onNodeWithTag("nav_settings").performClick()
        compose.mainClock.advanceTimeBy(96)
        compose.onNodeWithTag("nav_torrents").performClick()
        compose.mainClock.advanceTimeBy(450)
        assertEquals(start, indicator.fetchSemanticsNode().boundsInRoot.left, 1f)
        compose.onNodeWithTag("nav_torrents").assertIsSelected()
    }

    @Test fun freshSettingsRequireASavedTmdbCredential() {
        val client = TmdbClient()
        val defaults = DropletSettings()
        assertTrue(defaults.showDiscoverInNavigation)
        assertFalse(client.hasCustomCredential(defaults.tmdbApiKey))
        assertFalse(client.hasCustomCredential("  \"MY_TMDB_API_KEY\"  "))
        assertTrue(client.hasCustomCredential("  \"saved-key\"  "))
    }

    @Test fun hidingDiscoverLeavesOtherNavigationAndOptionalAppShortcutUsable() {
        val shortcut = mutableStateOf<String?>(null)
        var opens = 0
        compose.setContent {
            DropletTheme {
                FloatingPillBar(
                    isTorrentsSelected = true,
                    isSettingsSelected = false,
                    hasActiveDownloads = false,
                    isSearchSelected = false,
                    exploreLabel = shortcut.value,
                    exploreIcon = DropletIcons.Apps,
                    onSelectTorrents = {},
                    onCustomAppClick = { opens++ },
                    onCustomAppLongClick = {},
                    onSelectSettings = {}
                )
            }
        }
        compose.onNodeWithTag("nav_torrents").assertIsDisplayed()
        compose.onNodeWithTag("nav_settings").assertIsDisplayed()
        compose.onNodeWithTag("nav_custom_app").assertDoesNotExist()
        compose.onNodeWithTag("nav_indicator").assertIsDisplayed()

        compose.runOnIdle { shortcut.value = "App shortcut" }
        compose.onNodeWithText("Discover").assertDoesNotExist()
        compose.onNodeWithText("App shortcut").assertIsDisplayed()
        compose.onNodeWithTag("nav_custom_app").performClick()
        compose.runOnIdle { assertEquals(1, opens) }
    }
}
