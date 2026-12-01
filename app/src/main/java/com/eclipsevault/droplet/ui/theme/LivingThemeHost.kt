package com.eclipsevault.droplet.ui.theme

import android.app.ActivityManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.material3.MaterialTheme
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

private data class LivingField(
    val setup: LivingAppearance,
    val elapsed: State<Float>,
    val activeArt: MutableIntState,
    val viewport: State<IntSize>,
    val viewportOrigin: State<Offset>
)
private val LocalLivingField = staticCompositionLocalOf<LivingField?> { null }
private val LocalLivingBackdropVisible = staticCompositionLocalOf { false }

@Composable
fun livingScreenColor(): Color = if (LocalLivingBackdropVisible.current) Color.Transparent else MaterialTheme.colorScheme.background

@Composable
fun LivingThemeHost(
    setup: LivingAppearance,
    wallpaperVisible: Boolean,
    modifier: Modifier = Modifier,
    surfacesVisible: Boolean = true,
    preview: Boolean = false,
    content: @Composable () -> Unit
) {
    val showWallpaper = setup.enabled && wallpaperVisible && setup.wallpaper != LivingWallpaper.SOLID && setup.shading < 1f
    val showSurfaces = setup.enabled && surfacesVisible && setup.artworkStrength > 0f &&
        (setup.cards != LivingArtwork.OFF || setup.panels != LivingArtwork.OFF)
    val styledSurfaces = setup.enabled && surfacesVisible
    if (!showWallpaper && !styledSurfaces && !preview) {
        Box(modifier) { content() }
        return
    }

    var inWindow by remember { mutableStateOf(!preview) }
    val wallpaperMotion = showWallpaper && setup.wallpaperCanMove()
    val activeArt = remember { mutableIntStateOf(0) }
    val surfaceMotion = showSurfaces && setup.surfaceCanMove() && activeArt.intValue > 0
    val environment = motionEnvironment(inWindow && (wallpaperMotion || surfaceMotion), setup.adaptive)
    val wallpaperTime = livingClock(inWindow && wallpaperMotion && environment.blocked == null, setup.quality.frames, environment.animatorScale)
    val artTime = livingClock(inWindow && surfaceMotion && environment.blocked == null, 30, environment.animatorScale)
    val viewport = remember { mutableStateOf(IntSize.Zero) }
    val viewportOrigin = remember { mutableStateOf(Offset.Zero) }
    val field = if (styledSurfaces) LivingField(setup, artTime, activeArt, viewport, viewportOrigin) else null
    val backdropColor = MaterialTheme.colorScheme.background
    val dark = DropletThemeTokens.semantic.isDark
    Box(modifier.background(backdropColor).onSizeChanged { viewport.value = it }
        .onGloballyPositioned {
            viewportOrigin.value = it.positionInWindow()
            if (preview) {
                val bounds = it.boundsInWindow()
                inWindow = bounds.width > 0f && bounds.height > 0f
            }
        }) {
        if (showWallpaper) LivingWallpaperCanvas(setup, dark, backdropColor, wallpaperTime, Modifier.matchParentSize())
        CompositionLocalProvider(LocalLivingField provides field, LocalLivingBackdropVisible provides showWallpaper) { content() }
        if (preview && setup.enabled && (setup.wallpaper == LivingWallpaper.LIVE ||
                setup.cards == LivingArtwork.LIVE || setup.panels == LivingArtwork.LIVE)) {
            val message = when {
                setup.noMotion -> "Motion disabled"
                setup.wallpaper == LivingWallpaper.SOLID -> "Solid background"
                !wallpaperMotion && !surfaceMotion -> "Static pose · motion effects are off"
                else -> environment.blocked ?: "Motion preview"
            }
            androidx.compose.material3.Text(message,
                modifier = Modifier.align(androidx.compose.ui.Alignment.BottomEnd)
                    .background(MaterialTheme.colorScheme.surface).padding(6.dp),
                color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelSmall)
        }
    }
}

private data class MotionEnvironment(val animatorScale: Float = 1f, val blocked: String? = null)

@Composable
private fun motionEnvironment(requested: Boolean, adaptive: Boolean): MotionEnvironment {
    if (!requested) return MotionEnvironment()
    val context = LocalContext.current
    val active by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val started = active.isAtLeast(Lifecycle.State.STARTED)
    val focused = LocalWindowInfo.current.isWindowFocused
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    val activity = remember(context) { context.getSystemService(ActivityManager::class.java) }
    var environment by remember { mutableStateOf(MotionEnvironment(blocked = "Checking Android motion settings")) }
    LaunchedEffect(started, focused, adaptive, context) {
        if (!started || !focused) return@LaunchedEffect
        while (true) {
            val scale = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
                .takeIf { it.isFinite() } ?: 1f
            val blocked = when {
                scale <= 0f -> "Android animations are off"
                adaptive && power?.isPowerSaveMode == true -> "Paused by Battery Saver"
                adaptive && activity?.isLowRamDevice == true -> "Paused on this low-memory device"
                Build.VERSION.SDK_INT >= 29 && (power?.currentThermalStatus ?: 0) >= PowerManager.THERMAL_STATUS_SEVERE -> "Paused while device cools"
                else -> null
            }
            environment = MotionEnvironment(scale, blocked)
            delay(1_500)
        }
    }
    return when {
        !started -> MotionEnvironment(blocked = "App is in the background")
        !focused -> MotionEnvironment(blocked = "Window is unfocused")
        else -> environment
    }
}

@Composable
private fun livingClock(playing: Boolean, fps: Int, durationScale: Float): State<Float> {
    val elapsed = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing, fps, durationScale) {
        if (!playing) return@LaunchedEffect
        var last = withFrameNanos { it }
        var pending = 0L
        val interval = 1_000_000_000L / fps
        while (true) {
            withFrameNanos { now ->
                pending += (now - last).coerceIn(0L, 50_000_000L)
                last = now
                if (pending + 1L >= interval) {
                    elapsed.floatValue += pending / 1_000_000_000f / durationScale.coerceAtLeast(.1f)
                    pending = 0
                }
            }
        }
    }
    return elapsed
}

@Composable
internal fun livingSurfaceColor(base: Color): Color {
    val setup = LocalLivingField.current?.setup ?: return base
    return base.copy(alpha = minOf(base.alpha, livingSurfaceOpacity(setup.surface, setup.highContrast)))
}

@Composable
internal fun Modifier.livingSurfaceArt(
    role: LivingRole,
    background: Color,
    torrent: TorrentArtwork? = null,
    downloadRate: Long = 0,
    uploadRate: Long = 0,
    windowArtwork: Boolean = false
): Modifier {
    val field = LocalLivingField.current ?: return this
    val style = if (role == LivingRole.CARD) field.setup.cards else field.setup.panels
    if (style == LivingArtwork.OFF) return this
    var visible by remember { mutableStateOf(false) }
    var windowOrigin by remember { mutableStateOf(Offset.Zero) }
    val setup = field.setup
    var displayed by remember { mutableStateOf(torrent) }
    val artworkFade = remember { Animatable(0f) }
    LaunchedEffect(torrent, style, setup.noMotion) {
        if (setup.noMotion || style != LivingArtwork.LIVE || torrent == null) {
            displayed = torrent
            artworkFade.snapTo(1f)
        } else {
            if (displayed != torrent) {
                artworkFade.animateTo(0f, tween(115))
                displayed = torrent
            }
            artworkFade.animateTo(1f, tween(160))
        }
    }
    val moving = style == LivingArtwork.LIVE && setup.surfaceCanMove() && displayed?.moves != false
    val animated = moving && visible
    DisposableEffect(animated, field.activeArt) {
        if (animated) field.activeArt.intValue++
        onDispose { if (animated) field.activeArt.intValue-- }
    }
    val theme = MaterialTheme.colorScheme
    val semantic = DropletThemeTokens.semantic
    val pigment = displayed?.pigment(setup.palette, semantic, theme.outline) ?: setup.palette.primary
    val dark = semantic.isDark
    val strength = (if (setup.highContrast) .055f else .22f) * (displayed?.strength ?: 1f)
    val rate = remember(displayed, downloadRate, uploadRate) { displayed?.rate(downloadRate, uploadRate) ?: 0f }
    val phase = remember(displayed, moving) { if (displayed?.moves == true && moving) TorrentArtworkPhase() else null }
    val alpha = remember(background, pigment, theme, setup.highContrast, setup.surface, strength, setup.artworkStrength) {
        val backgrounds = livingBackdrops(theme.background, dark, setup.highContrast).map { behind ->
            background.copy(alpha = minOf(background.alpha, livingSurfaceOpacity(setup.surface, setup.highContrast)))
                .compositeOver(behind)
        }
        maximumArtworkAlpha(pigment, backgrounds, listOf(theme.onSurface, theme.onSurfaceVariant, theme.primary,
            theme.secondary, theme.tertiary, theme.error), strength * setup.artworkStrength)
    }
    return onGloballyPositioned {
        val bounds = it.boundsInWindow()
        visible = bounds.width > 0f && bounds.height > 0f
        if (windowArtwork) windowOrigin = it.positionInWindow()
    }.drawWithCache {
        val stops = listOf(pigment.copy(alpha = alpha), pigment.copy(alpha = 0f))
        val currentStops = listOf(stops[1], stops[0], stops[1])
        val travel = setup.travel * setup.sceneMotion.intensity
        onDrawBehind {
            if (size.width <= 0f || size.height <= 0f || alpha <= 0f) return@onDrawBehind
            val artwork = displayed
            val windowSize = if (windowArtwork) field.viewport.value else IntSize.Zero
            val art = if (artwork == null) {
                val t = if (animated) field.elapsed.value else 0f
                val position = livingArtworkPosition(setup, t)
                if (windowArtwork) TorrentArtworkFrame(Offset(position.x, .44f + (position.y - .78f) * 2f), .95f)
                else TorrentArtworkFrame(position, .58f)
            } else {
                val time = if (animated && phase != null) phase.advance(field.elapsed.value, rate * setup.sceneMotion.speed) else 0f
                artwork.frame(time, travel)
            }
            val center = if (windowArtwork && windowSize.width > 0) {
                Offset(windowSize.width * art.center.x, windowSize.height * art.center.y) + field.viewportOrigin.value - windowOrigin
            } else Offset(size.width * art.center.x, size.height * art.center.y)
            val radius = if (windowArtwork) max(size.width, windowSize.height * .60f) * art.radius else size.width * art.radius
            val brush = if (art.linear) {
                val spread = Offset(radius, -size.height * .43f)
                Brush.linearGradient(currentStops, start = center - spread, end = center + spread)
            } else {
                Brush.radialGradient(stops, center = center, radius = radius)
            }
            drawRect(brush, alpha = if (artwork == null) 1f else artworkFade.value)
        }
    }
}

internal fun livingArtworkPosition(setup: LivingAppearance, seconds: Float): Offset {
    val motion = setup.sceneMotion
    val intensity = if (setup.noMotion) 0f else setup.travel * motion.intensity
    val phase = seconds * motion.speed
    when (setup.scene) {
        LivingScene.MOONRISE -> return Offset(.67f + cos(phase * .43f) * .32f * intensity,
            .57f + sin(phase * .43f) * .24f * intensity)
        LivingScene.EMBER -> return Offset(.63f + sin(phase * .63f) * .22f * intensity,
            .76f - sin(phase * .39f + 1f) * .31f * intensity)
        LivingScene.DUSK -> return Offset(.62f + sin(phase * .37f) * .39f * intensity,
            .65f + sin(phase * .37f) * .25f * intensity)
        LivingScene.EMBER_BLOOM -> return Offset(.5f + sin(phase * .39f) * .28f * intensity,
            .82f - (1f - cos(phase * .49f)) * .23f * intensity)
        LivingScene.POLAR_GLASS -> return Offset(.62f + sin(phase * .52f) * .54f * intensity,
            .55f + sin(phase * .22f) * .1f * intensity)
        LivingScene.SOLAR_ECLIPSE -> return Offset(.5f + cos(phase * .35f) * .35f * intensity,
            .60f + sin(phase * .35f) * .31f * intensity)
        else -> Unit
    }
    return Offset(.72f + sin(phase * .92f) * .46f * intensity,
        .78f + (sin(phase * .67f + 1f) - sin(1f)) * .33f * intensity)
}

internal fun contrast(foreground: Color, background: Color): Float {
    val a = foreground.luminance()
    val b = background.luminance()
    return (maxOf(a, b) + .05f) / (minOf(a, b) + .05f)
}

private data class SceneGeometry(val horizon: Path, val water: List<Path>, val stars: List<Offset>)
private fun sceneGeometry(scene: LivingScene): SceneGeometry {
    val horizon = when (scene) {
        LivingScene.LAGOON -> "M0 747 Q103 555 282 684 Q426 786 720 543 L720 1440 L0 1440Z"
        LivingScene.MOONRISE -> "M0 782 L137 566 L235 710 L409 409 L526 710 L623 560 L720 687 L720 1440 L0 1440Z"
        LivingScene.EMBER -> "M0 613 Q170 584 348 757 Q512 819 720 654 L720 1440 L0 1440Z"
        LivingScene.DUSK -> "M0 730 Q176 627 354 745 Q561 838 720 684 L720 1440 L0 1440Z"
        LivingScene.EMBER_BLOOM -> "M0 820 L155 700 L306 764 L478 568 L720 699 L720 1440 L0 1440Z"
        LivingScene.POLAR_GLASS -> "M0 773 L171 647 L280 713 L480 548 L607 710 L720 607 L720 1440 L0 1440Z"
        LivingScene.SOLAR_ECLIPSE -> "M0 801 Q341 597 720 792 L720 1440 L0 1440Z"
    }
    val water = listOf(
        "M-70 855 Q80 801 251 894 Q464 990 790 838 L790 1038 Q490 1170 229 1012 Q80 962 -70 1040Z",
        "M-68 1113 Q187 942 354 1116 Q572 1270 791 1094 L791 1261 Q587 1425 367 1260 Q143 1090 -68 1259Z",
        "M-80 1278 Q135 1148 330 1308 Q585 1478 800 1293 L800 1540 L-80 1540Z"
    ).map { PathParser().parsePathString(it).toPath() }
    val stars = List(18) { i -> Offset(((i * 157 + 43) % 713).toFloat(), 55f + (i * 109 % 545)) }
    return SceneGeometry(PathParser().parsePathString(horizon).toPath(), water, stars)
}

@Composable
private fun LivingWallpaperCanvas(setup: LivingAppearance, dark: Boolean, base: Color, time: State<Float>, modifier: Modifier) {
    val scene = setup.scene
    val art = remember(scene) { sceneGeometry(scene) }
    val sky = remember(scene, dark, setup.brightness) {
        val neutral = if (dark) scene.night else scene.day
        val lift = if (dark) Color(0xFF12395B) else Color.White
        Brush.verticalGradient(listOf(lerp(neutral, lift, setup.brightness * .45f),
            lerp(neutral, scene.secondary, .38f), neutral), startY = 0f, endY = 1440f)
    }
    val shade = livingWallpaperShade(dark, setup.highContrast, setup.shading)
    val motion = setup.sceneMotion
    Canvas(modifier) {
        val t = if (setup.wallpaper == LivingWallpaper.LIVE) time.value else 0f
        val cover = max(size.width / 720f, size.height / 1440f)
        val drift = setup.travel * motion.intensity
        scale(cover, cover, pivot = Offset.Zero) {
            translate((size.width / cover - 720f) * .53f, (size.height / cover - 1440f) * .48f) {
                drawRect(sky, size = Size(720f, 1440f))
                val phase = t * motion.speed
                val light = when (scene) {
                    LivingScene.LAGOON -> Offset(495f, 360f)
                    LivingScene.MOONRISE -> Offset(455f, 312f)
                    LivingScene.EMBER -> Offset(513f, 490f)
                    LivingScene.DUSK -> Offset(525f, 535f)
                    LivingScene.EMBER_BLOOM -> Offset(359f, 574f)
                    LivingScene.POLAR_GLASS -> Offset(189f, 321f)
                    LivingScene.SOLAR_ECLIPSE -> Offset(360f, 500f)
                }
                val glow = if (motion.highlights) .70f + sin(phase * .29f) * .25f * motion.intensity else .7f
                drawCircle(scene.tertiary.copy(alpha = glow * .11f), 172f, light)
                drawCircle(scene.tertiary.copy(alpha = glow * .32f), if (scene == LivingScene.MOONRISE) 68f else 91f, light)
                if (scene == LivingScene.EMBER_BLOOM) {
                    repeat(12) { i ->
                        val rise = ((i * 47 + phase * 25f * drift) % 420f)
                        val point = Offset(65f + i * 51f + sin(phase * .4f + i) * 18f * drift, 740f - rise)
                        drawCircle(scene.tertiary.copy(alpha = .28f * (1f - rise / 450f)), 3f + i % 5, point)
                    }
                } else if (scene == LivingScene.POLAR_GLASS) {
                    repeat(5) { i ->
                        val shift = sin(phase * .34f + i * .7f) * 109f * drift
                        drawOval(scene.primary.copy(alpha = .14f), Offset(-80f + shift + i * 50f, 208f + i * 46f),
                            Size(760f, 23f + i * 5f))
                    }
                } else if (scene == LivingScene.SOLAR_ECLIPSE) {
                    drawCircle(scene.night, 73f, light + Offset(18f, -9f))
                    val angle = phase * .32f * drift
                    drawCircle(scene.primary.copy(alpha = .72f), 7f,
                        light + Offset(cos(angle) * 127f, sin(angle) * 90f))
                } else if (scene == LivingScene.DUSK) {
                    repeat(4) { i ->
                        val slide = sin(phase * .27f + i * .5f) * 58f * drift
                        drawOval(scene.primary.copy(alpha = .12f), Offset(38f + slide - 21f * i, 425f + i * 67f + slide * .45f),
                            Size(540f, 24f + i * 7f))
                    }
                } else if (scene == LivingScene.MOONRISE) {
                    art.stars.forEachIndexed { i, point ->
                        val shift = if (motion.atmosphere) sin(phase * .24f + i) * 7f * drift else 0f
                        drawCircle(Color.White.copy(alpha = .46f), 1.2f + i % 4, point + Offset(shift, 0f))
                    }
                } else if (scene == LivingScene.EMBER) {
                    repeat(4) { i ->
                        val rise = (1f - cos(phase * .44f + i)) * 39f * drift
                        drawOval(scene.primary.copy(alpha = .095f), Offset(91f + i * 133f, 591f - rise - 75f * i),
                            Size(167f, 69f + i * 8f))
                    }
                } else {
                    repeat(3) { i ->
                        val shift = if (motion.atmosphere) sin(phase * .13f + i) * 28f * drift else 0f
                        drawOval(scene.tertiary.copy(alpha = .13f), Offset(-70f + i * 210f + shift, 235f + 108f * i),
                            Size(330f, 25f + 6f * i))
                    }
                }
                drawPath(art.horizon, scene.secondary.copy(alpha = .57f))
                art.water.forEachIndexed { i, path ->
                    val dx = if (motion.currents) sin(phase * (.24f + i * .085f) + i) * 36f * drift else 0f
                    val dy = if (motion.currents) sin(phase * .20f + i) * 13f * drift else 0f
                    translate(dx, dy) { drawPath(path, scene.primary.copy(alpha = .46f - i * .09f)) }
                }
                if (motion.highlights && motion.frequency > 0 && t > 0f) {
                    val cycle = 100f - 70f * motion.frequency
                    val window = t % cycle
                    if (window in 0f..7f && t > cycle * .65f) {
                        val fraction = window / 7f
                        val x = (180f + fraction * 440f)
                        clipPath(art.water.first()) {
                            drawOval(scene.tertiary.copy(alpha = sin(fraction * PI).toFloat() * .28f * motion.intensity),
                                Offset(x - 75f, 913f), Size(150f, 22f))
                        }
                    }
                }
            }
        }
        drawRect(base.copy(alpha = shade.coerceIn(0f, 1f)))
    }
}
