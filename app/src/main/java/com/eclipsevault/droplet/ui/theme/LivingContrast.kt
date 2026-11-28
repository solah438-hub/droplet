package com.eclipsevault.droplet.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp

internal const val BODY_CONTRAST = 4.5f

internal fun livingWallpaperShade(dark: Boolean, highContrast: Boolean, shading: Float): Float {
    val minimum = if (highContrast) .95f else if (dark) .87f else .88f
    return minimum + shading.coerceIn(0f, 1f) * (1f - minimum)
}

internal fun livingSurfaceOpacity(surface: LivingSurface, highContrast: Boolean): Float =
    if (highContrast) 1f else when (surface) {
        LivingSurface.SOLID -> 1f
        LivingSurface.SOFT -> .97f
        LivingSurface.GLASS -> .92f
    }

internal fun livingBackdrops(background: Color, dark: Boolean, highContrast: Boolean): List<Color> {
    val visible = 1f - livingWallpaperShade(dark, highContrast, 0f)
    return listOf(background, Color.White.copy(alpha = visible).compositeOver(background),
        Color.Black.copy(alpha = visible).compositeOver(background))
}

internal fun neutralTextSurfaces(scheme: ColorScheme, dark: Boolean, highContrast: Boolean): List<Color> {
    val backdrops = livingBackdrops(scheme.background, dark, highContrast)
    val neutral = listOf(scheme.surface, scheme.surfaceDim, scheme.surfaceBright, scheme.surfaceContainerLowest,
        scheme.surfaceContainerLow, scheme.surfaceContainer, scheme.surfaceContainerHigh, scheme.surfaceContainerHighest,
        scheme.surfaceVariant)
    val opacity = livingSurfaceOpacity(LivingSurface.GLASS, highContrast)
    return backdrops + neutral + neutral.flatMap { base ->
        backdrops.map { backdrop -> base.copy(alpha = opacity).compositeOver(backdrop) }
    }
}

internal fun readableForeground(requested: Color, backgrounds: List<Color>, goal: Float = BODY_CONTRAST): Color {
    fun floor(value: Color): Float = backgrounds.minOf { contrast(value, it) }
    if (floor(requested) >= goal) return requested
    val darkest = Color(0xFF04080D)
    val lightest = Color.White
    val end = if (floor(darkest) >= floor(lightest)) darkest else lightest
    if (floor(end) < goal) return end
    var low = 0f
    var high = 1f
    repeat(13) {
        val next = (low + high) / 2f
        if (floor(lerp(requested, end, next)) >= goal) high = next else low = next
    }
    return lerp(requested, end, high)
}

internal fun livingSemanticColors(base: DropletSemanticColors, scheme: ColorScheme, highContrast: Boolean): DropletSemanticColors {
    val surfaces = neutralTextSurfaces(scheme, base.isDark, highContrast)
    fun status(text: Color, tint: Color): Color = readableForeground(text, surfaces + surfaces.map {
        tint.copy(alpha = .22f).compositeOver(it)
    }, if (highContrast) 7f else 4.6f)
    return base.copy(
        downloadingOnContainer = status(base.downloadingOnContainer, base.downloading),
        seedingOnContainer = status(base.seedingOnContainer, base.seeding),
        pausedOnContainer = status(base.pausedOnContainer, base.paused),
        checkingOnContainer = status(base.checkingOnContainer, base.checking),
        errorOnContainer = status(base.errorOnContainer, base.error),
        queuedOnContainer = status(base.queuedOnContainer, base.queued)
    )
}

internal fun maximumArtworkAlpha(pigment: Color, backgrounds: List<Color>, foregrounds: List<Color>, strength: Float): Float {
    fun safe(alpha: Float) = backgrounds.all { background ->
        val painted = pigment.copy(alpha = alpha).compositeOver(background)
        foregrounds.all { foreground -> contrast(foreground, painted) >= minOf(BODY_CONTRAST, contrast(foreground, background)) }
    }
    if (safe(strength)) return strength
    var low = 0f
    var high = strength
    repeat(8) {
        val mid = (high + low) / 2
        if (safe(mid)) low = mid else high = mid
    }
    return low
}
