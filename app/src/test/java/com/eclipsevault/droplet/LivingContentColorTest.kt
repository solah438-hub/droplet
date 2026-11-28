package com.eclipsevault.droplet

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.eclipsevault.droplet.ui.screens.OneUiSectionCard
import com.eclipsevault.droplet.ui.theme.AppThemeMode
import com.eclipsevault.droplet.ui.theme.DropletTheme
import com.eclipsevault.droplet.ui.theme.LivingAppearance
import com.eclipsevault.droplet.ui.theme.LivingScene
import com.eclipsevault.droplet.ui.theme.LivingSurface
import com.eclipsevault.droplet.ui.theme.LivingThemeHost
import com.eclipsevault.droplet.ui.theme.contrast
import com.eclipsevault.droplet.ui.theme.livingScreenColor
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LivingContentColorTest {
    @get:Rule val compose = createComposeRule()

    @Test fun inheritedTextUsesReadableForegroundOnTransparentScreensAndCards() {
        val palette = mutableStateOf(LivingScene.LAGOON)
        val mode = mutableStateOf(AppThemeMode.DARK)
        val captured = mutableMapOf<String, Pair<Color, Color>>()
        compose.setContent {
            val appearance = LivingAppearance(enabled = true, paletteId = palette.value.id, surface = LivingSurface.GLASS)
            DropletTheme(themeMode = mode.value, livingAppearance = appearance) {
                val scheme = MaterialTheme.colorScheme
                LivingThemeHost(appearance, wallpaperVisible = true) {
                    // Use Material's default foreground discovery for an unrecognized color.
                    Scaffold(containerColor = livingScreenColor()) {
                        Column {
                            Probe("Screen label", scheme.background, captured)
                            OneUiSectionCard { Probe("Settings title", scheme.surfaceContainerLowest, captured) }
                            Surface(color = scheme.surfaceContainer.copy(alpha = .92f)) {
                                Probe("Transfer rate", scheme.surfaceContainer, captured)
                            }
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("Screen label").assertIsDisplayed()
        for (theme in LivingScene.entries) for (appearance in listOf(AppThemeMode.LIGHT, AppThemeMode.DARK, AppThemeMode.BLACK)) {
            compose.runOnIdle { palette.value = theme; mode.value = appearance }
            compose.runOnIdle {
                for (label in listOf("Screen label", "Settings title", "Transfer rate")) {
                    val (foreground, background) = captured.getValue(label)
                    assertTrue("$theme $appearance $label", contrast(foreground, background) >= 4.5f)
                }
            }
        }
    }

    @Test fun customTranslucentDialogKeepsTheAppForeground() {
        val captured = mutableMapOf<String, Pair<Color, Color>>()
        compose.setContent {
            DropletTheme(themeMode = AppThemeMode.DARK, livingAppearance = LivingAppearance(enabled = true)) {
                val surface = MaterialTheme.colorScheme.surfaceContainerHigh
                AlertDialog(
                    onDismissRequest = {},
                    confirmButton = {},
                    containerColor = surface.copy(alpha = .92f),
                    text = {
                        Surface(color = surface.copy(alpha = .95f)) { Probe("Dialog label", surface, captured) }
                    }
                )
            }
        }
        compose.onNodeWithText("Dialog label").assertIsDisplayed()
        compose.runOnIdle {
            val (foreground, background) = captured.getValue("Dialog label")
            assertTrue(contrast(foreground, background) >= 4.5f)
        }
    }

    @Composable
    private fun Probe(label: String, background: Color, captured: MutableMap<String, Pair<Color, Color>>) {
        val foreground = LocalContentColor.current
        SideEffect { captured[label] = foreground to background }
        Text(label)
    }
}
