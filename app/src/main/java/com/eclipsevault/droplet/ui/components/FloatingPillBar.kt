package com.eclipsevault.droplet.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.eclipsevault.droplet.R
import com.eclipsevault.droplet.ui.icons.DropletIcon
import com.eclipsevault.droplet.ui.icons.DropletIcons
import com.eclipsevault.droplet.ui.icons.LucideIcon
import com.eclipsevault.droplet.ui.theme.DropletThemeTokens
import kotlin.math.abs

@Composable
fun FloatingPillBar(
    isTorrentsSelected: Boolean,
    isSettingsSelected: Boolean,
    hasActiveDownloads: Boolean,
    isSearchSelected: Boolean,
    exploreLabel: String?,
    exploreIcon: LucideIcon,
    onSelectTorrents: () -> Unit,
    onCustomAppClick: () -> Unit,
    onCustomAppLongClick: () -> Unit,
    onSelectSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val count = if (exploreLabel == null) 2 else 3
    val active = when {
        isSettingsSelected -> count - 1
        isSearchSelected && count == 3 -> 1
        isTorrentsSelected -> 0
        else -> 0
    }
    // One persistent layer for the entire journey, including interrupted transitions.
    val position = remember(count) { Animatable(active.toFloat()) }
    LaunchedEffect(active, count) {
        position.animateTo(active.toFloat(), tween(360, easing = CubicBezierEasing(.25f,.05f,.18f,1f)))
    }
    val colors = MaterialTheme.colorScheme
    val sign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    Box(modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier.widthIn(max = if (count == 2) 278.dp else 392.dp).fillMaxWidth(),
            shape = CircleShape, shadowElevation = 12.dp,
            color = colors.surfaceContainerHigh,
            border = BorderStroke(1.dp, colors.outlineVariant)
        ) {
            BoxWithConstraints(Modifier.padding(5.dp)) {
                val cell = maxWidth / count
                val glass = Brush.verticalGradient(listOf(
                    lerp(colors.primaryContainer, colors.primary, .09f), colors.primaryContainer))
                Box(Modifier.matchParentSize()) {
                    Box(Modifier.width(cell).fillMaxHeight().graphicsLayer {
                        val x = position.value
                        val stretch = (abs(position.velocity) * .013f).coerceAtMost(.105f)
                        translationX = sign * x * size.width
                        scaleX = 1f + stretch
                        scaleY = 1f - stretch * .7f
                    }.padding(horizontal = 1.dp).background(glass, CircleShape)
                        .border(1.dp, colors.primary.copy(alpha = .28f), CircleShape)
                        .testTag("nav_indicator"))
                }
                Row(Modifier.fillMaxWidth().selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
                    PillDestination(0, active, position.asState(), stringResource(R.string.nav_torrents),
                        DropletIcons.Download, "nav_torrents", onSelectTorrents, badge = hasActiveDownloads)
                    if (exploreLabel != null) PillDestination(1, active, position.asState(), exploreLabel,
                        exploreIcon, "nav_custom_app", onCustomAppClick, onCustomAppLongClick)
                    PillDestination(count - 1, active, position.asState(), stringResource(R.string.nav_settings),
                        DropletIcons.Settings, "nav_settings", onSelectSettings)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RowScope.PillDestination(
    index: Int, active: Int, position: State<Float>, label: String, icon: LucideIcon,
    tag: String, open: () -> Unit, hold: (() -> Unit)? = null, badge: Boolean = false
) {
    val interactions = remember { MutableInteractionSource() }
    val down by interactions.collectIsPressedAsState()
    val press = animateFloatAsState(if (down) .88f else 1f, tween(if (down) 70 else 175), label = "pill_press")
    var taps by remember { mutableIntStateOf(0) }
    val colors = MaterialTheme.colorScheme
    val proximity = (1f - abs(position.value - index)).coerceIn(0f, 1f)
    val ink = lerp(colors.onSurfaceVariant, colors.onPrimaryContainer, proximity)
    Column(
        Modifier.weight(1f).heightIn(min = 56.dp).testTag(tag)
            .semantics { selected = active == index }
            .combinedClickable(interactionSource = interactions, indication = null, role = Role.Tab,
                onLongClick = hold, onClick = { taps++; open() })
            .padding(horizontal = 4.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Box(Modifier.size(26.dp).graphicsLayer {
            translationY = -1.dp.toPx() * proximity
            scaleX = press.value * (1f + .10f * proximity)
            scaleY = scaleX
        }, contentAlignment = Alignment.Center) {
            DropletIcon(icon, contentDescription = null, modifier = Modifier.size(21.dp),
                tint = ink, tapSignal = taps, tapDurationMillis = 280)
            if (badge) Box(Modifier.align(Alignment.TopEnd).size(8.dp)
                .background(DropletThemeTokens.semantic.downloading, CircleShape)
                .border(1.dp, colors.surfaceContainerHigh, CircleShape))
        }
        Text(label, color = ink, style = MaterialTheme.typography.labelMedium,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
