package com.eclipsevault.droplet

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import com.eclipsevault.droplet.core.search.SearchResultUi
import com.eclipsevault.droplet.core.search.TorrentSearchSource
import com.eclipsevault.droplet.ui.screens.TorrentSearchScreen
import com.eclipsevault.droplet.ui.theme.DropletTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h800dp")
class TorrentSearchLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test fun shortAndLongTitlesUseTheSameCardWidth() {
        showSearch()

        val long = compose.onNodeWithTag("torrent_search_result_long").getUnclippedBoundsInRoot()
        val short = compose.onNodeWithTag("torrent_search_result_short").getUnclippedBoundsInRoot()
        assertEquals(long.left, short.left)
        assertEquals(long.right, short.right)

        compose.onNodeWithText("Minimum size (MiB)").assertDoesNotExist()
        compose.onNodeWithText("Filters").performClick()
        compose.onNodeWithText("Minimum size (MiB)").assertIsDisplayed()
        compose.onNodeWithText("Sort by").assertIsDisplayed()
    }

    @Test fun largeTextStacksActionsInsideTheCardAndKeepsBothUsable() {
        val actions = mutableListOf<Boolean>()
        showSearch(fontScale = 1.8f) { _, inspect -> actions.add(inspect) }

        compose.onNodeWithContentDescription("Search").assertIsDisplayed()
        val card = compose.onNodeWithTag("torrent_search_result_long").getUnclippedBoundsInRoot()
        val download = compose.onAllNodesWithText("Download")[0]
        val inspect = compose.onAllNodesWithText("Inspect Files")[0]
        val downloadBounds = download.getUnclippedBoundsInRoot()
        val inspectBounds = inspect.getUnclippedBoundsInRoot()
        assertTrue(inspectBounds.top >= downloadBounds.bottom)
        assertTrue(downloadBounds.right <= card.right && inspectBounds.right <= card.right)
        download.assertIsDisplayed().performClick()
        inspect.assertIsDisplayed().performClick()
        assertEquals(listOf(false, true), actions)
    }

    @Test fun sendToPcInvokesOnlyTheRemoteAction() {
        val remote = mutableListOf<String>()
        var localActions = 0
        showSearch(onSendToPc = { remote.add(it.id) }, onAddResult = { _, _ -> localActions++ })
        compose.onAllNodesWithText("Send to PC")[0].assertIsDisplayed().performClick()
        assertEquals(listOf("long"), remote)
        assertEquals(0, localActions)
    }

    private fun showSearch(
        fontScale: Float = 1f,
        onSendToPc: ((SearchResultUi) -> Unit)? = null,
        onAddResult: (SearchResultUi, Boolean) -> Unit = { _, _ -> }
    ) {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                DropletTheme {
                    TorrentSearchScreen(
                        results = listOf(
                            result("long", "An open source Linux distribution for testing on several architectures", 10),
                            result("short", "Linux ISO", 5)
                        ),
                        initialQuery = "Linux",
                        isSearching = false,
                        errorMessage = null,
                        selectedSource = TorrentSearchSource.ALL,
                        unavailableSources = emptyList(),
                        onSourceChange = {},
                        onSearch = {},
                        onAddResult = onAddResult,
                        onSendToPc = onSendToPc,
                        onBack = {}
                    )
                }
            }
        }
    }

    private fun result(id: String, title: String, seeders: Int) = SearchResultUi(
        id = id,
        title = title,
        downloadUrl = "",
        isMagnet = true,
        sizeBytes = 1_048_576L,
        seeders = seeders,
        leechers = 0,
        source = "Bitsearch"
    )
}
