package com.eclipsevault.droplet.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.eclipsevault.droplet.core.AppIdentity
import com.eclipsevault.droplet.ui.theme.MonoTelemetryStyle
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Full-screen, 100% opaque animated splash overlay with aspect-ratio-responsive ocean vector waves,
 * acoustic peer rings, and volumetric faceted Droplet artwork matching the app title.
 */
@Composable
fun DropletSplashOverlay(
    visible: Boolean,
    onDismissFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(visible) {
        if (visible) {
            delay(1050L)
            onDismissFinished()
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(120)),
        exit = fadeOut(tween(300, easing = FastOutSlowInEasing)) +
            scaleOut(targetScale = 1.04f, animationSpec = tween(300, easing = FastOutSlowInEasing)),
        modifier = modifier
    ) {
        val primary = MaterialTheme.colorScheme.primary
        val secondary = MaterialTheme.colorScheme.secondary
        val tertiary = MaterialTheme.colorScheme.tertiary
        val primaryContainer = MaterialTheme.colorScheme.primaryContainer
        val bg = MaterialTheme.colorScheme.background
        val surfaceContainerLow = MaterialTheme.colorScheme.surfaceContainerLow

        val riseProgress = remember { Animatable(0f) }
        LaunchedEffect(Unit) {
            riseProgress.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessLow
                )
            )
        }

        val infinite = rememberInfiniteTransition(label = "splash_vector_art")
        val ripplePhase by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart),
            label = "splash_ripple"
        )
        val orbitDeg by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(6400, easing = LinearEasing), RepeatMode.Restart),
            label = "splash_orbit"
        )
        val waveShift by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(2800, easing = LinearEasing), RepeatMode.Restart),
            label = "splash_wave"
        )

        // Solid opaque background container + adaptive full-bleed vector backdrop
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(bg)
                .testTag("droplet_splash_overlay"),
            contentAlignment = Alignment.Center
        ) {
            val minDim = min(maxWidth, maxHeight)
            val isLandscape = maxWidth > maxHeight
            val emblemSize = if (isLandscape) {
                (minDim * 0.42f).coerceIn(140.dp, 220.dp)
            } else {
                (minDim * 0.48f).coerceIn(176.dp, 270.dp)
            }

            // Full-bleed opaque animated vector scenery matching any screen aspect ratio
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                if (w <= 0f || h <= 0f) return@Canvas
                val minPx = min(w, h)
                val cx = w * 0.5f
                val cy = if (isLandscape) h * 0.42f else h * 0.44f

                // Opaque rich gradient background
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            bg,
                            surfaceContainerLow,
                            bg
                        )
                    ),
                    size = size
                )

                // Ambient glowing ocean aurora behind hero artwork
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            primary.copy(alpha = 0.22f),
                            secondary.copy(alpha = 0.10f),
                            Color.Transparent
                        ),
                        center = Offset(cx, cy),
                        radius = minPx * 0.65f
                    ),
                    radius = minPx * 0.65f,
                    center = Offset(cx, cy)
                )

                // Subtle latitude/swarm grid arcs
                for (ring in 1..3) {
                    val r = minPx * (0.28f + ring * 0.16f)
                    drawCircle(
                        color = primary.copy(alpha = (0.14f - ring * 0.03f).coerceAtLeast(0.03f)),
                        radius = r,
                        center = Offset(cx, cy),
                        style = Stroke(width = 1.5f)
                    )
                }

                // Dual layered flowing ocean vector waves anchored smoothly to screen width
                val phaseRad = waveShift * 2f * PI.toFloat()
                val backWave = Path().apply {
                    moveTo(0f, h * 0.78f + sin(phaseRad) * (h * 0.015f))
                    cubicTo(
                        w * 0.30f, h * 0.73f + cos(phaseRad) * (h * 0.02f),
                        w * 0.68f, h * 0.84f - sin(phaseRad) * (h * 0.02f),
                        w, h * 0.77f + cos(phaseRad) * (h * 0.015f)
                    )
                    lineTo(w, h)
                    lineTo(0f, h)
                    close()
                }
                drawPath(backWave, color = primaryContainer.copy(alpha = 0.45f))

                val frontWave = Path().apply {
                    moveTo(0f, h * 0.84f - cos(phaseRad) * (h * 0.015f))
                    cubicTo(
                        w * 0.28f, h * 0.88f + sin(phaseRad) * (h * 0.018f),
                        w * 0.64f, h * 0.79f + cos(phaseRad) * (h * 0.018f),
                        w, h * 0.85f - sin(phaseRad) * (h * 0.015f)
                    )
                    lineTo(w, h)
                    lineTo(0f, h)
                    close()
                }
                drawPath(frontWave, color = primary.copy(alpha = 0.14f))
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 28.dp, vertical = 20.dp)
            ) {
                Canvas(modifier = Modifier.size(emblemSize)) {
                    val w = size.width
                    val h = size.height
                    if (w <= 0f || h <= 0f) return@Canvas
                    val cx = w / 2f
                    val cy = h / 2f
                    val maxR = size.minDimension * 0.48f

                    // Expanding dual sonar waves
                    for (i in 0..2) {
                        val t = (ripplePhase + i * 0.33f) % 1f
                        val r = maxR * (0.42f + t * 0.56f)
                        drawCircle(
                            color = primary.copy(alpha = (1f - t) * 0.38f),
                            radius = r,
                            center = Offset(cx, cy),
                            style = Stroke(width = (maxR * 0.024f).coerceAtLeast(2.2f))
                        )
                    }

                    // Orbital P2P constellation track & peer nodes
                    rotate(degrees = orbitDeg, pivot = Offset(cx, cy)) {
                        drawCircle(
                            color = secondary.copy(alpha = 0.28f),
                            radius = maxR * 0.80f,
                            center = Offset(cx, cy),
                            style = Stroke(width = 2f)
                        )
                        val nodes = 4
                        for (n in 0 until nodes) {
                            val angle = (2.0 * PI * n / nodes).toFloat()
                            val nx = cx + cos(angle) * (maxR * 0.80f)
                            val ny = cy + sin(angle) * (maxR * 0.80f)
                            drawCircle(
                                color = when (n) {
                                    0 -> primary
                                    2 -> tertiary
                                    else -> secondary
                                },
                                radius = if (n % 2 == 0) maxR * 0.068f else maxR * 0.048f,
                                center = Offset(nx, ny)
                            )
                        }
                    }

                    // Hero multi-layered liquid Droplet crest
                    val s = (0.62f + 0.38f * riseProgress.value).coerceIn(0.4f, 1.15f)
                    drawHeroDropletArt(
                        center = Offset(cx, cy),
                        radius = size.minDimension * 0.28f * s,
                        topColor = secondary,
                        midColor = primary,
                        deepColor = tertiary,
                        wavePhase = waveShift
                    )
                }

                Spacer(modifier = Modifier.height(if (isLandscape) 10.dp else 20.dp))

                Text(
                    text = AppIdentity.APP_NAME,
                    style = if (isLandscape) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Liquid-Fast BitTorrent",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(14.dp))
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(1.dp, primary.copy(alpha = 0.28f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            color = primary,
                            shape = CircleShape,
                            modifier = Modifier.size(7.dp)
                        ) {}
                        Text(
                            text = "v${AppIdentity.VERSION_NAME} • ${AppIdentity.VERSION_CODENAME}",
                            style = MonoTelemetryStyle,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
        }
    }
}

/**
 * High-quality aspect-ratio-aware animated vector artwork for empty torrent queue state.
 */
@Composable
fun AnimatedEmptyTorrentsVector(modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val surfaceContainerHigh = MaterialTheme.colorScheme.surfaceContainerHigh
    val surfaceContainerLow = MaterialTheme.colorScheme.surfaceContainerLow

    val infinite = rememberInfiniteTransition(label = "empty_torrents_vector")
    val pulse by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
        label = "empty_pulse"
    )
    val bob by infinite.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "empty_bob"
    )
    val wavePhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3000, easing = LinearEasing), RepeatMode.Restart),
        label = "empty_wave"
    )

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val adaptiveHeight = (maxWidth * 0.52f).coerceIn(176.dp, 240.dp)
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(adaptiveHeight)
                .testTag("empty_torrents_vector_art")
        ) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas
            val minDim = size.minDimension
            val cx = w / 2f
            val cy = h * 0.48f
            val bobPx = bob * (minDim * 0.032f)

            // Soft tonal card gradient
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        surfaceContainerLow,
                        surfaceContainerHigh,
                        primary.copy(alpha = 0.12f)
                    )
                ),
                topLeft = Offset.Zero,
                size = size,
                cornerRadius = CornerRadius(minDim * 0.14f, minDim * 0.14f)
            )

            // Dual animated ocean horizon waves
            val angleOffset = wavePhase * 2f * PI.toFloat()
            val wave1 = Path().apply {
                moveTo(0f, h * 0.72f + sin(angleOffset) * (h * 0.025f))
                cubicTo(
                    w * 0.28f, h * 0.62f,
                    w * 0.62f, h * 0.84f,
                    w, h * 0.68f - cos(angleOffset) * (h * 0.025f)
                )
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(wave1, color = primary.copy(alpha = 0.11f))

            val wave2 = Path().apply {
                moveTo(0f, h * 0.81f)
                cubicTo(
                    w * 0.34f, h * 0.88f,
                    w * 0.70f, h * 0.73f,
                    w, h * 0.83f
                )
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(wave2, color = secondary.copy(alpha = 0.10f))

            // Concentric radar sonar rings derived from minDim so circles never distort
            drawCircle(
                color = primary.copy(alpha = 0.15f),
                radius = minDim * 0.37f,
                center = Offset(cx, cy),
                style = Stroke(width = 2f)
            )
            val ringR = minDim * (0.24f + pulse * 0.24f)
            drawCircle(
                color = primary.copy(alpha = (1f - pulse) * 0.42f),
                radius = ringR,
                center = Offset(cx, cy),
                style = Stroke(width = 3f)
            )

            // Connected peer constellation around droplet (radial placement scaled to available width)
            val spreadX = min(w * 0.34f, minDim * 0.68f)
            val spreadY = minDim * 0.30f
            val nodeOffsets = listOf(
                Offset(cx - spreadX, cy - spreadY * 0.55f),
                Offset(cx + spreadX, cy - spreadY * 0.42f),
                Offset(cx - spreadX * 0.78f, cy + spreadY * 0.62f),
                Offset(cx + spreadX * 0.82f, cy + spreadY * 0.58f),
                Offset(cx - spreadX * 0.36f, cy - spreadY * 0.88f),
                Offset(cx + spreadX * 0.40f, cy + spreadY * 0.85f)
            )
            val dropletAnchor = Offset(cx, cy + bobPx)
            nodeOffsets.forEachIndexed { idx, pt ->
                drawLine(
                    color = primary.copy(alpha = 0.24f),
                    start = dropletAnchor,
                    end = pt,
                    strokeWidth = 2.2f,
                    cap = StrokeCap.Round
                )
                val nodeColor = when (idx % 3) {
                    0 -> secondary
                    1 -> tertiary
                    else -> primary
                }
                drawCircle(
                    color = nodeColor,
                    radius = (minDim * 0.026f).coerceAtLeast(5f),
                    center = pt
                )
                drawCircle(
                    color = nodeColor.copy(alpha = 0.28f),
                    radius = (minDim * 0.052f).coerceAtLeast(10f),
                    center = pt,
                    style = Stroke(width = 1.6f)
                )
            }

            // Floating faceted hero Droplet emblem
            drawHeroDropletArt(
                center = dropletAnchor,
                radius = minDim * 0.23f,
                topColor = secondary,
                midColor = primary,
                deepColor = tertiary,
                wavePhase = wavePhase
            )
        }
    }
}

/**
 * Compact high-craft animated vector emblem used in Settings Identity Card & onboarding modal.
 */
@Composable
fun AnimatedDropletEmblemVector(
    modifier: Modifier = Modifier,
    animate: Boolean = true
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val ringAlpha: Float
    val ringScale: Float
    val wavePhase: Float

    if (animate) {
        val infinite = rememberInfiniteTransition(label = "emblem_vector")
        val phase by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
            label = "emblem_pulse"
        )
        ringScale = 0.68f + phase * 0.28f
        ringAlpha = (1f - phase) * 0.38f
        wavePhase = phase
    } else {
        ringScale = 0.84f
        ringAlpha = 0.22f
        wavePhase = 0.25f
    }

    Canvas(modifier = modifier) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        val cx = size.width / 2f
        val cy = size.height / 2f
        val baseR = size.minDimension / 2f

        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(primary.copy(alpha = 0.20f), secondary.copy(alpha = 0.16f))
            ),
            topLeft = Offset.Zero,
            size = size,
            cornerRadius = CornerRadius(baseR * 0.56f, baseR * 0.56f)
        )

        drawCircle(
            color = primary.copy(alpha = ringAlpha),
            radius = baseR * ringScale,
            center = Offset(cx, cy),
            style = Stroke(width = (baseR * 0.08f).coerceAtLeast(2f))
        )

        drawHeroDropletArt(
            center = Offset(cx, cy),
            radius = baseR * 0.52f,
            topColor = secondary,
            midColor = primary,
            deepColor = tertiary,
            wavePhase = wavePhase
        )
    }
}

/**
 * Aspect-ratio-adaptive cinema / droplet vector placeholder for TMDB posters, episode stills,
 * and missing media art. Adjusts geometry cleanly across 1:1, 2:3, and 16:9 containers.
 */
@Composable
fun AnimatedMediaPlaceholderVector(
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val surfaceContainerHigh = MaterialTheme.colorScheme.surfaceContainerHigh
    val surfaceContainerLow = MaterialTheme.colorScheme.surfaceContainerLow

    val infinite = rememberInfiniteTransition(label = "media_placeholder")
    val shimmer by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "media_shimmer"
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val minDim = size.minDimension
        val cx = w / 2f
        val cy = h / 2f
        val corner = (minDim * 0.14f).coerceAtLeast(8f)

        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    surfaceContainerLow,
                    surfaceContainerHigh,
                    primary.copy(alpha = 0.12f + shimmer * 0.10f)
                )
            ),
            topLeft = Offset.Zero,
            size = size,
            cornerRadius = CornerRadius(corner, corner)
        )

        // Subtle cinema frame sprockets proportional to container orientation
        val isWide = w >= h * 1.15f
        if (isWide) {
            val sW = (w * 0.048f).coerceIn(4f, 10f)
            val sH = (h * 0.12f).coerceIn(5f, 14f)
            for (i in 0..3) {
                val y = h * (0.14f + i * 0.21f)
                drawRoundRect(
                    color = primary.copy(alpha = 0.24f),
                    topLeft = Offset(w * 0.05f, y),
                    size = Size(sW, sH),
                    cornerRadius = CornerRadius(2f, 2f)
                )
                drawRoundRect(
                    color = primary.copy(alpha = 0.24f),
                    topLeft = Offset(w - w * 0.05f - sW, y),
                    size = Size(sW, sH),
                    cornerRadius = CornerRadius(2f, 2f)
                )
            }
        } else {
            val sW = (w * 0.11f).coerceIn(5f, 14f)
            val sH = (h * 0.048f).coerceIn(4f, 10f)
            for (i in 0..3) {
                val x = w * (0.14f + i * 0.21f)
                drawRoundRect(
                    color = primary.copy(alpha = 0.24f),
                    topLeft = Offset(x, h * 0.05f),
                    size = Size(sW, sH),
                    cornerRadius = CornerRadius(2f, 2f)
                )
                drawRoundRect(
                    color = primary.copy(alpha = 0.24f),
                    topLeft = Offset(x, h - h * 0.05f - sH),
                    size = Size(sW, sH),
                    cornerRadius = CornerRadius(2f, 2f)
                )
            }
        }

        // Circular aperture ring + droplet-accented play emblem
        val badgeR = minDim * 0.26f
        drawCircle(
            color = primary.copy(alpha = 0.15f + shimmer * 0.12f),
            radius = badgeR * 1.24f,
            center = Offset(cx, cy)
        )
        drawCircle(
            color = secondary.copy(alpha = 0.35f),
            radius = badgeR * 1.24f,
            center = Offset(cx, cy),
            style = Stroke(width = (minDim * 0.025f).coerceAtLeast(1.5f))
        )

        val playPath = Path().apply {
            moveTo(cx - badgeR * 0.34f, cy - badgeR * 0.50f)
            lineTo(cx + badgeR * 0.62f, cy)
            lineTo(cx - badgeR * 0.34f, cy + badgeR * 0.50f)
            close()
        }
        drawPath(
            path = playPath,
            brush = Brush.linearGradient(listOf(secondary, primary, tertiary))
        )
    }
}

/**
 * Multi-layered liquid Droplet crest with internal water meniscus wave and specular reflection.
 */
private fun DrawScope.drawHeroDropletArt(
    center: Offset,
    radius: Float,
    topColor: Color,
    midColor: Color,
    deepColor: Color,
    wavePhase: Float
) {
    val cx = center.x
    val cy = center.y
    val topY = cy - radius * 1.18f
    val bottomY = cy + radius * 0.96f

    val dropPath = Path().apply {
        moveTo(cx, topY)
        cubicTo(
            cx + radius * 0.44f, cy - radius * 0.36f,
            cx + radius * 0.98f, cy + radius * 0.04f,
            cx + radius * 0.86f, cy + radius * 0.48f
        )
        cubicTo(
            cx + radius * 0.72f, bottomY,
            cx - radius * 0.72f, bottomY,
            cx - radius * 0.86f, cy + radius * 0.48f
        )
        cubicTo(
            cx - radius * 0.98f, cy + radius * 0.04f,
            cx - radius * 0.44f, cy - radius * 0.36f,
            cx, topY
        )
        close()
    }

    // Outer subtle glow rim
    drawPath(
        path = dropPath,
        color = midColor.copy(alpha = 0.22f),
        style = Stroke(width = (radius * 0.14f).coerceAtLeast(3f))
    )

    // Main volumetric liquid fill
    drawPath(
        path = dropPath,
        brush = Brush.verticalGradient(
            colors = listOf(topColor, midColor, deepColor.copy(alpha = 0.92f)),
            startY = topY,
            endY = bottomY
        )
    )

    // Internal animated liquid wave band clipped cleanly to the droplet silhouette
    clipPath(dropPath) {
        val phaseRad = wavePhase * 2f * PI.toFloat()
        val waveBaseY = cy + radius * 0.28f
        val innerWave = Path().apply {
            moveTo(cx - radius * 1.1f, waveBaseY + sin(phaseRad) * (radius * 0.10f))
            cubicTo(
                cx - radius * 0.35f, waveBaseY - cos(phaseRad) * (radius * 0.18f),
                cx + radius * 0.35f, waveBaseY + sin(phaseRad) * (radius * 0.18f),
                cx + radius * 1.1f, waveBaseY - cos(phaseRad) * (radius * 0.10f)
            )
            lineTo(cx + radius * 1.1f, bottomY + radius * 0.2f)
            lineTo(cx - radius * 1.1f, bottomY + radius * 0.2f)
            close()
        }
        drawPath(innerWave, color = Color.White.copy(alpha = 0.18f))

        // Upper faceted catchlight
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = 0.26f), Color.Transparent),
                center = Offset(cx - radius * 0.18f, cy - radius * 0.22f),
                radius = radius * 0.72f
            ),
            radius = radius * 0.72f,
            center = Offset(cx - radius * 0.18f, cy - radius * 0.22f)
        )
    }

    // Crisp vector specular highlight curve
    val highlight = Path().apply {
        moveTo(cx - radius * 0.38f, cy + radius * 0.02f)
        cubicTo(
            cx - radius * 0.48f, cy + radius * 0.34f,
            cx - radius * 0.30f, cy + radius * 0.58f,
            cx - radius * 0.06f, cy + radius * 0.66f
        )
    }
    drawPath(
        path = highlight,
        color = Color.White.copy(alpha = 0.65f),
        style = Stroke(width = (radius * 0.13f).coerceAtLeast(2.5f), cap = StrokeCap.Round)
    )
}
