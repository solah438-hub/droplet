package com.eclipsevault.droplet

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.eclipsevault.droplet.core.tmdb.TmdbClient
import com.eclipsevault.droplet.data.settings.DropletSettings
import com.eclipsevault.droplet.ui.components.FloatingPillNavBar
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
                FloatingPillNavBar(
                    isTorrentsSelected = true,
                    isSettingsSelected = false,
                    activeDownloadCount = 0,
                    isSearchSelected = false,
                    exploreLabel = shortcut.value,
                    exploreIcon = Icons.Default.Apps,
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

        compose.runOnIdle { shortcut.value = "App shortcut" }
        compose.onNodeWithText("Discover").assertDoesNotExist()
        compose.onNodeWithText("App shortcut").assertIsDisplayed()
        compose.onNodeWithTag("nav_custom_app").performClick()
        compose.runOnIdle { assertEquals(1, opens) }
    }
}
