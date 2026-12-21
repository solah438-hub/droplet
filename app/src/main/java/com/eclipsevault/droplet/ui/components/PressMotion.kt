package com.eclipsevault.droplet.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role

@Composable
internal fun Modifier.motionClick(onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .982f else 1f,
        if (pressed) tween(75) else androidx.compose.animation.core.spring(dampingRatio = .85f, stiffness = 640f), label = "press")
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
        .clickable(interactionSource = interaction, indication = ripple(), role = Role.Button, onClick = onClick)
}

@Composable
internal fun Modifier.fieldMotion(): Modifier {
    var focused by remember { mutableStateOf(false) }
    val emphasis by animateFloatAsState(if (focused) 1.006f else 1f, tween(180), label = "field_focus")
    return onFocusChanged { focused = it.hasFocus }.graphicsLayer {
        scaleX = emphasis
        scaleY = emphasis
    }
}
