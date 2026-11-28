package com.eclipsevault.droplet.ui.components

import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.eclipsevault.droplet.R
import com.eclipsevault.droplet.core.AppIdentity
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos

private val LaunchBackground = Color(0xFF030D1A)

@Composable
private fun reducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
}

@Composable
fun DropletSplashOverlay(visible: Boolean, onDismissFinished: () -> Unit, modifier: Modifier = Modifier) {
    val reduceMotion = reducedMotion()
    LaunchedEffect(visible) {
        if (visible) {
            if (!reduceMotion) delay(700)
            onDismissFinished()
        }
    }

    AnimatedVisibility(
        visible = visible && !reduceMotion,
        enter = fadeIn(tween(100)),
        exit = fadeOut(tween(200)),
        modifier = modifier.fillMaxSize().testTag("droplet_splash")
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().background(LaunchBackground)) {
            val landscape = maxWidth > maxHeight
            Image(
                painterResource(R.drawable.droplet_splash_art),
                contentDescription = null,
                modifier = if (landscape) {
                    Modifier.align(Alignment.CenterStart).fillMaxHeight().aspectRatio(2f / 3f)
                } else Modifier.fillMaxSize(),
                alignment = if (landscape) Alignment.Center else Alignment.TopCenter,
                contentScale = ContentScale.Crop
            )
            if (!landscape) {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                    0f to Color.Transparent, 0.58f to Color.Transparent, 0.77f to LaunchBackground.copy(alpha = 0.88f), 1f to LaunchBackground
                )))
            }
            Column(
                modifier = Modifier.align(if (landscape) Alignment.Center else Alignment.BottomCenter)
                    .navigationBarsPadding().padding(start = if (landscape) maxWidth / 3 else 0.dp, bottom = if (landscape) 0.dp else maxHeight * 0.17f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AnimatedDropletEmblemVector(Modifier.size(62.dp))
                Text(AppIdentity.APP_NAME, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold, color = Color.White)
                Text("BitTorrent for Android", style = MaterialTheme.typography.labelLarge, color = Color(0xFF9ADFF5))
            }
        }
    }
}

@Composable
fun AnimatedEmptyTorrentsVector(modifier: Modifier = Modifier) {
    val progress = if (reducedMotion()) {
        null
    } else {
        rememberInfiniteTransition(label = "empty queue ripples").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing)),
            label = "ripple phase"
        )
    }
    val outline = MaterialTheme.colorScheme.primary
    val fill = MaterialTheme.colorScheme.primaryContainer
    val highlight = MaterialTheme.colorScheme.onPrimaryContainer
    val drop = remember {
        Path().apply {
            moveTo(54f, 23f)
            cubicTo(50f, 35f, 31f, 49f, 31f, 64f)
            cubicTo(31f, 77f, 41f, 86f, 54f, 86f)
            cubicTo(67f, 86f, 77f, 77f, 77f, 64f)
            cubicTo(77f, 49f, 58f, 35f, 54f, 23f)
            close()
        }
    }
    val wave = remember {
        Path().apply {
            moveTo(28f, 67f)
            cubicTo(45f, 57f, 57f, 77f, 80f, 60f)
            lineTo(80f, 90f)
            lineTo(28f, 90f)
            close()
        }
    }
    val gradient = remember(fill, outline) {
        Brush.linearGradient(listOf(fill, outline), Offset(36f, 30f), Offset(76f, 86f))
    }
    Canvas(modifier) {
        val scale = minOf(size.width / 168f, size.height / 108f)
        if (scale <= 0f) return@Canvas
        val cycle = progress?.value ?: 0f
        val bob = (1f - cos(cycle * 2f * PI.toFloat())) * -2.5f
        withTransform({
            translate(center.x - 84f * scale, center.y - 54f * scale)
            scale(scale, scale, pivot = Offset.Zero)
        }) {
            drawOval(
                color = outline.copy(alpha = 0.34f),
                topLeft = Offset(61f, 89f),
                size = Size(46f, 10f),
                style = Stroke(width = 1.4f)
            )
            repeat(2) { index ->
                val ripple = (cycle + index * 0.5f) % 1f
                val width = 54f + 96f * ripple
                val height = 12f + 12f * ripple
                drawOval(
                    color = outline.copy(alpha = 0.42f * (1f - ripple)),
                    topLeft = Offset(84f - width / 2f, 94f - height / 2f),
                    size = Size(width, height),
                    style = Stroke(width = 1.2f)
                )
            }
            withTransform({ translate(30f, -7f + bob) }) {
                drawPath(drop, gradient)
                clipPath(drop) { drawPath(wave, outline.copy(alpha = 0.48f)) }
                drawPath(drop, outline, style = Stroke(width = 1.6f))
                drawLine(highlight.copy(alpha = 0.65f), Offset(43f, 58f), Offset(48f, 49f), 2f)
            }
        }
    }
}

@Composable
fun AnimatedDropletEmblemVector(modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.droplet_mark),
        contentDescription = null,
        modifier = modifier.clip(CircleShape),
        contentScale = ContentScale.Fit
    )
}

@Composable
fun AnimatedMediaPlaceholderVector(modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.droplet_media_art),
        contentDescription = null,
        modifier = modifier.clip(MaterialTheme.shapes.medium),
        contentScale = ContentScale.Crop
    )
}
