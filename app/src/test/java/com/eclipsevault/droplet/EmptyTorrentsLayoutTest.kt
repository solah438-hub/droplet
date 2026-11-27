package com.eclipsevault.droplet

import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.eclipsevault.droplet.ui.screens.EmptyTorrentsState
import com.eclipsevault.droplet.ui.theme.DropletTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EmptyTorrentsLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun actionsAreVisibleAndClickableInAShortQueueViewport() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        var added = 0
        var opened = 0
        compose.setContent {
            DropletTheme {
                EmptyTorrentsState(
                    showArtwork = true,
                    onAddTorrent = { added++ },
                    onOpenTorrent = { opened++ },
                    includeFooterSpacer = true,
                    modifier = Modifier.size(width = 320.dp, height = 180.dp)
                )
            }
        }
        compose.onNodeWithTag("empty_add_magnet_btn").assertIsDisplayed().performClick()
        compose.onNodeWithTag("empty_open_torrent_btn").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(1, added)
            assertEquals(1, opened)
        }
    }

    @Test
    fun filteredResultsDoNotShowEmptyQueueArtwork() {
        compose.setContent {
            DropletTheme {
                EmptyTorrentsState(
                    showArtwork = false,
                    onAddTorrent = {},
                    onOpenTorrent = {},
                    includeFooterSpacer = false
                )
            }
        }
        compose.onNodeWithTag("empty_queue_art").assertDoesNotExist()
        compose.onNodeWithTag("empty_add_magnet_btn").assertIsDisplayed()
    }
}
