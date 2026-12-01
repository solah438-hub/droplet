package com.eclipsevault.droplet

import com.eclipsevault.droplet.core.torrent.TorrentState
import com.eclipsevault.droplet.ui.theme.*
import org.junit.Assert.*
import org.junit.Test

class LivingThemeTest {
    @Test fun torrentArtworkUsesDistinctTransferStatesAndStaticPoses() {
        val uploading = TorrentState.SEEDING
        assertEquals(TorrentArtwork.STOPPED, torrentArtwork(uploading, sessionRunning = false))
        assertEquals(TorrentArtwork.PAUSED, torrentArtwork(TorrentState.PAUSED, sessionRunning = false))
        assertEquals(TorrentArtwork.COMPLETED, torrentArtwork(TorrentState.FINISHED, sessionRunning = true))
        assertEquals(TorrentArtwork.DOWNLOADING, torrentArtwork(TorrentState.DOWNLOADING, sessionRunning = true))
        assertEquals(TorrentArtwork.SEEDING, torrentArtwork(uploading, sessionRunning = true))
        assertEquals(TorrentArtwork.PREPARING, torrentArtwork(TorrentState.CHECKING, sessionRunning = true))
        val still = listOf(TorrentArtwork.STOPPED, TorrentArtwork.PAUSED, TorrentArtwork.COMPLETED)
        assertEquals(still.size, still.map { it.frame(0f, 1f) }.distinct().size)
        still.forEach {
            assertFalse(it.moves)
            assertEquals(it.frame(0f, 1f), it.frame(8f, 1f))
        }
    }

    @Test fun activeArtworkIsSpeedSensitiveAndSweepsInDifferentDirections() {
        val download = TorrentArtwork.DOWNLOADING
        val seed = TorrentArtwork.SEEDING
        assertTrue(download.rate(1_000_000, 0) > download.rate(10_000, 0))
        assertTrue(download.rate(0, 1_000_000) > download.rate(0, 10_000))
        assertTrue(seed.rate(0, 1_000_000) > seed.rate(0, 10_000))
        assertEquals(seed.rate(0, 1_000_000), seed.rate(5_000_000, 1_000_000))
        assertTrue(download.rate(Long.MAX_VALUE, Long.MAX_VALUE) <= 2.61f)
        assertTrue(download.frame(1f, 1f).center.x < download.frame(0f, 1f).center.x)
        assertTrue(seed.frame(1f, 1f).center.y < seed.frame(0f, 1f).center.y)
        assertEquals(seed.frame(0f, 0f), seed.frame(1f, 0f))
    }

    @Test fun speedChangesDoNotRepositionTheArtworkBetweenFrames() {
        val phase = TorrentArtworkPhase()
        assertEquals(0f, phase.advance(1_500f, .25f))
        val before = phase.advance(1_500.04f, .25f)
        assertEquals(before, phase.advance(1_500.04f, 2.6f))
        val firstFasterFrame = phase.advance(1_500.08f, 2.6f)
        assertTrue(firstFasterFrame > before)
        assertTrue(firstFasterFrame - before < .05f)
        assertTrue(phase.advance(2_500f, 2.6f) - firstFasterFrame < .32f)
    }

    @Test fun missingLegacyAppearanceKeepsTheStandardTheme() {
        val defaults = LivingAppearance.decode("")
        assertFalse(defaults.enabled)
        assertEquals(LivingWallpaper.STATIC, defaults.wallpaper)
        assertEquals(LivingArtwork.OFF, defaults.cards)
        assertFalse(defaults.surfaceCanMove())
        assertFalse(defaults.wallpaperCanMove())
    }

    @Test fun freshInstallUsesAnimatedDuskAndEverySceneHasADistinctTrajectory() {
        val starter = LivingAppearance.freshInstall()
        assertEquals(LivingScene.DUSK, starter.scene)
        assertEquals(LivingScene.DUSK, starter.palette)
        assertTrue(starter.wallpaperCanMove())
        assertTrue(starter.surfaceCanMove())
        val paths = LivingScene.entries.map { scene ->
            val setup = starter.copy(sceneId = scene.id)
            (0..6).map { livingArtworkPosition(setup, it.toFloat()) }
        }
        assertEquals(LivingScene.entries.size, paths.distinct().size)
        assertTrue(paths.all { it.distinct().size > 1 })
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
