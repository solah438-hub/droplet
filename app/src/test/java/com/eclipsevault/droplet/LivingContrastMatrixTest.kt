package com.eclipsevault.droplet

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.eclipsevault.droplet.ui.theme.*
import org.junit.Assert.assertTrue
import org.junit.Test

class LivingContrastMatrixTest {
    @Test fun textRolesPassAcrossAllPalettesScenesModesAndSurfaceFinishes() {
        for (palette in LivingScene.entries) for (scene in LivingScene.entries)
            for (mode in listOf(AppThemeMode.LIGHT, AppThemeMode.DARK, AppThemeMode.BLACK))
                for (finish in LivingSurface.entries) for (high in listOf(false, true)) {
                    val dark = mode != AppThemeMode.LIGHT
                    val setup = LivingAppearance(enabled = true, paletteId = palette.id, sceneId = scene.id,
                        surface = finish, highContrast = high, artworkStrength = 1f, shading = 0f)
                    val scheme = livingColorScheme(if (dark) darkColorScheme() else lightColorScheme(), setup, dark, mode == AppThemeMode.BLACK)
                    val key = listOf(palette, scene, mode, finish, high).joinToString()
                    val backgrounds = neutralTextSurfaces(scheme, dark, high)
                    val text = listOf(scheme.onSurface, scheme.onSurfaceVariant, scheme.onBackground, scheme.primary,
                        scheme.secondary, scheme.tertiary, scheme.error)
                    val pairs = listOf(scheme.onPrimary to scheme.primary, scheme.onSecondary to scheme.secondary,
                        scheme.onTertiary to scheme.tertiary, scheme.onError to scheme.error,
                        scheme.onPrimaryContainer to scheme.primaryContainer, scheme.onSecondaryContainer to scheme.secondaryContainer,
                        scheme.onTertiaryContainer to scheme.tertiaryContainer, scheme.onErrorContainer to scheme.errorContainer,
                        scheme.inverseOnSurface to scheme.inverseSurface, scheme.inversePrimary to scheme.inverseSurface)
                    fun assertContrast(fg: Color, bg: Color) {
                        val measured = contrast(fg, bg)
                        assertTrue(key + " ratio " + measured + " for " + fg + " over " + bg, measured >= BODY_CONTRAST)
                    }
                    pairs.forEach { (foreground, background) -> assertContrast(foreground, background) }
                    val alpha = maximumArtworkAlpha(palette.primary, backgrounds, text, .12f)
                    backgrounds.forEach { color ->
                        text.forEach { fg ->
                            assertContrast(fg, color)
                            assertContrast(fg, palette.primary.copy(alpha = alpha).compositeOver(color))
                        }
                    }
                }
    }

    @Test fun mediaScrimKeepsLightLabelReadableOverWhiteArtwork() {
        val brightest = Color(0xD4060B12).compositeOver(Color.White)
        assertTrue(contrast(Color(0xFFDFE7F2), brightest) >= BODY_CONTRAST)
    }
}
