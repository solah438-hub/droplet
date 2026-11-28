package com.eclipsevault.droplet.ui.theme

import android.content.Context
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.lerp
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

enum class AppThemeMode(val label: String) {
    SYSTEM("System default"),
    LIGHT("Light"),
    DARK("Dark"),
    BLACK("Pure Black (AMOLED)")
}

@Immutable
data class DropletSemanticColors(
    val isDark: Boolean,
    val downloading: Color,
    val downloadingOnContainer: Color,
    val seeding: Color,
    val seedingOnContainer: Color,
    val paused: Color,
    val pausedOnContainer: Color,
    val checking: Color,
    val checkingOnContainer: Color,
    val error: Color,
    val errorOnContainer: Color,
    val queued: Color,
    val queuedOnContainer: Color
)

private val LightSemanticColors = DropletSemanticColors(
    isDark = false,
    downloading = StatusDownloading,
    downloadingOnContainer = StatusDownloadingTextLight,
    seeding = StatusSeeding,
    seedingOnContainer = StatusSeedingTextLight,
    paused = StatusPaused,
    pausedOnContainer = StatusPausedTextLight,
    checking = StatusChecking,
    checkingOnContainer = StatusCheckingTextLight,
    error = StatusError,
    errorOnContainer = StatusErrorTextLight,
    queued = StatusQueued,
    queuedOnContainer = StatusQueuedTextLight
)

private val DarkSemanticColors = DropletSemanticColors(
    isDark = true,
    downloading = StatusDownloadingDark,
    downloadingOnContainer = StatusDownloadingDark,
    seeding = StatusSeedingDark,
    seedingOnContainer = StatusSeedingDark,
    paused = StatusPausedDark,
    pausedOnContainer = StatusPausedDark,
    checking = StatusCheckingDark,
    checkingOnContainer = StatusCheckingDark,
    error = StatusErrorDark,
    errorOnContainer = StatusErrorDark,
    queued = StatusQueuedDark,
    queuedOnContainer = StatusQueuedDark
)

val LocalDropletSemanticColors = staticCompositionLocalOf { LightSemanticColors }

object DropletThemeTokens {
    val semantic: DropletSemanticColors
        @Composable get() = LocalDropletSemanticColors.current
}

private val LightColors = lightColorScheme(
    primary = OceanPrimaryLight,
    onPrimary = OceanOnPrimaryLight,
    primaryContainer = OceanPrimaryContainerLight,
    onPrimaryContainer = OceanOnPrimaryContainerLight,
    secondary = OceanSecondaryLight,
    onSecondary = OceanOnSecondaryLight,
    secondaryContainer = OceanSecondaryContainerLight,
    onSecondaryContainer = OceanOnSecondaryContainerLight,
    tertiary = OceanTertiaryLight,
    onTertiary = OceanOnTertiaryLight,
    tertiaryContainer = OceanTertiaryContainerLight,
    onTertiaryContainer = OceanOnTertiaryContainerLight,
    error = OceanErrorLight,
    onError = OceanOnErrorLight,
    errorContainer = OceanErrorContainerLight,
    onErrorContainer = OceanOnErrorContainerLight,
    background = OceanBackgroundLight,
    onBackground = OceanOnSurfaceLight,
    surface = OceanSurfaceLight,
    onSurface = OceanOnSurfaceLight,
    surfaceDim = OceanSurfaceDimLight,
    surfaceBright = OceanSurfaceBrightLight,
    surfaceContainerLowest = OceanSurfaceContainerLowestLight,
    surfaceContainerLow = OceanSurfaceContainerLowLight,
    surfaceContainer = OceanSurfaceContainerLight,
    surfaceContainerHigh = OceanSurfaceContainerHighLight,
    surfaceContainerHighest = OceanSurfaceContainerHighestLight,
    surfaceVariant = OceanSurfaceVariantLight,
    onSurfaceVariant = OceanOnSurfaceVariantLight,
    outline = OceanOutlineLight,
    outlineVariant = OceanOutlineVariantLight
)

private val DarkColors = darkColorScheme(
    primary = OceanPrimaryDark,
    onPrimary = OceanOnPrimaryDark,
    primaryContainer = OceanPrimaryContainerDark,
    onPrimaryContainer = OceanOnPrimaryContainerDark,
    secondary = OceanSecondaryDark,
    onSecondary = OceanOnSecondaryDark,
    secondaryContainer = OceanSecondaryContainerDark,
    onSecondaryContainer = OceanOnSecondaryContainerDark,
    tertiary = OceanTertiaryDark,
    onTertiary = OceanOnTertiaryDark,
    tertiaryContainer = OceanTertiaryContainerDark,
    onTertiaryContainer = OceanOnTertiaryContainerDark,
    error = OceanErrorDark,
    onError = OceanOnErrorDark,
    errorContainer = OceanErrorContainerDark,
    onErrorContainer = OceanOnErrorContainerDark,
    background = OceanBackgroundDark,
    onBackground = OceanOnSurfaceDark,
    surface = OceanSurfaceDark,
    onSurface = OceanOnSurfaceDark,
    surfaceDim = OceanSurfaceDimDark,
    surfaceBright = OceanSurfaceBrightDark,
    surfaceContainerLowest = OceanSurfaceContainerLowestDark,
    surfaceContainerLow = OceanSurfaceContainerLowDark,
    surfaceContainer = OceanSurfaceContainerDark,
    surfaceContainerHigh = OceanSurfaceContainerHighDark,
    surfaceContainerHighest = OceanSurfaceContainerHighestDark,
    surfaceVariant = OceanSurfaceVariantDark,
    onSurfaceVariant = OceanOnSurfaceVariantDark,
    outline = OceanOutlineDark,
    outlineVariant = OceanOutlineVariantDark
)

private val AmoledColors = DarkColors.copy(
    background = AmoledBackground,
    surface = AmoledSurface,
    surfaceDim = AmoledSurfaceDim,
    surfaceBright = AmoledSurfaceBright,
    surfaceContainerLowest = AmoledSurfaceContainerLowest,
    surfaceContainerLow = AmoledSurfaceContainerLow,
    surfaceContainer = AmoledSurfaceContainer,
    surfaceContainerHigh = AmoledSurfaceContainerHigh,
    surfaceContainerHighest = AmoledSurfaceContainerHighest,
    surfaceVariant = AmoledSurfaceVariant,
    outlineVariant = AmoledOutlineVariant
)

val DropletShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun isDropletDarkTheme(themeMode: AppThemeMode): Boolean {
    val systemDark = isSystemInDarkTheme()
    return when (themeMode) {
        AppThemeMode.SYSTEM -> systemDark
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK, AppThemeMode.BLACK -> true
    }
}

@Composable
fun DropletTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    dynamicColor: Boolean = false,
    livingAppearance: LivingAppearance = LivingAppearance(),
    content: @Composable () -> Unit
) {
    val useDark = isDropletDarkTheme(themeMode)

    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val (colorScheme, semantic) = remember(context, configuration, useDark, themeMode, dynamicColor,
        livingAppearance.enabled, livingAppearance.palette, livingAppearance.highContrast) {
        resolveDropletTheme(context, themeMode, dynamicColor, livingAppearance, useDark)
    }

    CompositionLocalProvider(LocalDropletSemanticColors provides semantic) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = DropletTypography,
            shapes = DropletShapes
        ) {
            // Transparent and translucent surfaces cannot infer a foreground from a palette role.
            CompositionLocalProvider(LocalContentColor provides colorScheme.onSurface, content = content)
        }
    }
}

internal fun resolveDropletTheme(
    context: Context,
    themeMode: AppThemeMode,
    dynamicColor: Boolean,
    livingAppearance: LivingAppearance,
    useDark: Boolean
): Pair<ColorScheme, DropletSemanticColors> {
    val colorScheme = when {
        livingAppearance.enabled -> {
            livingColorScheme(if (useDark) DarkColors else LightColors, livingAppearance, useDark, themeMode == AppThemeMode.BLACK)
        }
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val base = if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            if (themeMode == AppThemeMode.BLACK) {
                base.copy(
                    background = AmoledBackground,
                    surface = AmoledSurface,
                    surfaceDim = AmoledSurfaceDim,
                    surfaceBright = AmoledSurfaceBright,
                    surfaceContainerLowest = AmoledSurfaceContainerLowest,
                    surfaceContainerLow = AmoledSurfaceContainerLow,
                    surfaceContainer = AmoledSurfaceContainer,
                    surfaceContainerHigh = AmoledSurfaceContainerHigh,
                    surfaceContainerHighest = AmoledSurfaceContainerHighest,
                    surfaceVariant = AmoledSurfaceVariant,
                    outlineVariant = AmoledOutlineVariant
                )
            } else {
                base
            }
        }
        themeMode == AppThemeMode.BLACK -> AmoledColors
        useDark -> DarkColors
        else -> LightColors
    }

    val baseSemantic = if (useDark) DarkSemanticColors else LightSemanticColors
    val semantic = if (livingAppearance.enabled) {
        livingSemanticColors(baseSemantic, colorScheme, livingAppearance.highContrast)
    } else baseSemantic

    return colorScheme to semantic
}

internal fun livingColorScheme(base: ColorScheme, setup: LivingAppearance, dark: Boolean, black: Boolean): ColorScheme {
    val palette = setup.palette
    val neutral = if (dark) Color(0xFF0C1018) else Color(0xFFFCFCFE)
    val text = if (dark) Color(0xFFF0F4FA) else Color(0xFF111C29)
    val supporting = if (dark) Color(0xFFC3D0DF) else Color(0xFF3D4A5B)
    val canvas = if (black) Color.Black else lerp(neutral, if (dark) palette.night else palette.day, .78f)
    fun accent(seed: Color) = lerp(seed, if (dark) Color.White else Color(0xFF09101C), if (dark) .47f else .65f)
    fun container(seed: Color) = lerp(canvas, seed, if (dark) .26f else .20f)
    fun surface(tint: Float) = lerp(canvas, if (dark) Color(0xFFC2D2E9) else palette.primary, tint)
    val authored = base.copy(
        primary = accent(palette.primary), onPrimary = if (dark) Color(0xFF0C1520) else Color.White,
        primaryContainer = container(palette.primary), onPrimaryContainer = text,
        secondary = accent(palette.secondary), onSecondary = if (dark) Color(0xFF0C1520) else Color.White,
        secondaryContainer = container(palette.secondary), onSecondaryContainer = text,
        tertiary = accent(palette.tertiary), onTertiary = if (dark) Color(0xFF0C1520) else Color.White,
        tertiaryContainer = container(palette.tertiary), onTertiaryContainer = text,
        background = canvas, onBackground = text, surface = surface(.015f), onSurface = text,
        surfaceBright = surface(.11f), surfaceDim = surface(.03f), surfaceContainerLowest = surface(0f),
        surfaceContainerLow = surface(.04f), surfaceContainer = surface(.07f), surfaceContainerHigh = surface(.10f),
        surfaceContainerHighest = surface(.13f), surfaceVariant = surface(.10f), onSurfaceVariant = supporting,
        outline = lerp(canvas, supporting, if (setup.highContrast) .84f else .65f),
        outlineVariant = lerp(canvas, supporting, if (setup.highContrast) .65f else .35f),
        surfaceTint = accent(palette.primary)
    )
    val surfaces = neutralTextSurfaces(authored, dark, setup.highContrast)
    val goal = if (setup.highContrast) 7f else 4.6f
    val primary = readableForeground(authored.primary, surfaces, goal)
    val secondary = readableForeground(authored.secondary, surfaces, goal)
    val tertiary = readableForeground(authored.tertiary, surfaces, goal)
    val error = readableForeground(authored.error, surfaces, goal)
    fun on(color: Color, surface: Color) = readableForeground(color, listOf(surface), goal)
    fun content(color: Color) = readableForeground(color, surfaces, goal)
    return authored.copy(
        primary = primary, secondary = secondary, tertiary = tertiary, error = error,
        onPrimary = on(authored.onPrimary, primary), onSecondary = on(authored.onSecondary, secondary),
        onTertiary = on(authored.onTertiary, tertiary), onError = on(authored.onError, error),
        onPrimaryContainer = on(text, authored.primaryContainer), onSecondaryContainer = on(text, authored.secondaryContainer),
        onTertiaryContainer = on(text, authored.tertiaryContainer), onErrorContainer = on(authored.onErrorContainer, authored.errorContainer),
        onBackground = content(text), onSurface = content(text), onSurfaceVariant = content(supporting),
        inverseOnSurface = on(authored.inverseOnSurface, authored.inverseSurface),
        inversePrimary = on(authored.inversePrimary, authored.inverseSurface),
        surfaceTint = primary
    )
}
