package com.eclipsevault.droplet.ui.icons

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

class LucideIcon internal constructor(
    internal val name: String,
    internal val mirror: Boolean,
    private vararg val strokes: String
) {
    internal val paths by lazy { strokes.map { PathParser().parsePathString(it).toPath() } }
}

@Composable
internal fun DropletIcon(
    imageVector: LucideIcon,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    tapSignal: Int? = null,
    tapDurationMillis: Int = 560
) {
    val phase = remember { Animatable(1f) }
    val flip = imageVector.mirror && LocalLayoutDirection.current == LayoutDirection.Rtl
    val semantics = if (contentDescription == null) Modifier else Modifier.semantics {
        this.contentDescription = contentDescription
        role = Role.Image
    }
    LaunchedEffect(tapSignal) {
        if (tapSignal != null && tapSignal > 0) {
            phase.snapTo(0f)
            phase.animateTo(1f, tween(tapDurationMillis, easing = LinearEasing))
        }
    }
    val taps = if (tapSignal != null) Modifier else Modifier.pointerInput(Unit) {
        coroutineScope {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (waitForUpOrCancellation(PointerEventPass.Initial) != null) launch {
                    phase.snapTo(0f)
                    phase.animateTo(1f, tween(tapDurationMillis, easing = LinearEasing))
                }
            }
        }
    }
    Canvas(modifier.then(semantics).size(24.dp).then(taps)) {
        val progress = phase.value
        val pulse = if (progress >= 1f) 0f else sin(PI * progress).toFloat()
        val style = Stroke(width = 2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        withTransform({
            scale(size.width / 24f, size.height / 24f, Offset.Zero)
            if (flip) scale(-1f, 1f, Offset(12f, 12f))
        }) {
            imageVector.paths.forEachIndexed { index, path ->
                withTransform({
                    val pivot = Offset(12f, 12f)
                    // Port the Animate UI motion to the platform's drawing coordinates.
                    when (imageVector.name) {
                        "search" -> rotate(17f * sin(6 * PI * progress).toFloat() * pulse, Offset(21f, 21f))
                        "settings", "refresh-cw" -> rotate(90f * pulse, pivot)
                        "plus", "x" -> rotate(90f * pulse, pivot)
                        "download" -> if (index != 1) translate(0f, 2f * pulse)
                        "play", "arrow-right", "chevron-right", "external-link" -> translate(3f * pulse, 0f)
                        "arrow-left", "chevron-left" -> translate(-3f * pulse, 0f)
                        "arrow-up", "chevron-up", "chevrons-up" -> translate(0f, -3f * pulse)
                        "arrow-down", "chevron-down", "chevrons-down" -> translate(0f, 3f * pulse)
                        "pause" -> translate(if (index == 0) -1.5f * pulse else 1.5f * pulse, 0f)
                        "trash-2" -> if (index == 0) translate(0f, -2.5f * pulse)
                        "bell" -> rotate(15f * sin(6 * PI * progress).toFloat() * pulse, Offset(12f, 4f))
                        else -> scale(1f + .13f * pulse, 1f + .13f * pulse, pivot)
                    }
                }) { drawPath(path, tint, style = style) }
            }
        }
    }
}
