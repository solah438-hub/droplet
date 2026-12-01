package com.eclipsevault.droplet.ui.theme

import androidx.compose.ui.graphics.Color
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class LivingScene(
    val id: String, val label: String, val primary: Color, val secondary: Color,
    val tertiary: Color, val night: Color, val day: Color
) {
    LAGOON("lagoon", "Lagoon", Color(0xFF40C3D4), Color(0xFF359B9C), Color(0xFFDDAD6D), Color(0xFF0B2337), Color(0xFFE3F6F4)),
    MOONRISE("moonrise", "Moonrise", Color(0xFF8FA6FF), Color(0xFF6B8FC0), Color(0xFFDBC6F1), Color(0xFF191B38), Color(0xFFEAEFFC)),
    EMBER("ember", "Ember Coast", Color(0xFFED9563), Color(0xFFC46E69), Color(0xFFE8BE65), Color(0xFF321F31), Color(0xFFFFEDE0)),
    DUSK("dusk", "Dusk", Color(0xFFF0ADC6), Color(0xFF8668BD), Color(0xFFF8CEAD), Color(0xFF261D37), Color(0xFFF9E9F2)),
    EMBER_BLOOM("ember-bloom", "Ember Bloom", Color(0xFFFAB780), Color(0xFFC45970), Color(0xFFFFDB9C), Color(0xFF321B2D), Color(0xFFFCE8E2)),
    POLAR_GLASS("polar-glass", "Polar Glass", Color(0xFF93E0FB), Color(0xFF5794C9), Color(0xFFCBDFEF), Color(0xFF10263A), Color(0xFFE6F4FB)),
    SOLAR_ECLIPSE("solar-eclipse", "Solar Eclipse", Color(0xFFE8BF85), Color(0xFF8177C3), Color(0xFFF7D8A9), Color(0xFF24213D), Color(0xFFF1EBF7));

    companion object {
        fun fromId(id: String): LivingScene = entries.firstOrNull { it.id == id } ?: LAGOON
    }
}

enum class LivingWallpaper(val label: String) { SOLID("Solid"), STATIC("Static scene"), LIVE("Living scene") }
enum class LivingArtwork(val label: String) { OFF("Off"), STATIC("Static"), LIVE("Animated") }
enum class LivingSurface(val label: String) { SOLID("Solid"), SOFT("Soft"), GLASS("Glass") }
enum class LivingRole { CARD, PANEL }
enum class LivingQuality(val label: String, val frames: Int) {
    BALANCED("Balanced · up to 30 fps", 30), HIGH("High · up to 60 fps", 60)
}

@Serializable
data class LivingMotion(
    val speed: Float = 1f,
    val intensity: Float = .55f,
    val frequency: Float = .40f,
    val currents: Boolean = true,
    val atmosphere: Boolean = true,
    val highlights: Boolean = true
) {
    fun validated() = copy(speed = speed.bounded(.35f, 1.8f, 1f), intensity = intensity.bounded(0f, 1f, .55f),
        frequency = frequency.bounded(0f, 1f, .4f))
}

@Serializable
data class LivingAppearance(
    val version: Int = 1,
    val enabled: Boolean = false,
    val sceneId: String = "lagoon",
    val paletteId: String = "lagoon",
    val wallpaper: LivingWallpaper = LivingWallpaper.STATIC,
    val quality: LivingQuality = LivingQuality.BALANCED,
    val motion: LivingMotion = LivingMotion(),
    val overrides: Map<String, LivingMotion> = emptyMap(),
    val noMotion: Boolean = false,
    val adaptive: Boolean = true,
    val travel: Float = .75f,
    val cards: LivingArtwork = LivingArtwork.OFF,
    val panels: LivingArtwork = LivingArtwork.OFF,
    val artworkStrength: Float = .45f,
    val brightness: Float = .55f,
    val shading: Float = .50f,
    val highContrast: Boolean = false,
    val surface: LivingSurface = LivingSurface.SOFT
) {
    val scene: LivingScene get() = LivingScene.fromId(sceneId)
    val palette: LivingScene get() = LivingScene.fromId(paletteId)
    val sceneMotion: LivingMotion get() = overrides[scene.id] ?: motion
    fun validated() = copy(sceneId = scene.id, paletteId = palette.id, motion = motion.validated(),
        overrides = overrides.filterKeys { key -> LivingScene.entries.any { it.id == key } }.mapValues { it.value.validated() },
        travel = travel.bounded(0f, 1f, .75f), artworkStrength = artworkStrength.bounded(0f, 1f, .45f),
        brightness = brightness.bounded(0f, 1f, .55f), shading = shading.bounded(0f, 1f, .50f))

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        fun freshInstall() = LivingAppearance(
            enabled = true, sceneId = LivingScene.DUSK.id, paletteId = LivingScene.DUSK.id,
            wallpaper = LivingWallpaper.LIVE, cards = LivingArtwork.LIVE, panels = LivingArtwork.LIVE
        )
        fun decode(raw: String): LivingAppearance = runCatching {
            json.decodeFromString<LivingAppearance>(raw).validated()
        }.getOrElse { LivingAppearance() }
        fun encode(value: LivingAppearance): String = json.encodeToString(value.validated())
    }
}

private fun Float.bounded(min: Float, max: Float, fallback: Float): Float =
    if (isFinite()) coerceIn(min, max) else fallback

internal fun LivingAppearance.wallpaperCanMove(): Boolean {
    val m = sceneMotion
    return enabled && !noMotion && wallpaper == LivingWallpaper.LIVE && shading < 1f &&
        m.intensity > 0 && ((travel > 0 && (m.currents || m.atmosphere)) || m.highlights)
}

internal fun LivingAppearance.surfaceCanMove(): Boolean =
    enabled && !noMotion && travel > 0f && artworkStrength > 0f && sceneMotion.intensity > 0f &&
        (cards == LivingArtwork.LIVE || panels == LivingArtwork.LIVE)

internal fun needsInitialDetailChoice(firstInstall: Long, lastUpdate: Long, confirmed: Boolean): Boolean =
    !confirmed && firstInstall > 0L && firstInstall == lastUpdate
