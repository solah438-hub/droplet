package com.eclipsevault.droplet

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.eclipsevault.droplet.core.tmdb.DiscoverTitle
import com.eclipsevault.droplet.ui.screens.DiscoverPoster
import com.eclipsevault.droplet.ui.theme.DropletTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DiscoverPosterLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test fun yearHasRoomInsideThePosterCornersAtLargerTextSize() {
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, 1.6f)) {
                DropletTheme {
                    DiscoverPoster(DiscoverTitle(1, "movie", "A longer film title", year = "2026"),
                        Modifier.width(105.dp).testTag("discover_poster")) {}
                }
            }
        }
        val year = compose.onNodeWithText("2026", useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val card = compose.onNodeWithTag("discover_poster").fetchSemanticsNode().boundsInRoot
        assertTrue(year.left > card.left)
        assertTrue(year.bottom < card.bottom)
        assertTrue(year.right < card.right)
    }
}
