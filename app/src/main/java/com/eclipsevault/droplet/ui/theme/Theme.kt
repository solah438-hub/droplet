package com.eclipsevault.droplet.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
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
    content: @Composable () -> Unit
) {
    val useDark = isDropletDarkTheme(themeMode)

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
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

    val semantic = if (useDark) DarkSemanticColors else LightSemanticColors

    CompositionLocalProvider(LocalDropletSemanticColors provides semantic) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = DropletTypography,
            shapes = DropletShapes,
            content = content
        )
    }
}
