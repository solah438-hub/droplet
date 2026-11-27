package com.eclipsevault.droplet

import com.eclipsevault.droplet.ui.theme.*
import org.junit.Assert.*
import org.junit.Test

class LivingThemeTest {
    @Test fun newInstallationStartsWithLivingThemeAndArtworkOff() {
        val defaults = LivingAppearance.decode("")
        assertFalse(defaults.enabled)
        assertEquals(LivingWallpaper.STATIC, defaults.wallpaper)
        assertEquals(LivingArtwork.OFF, defaults.cards)
        assertFalse(defaults.surfaceCanMove())
        assertFalse(defaults.wallpaperCanMove())
    }

    @Test fun validatesSceneOverridesAndRetainsIndependentArtworkPreferences() {
        val original = LivingAppearance(enabled = true, sceneId = "moonrise", paletteId = "missing",
            wallpaper = LivingWallpaper.LIVE, cards = LivingArtwork.STATIC, panels = LivingArtwork.LIVE,
            overrides = mapOf("moonrise" to LivingMotion(speed = 9f, frequency = -1f), "missing" to LivingMotion()))
        val restored = LivingAppearance.decode(LivingAppearance.encode(original))
        assertEquals(LivingScene.MOONRISE, restored.scene)
        assertEquals(LivingScene.LAGOON, restored.palette)
        assertEquals(1.8f, restored.sceneMotion.speed, .001f)
        assertEquals(0f, restored.sceneMotion.frequency, .001f)
        assertEquals(setOf("moonrise"), restored.overrides.keys)
        assertTrue(restored.wallpaperCanMove())
        assertTrue(restored.surfaceCanMove())
        assertFalse(restored.copy(shading = 1f).wallpaperCanMove())
        assertTrue(restored.copy(shading = 1f).surfaceCanMove())
        assertFalse(restored.copy(noMotion = true).surfaceCanMove())
    }

    @Test fun promptsOnlyForAnUnconfirmedFirstInstallation() {
        assertTrue(needsInitialDetailChoice(100, 100, false))
        assertFalse(needsInitialDetailChoice(100, 100, true))
        assertFalse(needsInitialDetailChoice(100, 200, false))
        assertFalse(needsInitialDetailChoice(0, 0, false))
    }
}
