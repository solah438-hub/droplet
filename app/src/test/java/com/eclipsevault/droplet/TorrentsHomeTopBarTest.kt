package com.eclipsevault.droplet

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.eclipsevault.droplet.ui.screens.TorrentsHomeTopBar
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
@Config(sdk = [36], qualifiers = "w640dp-h800dp")
class TorrentsHomeTopBarTest {
    @get:Rule val compose = createComposeRule()

    private val rate = mutableLongStateOf(0)
    private var bandwidthOpens = 0

    @Test fun phoneKeepsTheTitleIntactAsBothRatesGrow() {
        showHeader(360.dp, fontScale = 1.5f)
        val pill = compose.onNodeWithTag("speed_throttle_pill")
        val initialPillTop = pill.getUnclippedBoundsInRoot().top

        compose.runOnIdle { rate.longValue = 133_089L }

        assertOneLineTitle()
        assertEquals(initialPillTop, pill.getUnclippedBoundsInRoot().top)
        assertTrue(pill.getUnclippedBoundsInRoot().top >= title().getUnclippedBoundsInRoot().bottom)
        compose.onNodeWithText("129.97 KiB/s", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("259.94 KiB/s", useUnmergedTree = true).assertIsDisplayed()
        pill.performClick()
        compose.runOnIdle { assertEquals(1, bandwidthOpens) }
    }

    @Test fun wideHeaderKeepsTheTitleAndSpeedsOnTheSameRow() {
        rate.longValue = 133_089L
        showHeader(600.dp, fontScale = 1f)

        assertOneLineTitle()
        val titleBounds = title().getUnclippedBoundsInRoot()
        val pillBounds = compose.onNodeWithTag("speed_throttle_pill").getUnclippedBoundsInRoot()
        assertTrue(titleBounds.right <= pillBounds.left)
        assertTrue(pillBounds.top < titleBounds.bottom)
    }

    private fun title() = compose.onNodeWithText("Droplet", useUnmergedTree = true)

    private fun assertOneLineTitle() {
        val layouts = mutableListOf<TextLayoutResult>()
        title().performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(1, layouts.single().lineCount)
        assertFalse(layouts.single().isLineEllipsized(0))
    }

    private fun showHeader(width: Dp, fontScale: Float) {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                DropletTheme {
                    Box(Modifier.width(width)) {
                        TorrentsHomeTopBar(
                            downloadRate = rate.longValue,
                            uploadRate = rate.longValue * 2,
                            isThrottled = false,
                            onOpenBandwidth = { bandwidthOpens++ }
                        ) {
                            repeat(3) {
                                IconButton(onClick = {}) { Icon(Icons.Default.MoreVert, contentDescription = null) }
                            }
                        }
                    }
                }
            }
        }
    }
}
