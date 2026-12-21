package com.eclipsevault.droplet.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.eclipsevault.droplet.R
import com.eclipsevault.droplet.ui.icons.DropletIcon
import com.eclipsevault.droplet.ui.icons.DropletIcons
import com.eclipsevault.droplet.ui.icons.LucideIcon
import com.eclipsevault.droplet.ui.theme.DropletThemeTokens
import kotlin.math.roundToInt

@Composable
fun DropletNavigationDock(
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
    val colors = MaterialTheme.colorScheme
    val slots = if (exploreLabel == null) 2 else 3
    val selected = when {
        isSettingsSelected -> slots - 1
        isSearchSelected && exploreLabel != null -> 1
        isTorrentsSelected -> 0
        else -> -1
    }
    var lastSelected by remember { mutableIntStateOf(selected.coerceAtLeast(0)) }
    SideEffect { if (selected >= 0) lastSelected = selected }
    val position = animateFloatAsState((if (selected >= 0) selected else lastSelected).toFloat(),
        androidx.compose.animation.core.spring(dampingRatio = .86f, stiffness = 510f), label = "dock_selection_position")
    Box(modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier.widthIn(max = 410.dp),
            shape = RoundedCornerShape(25.dp),
            color = colors.surfaceContainerHigh.copy(alpha = .98f),
            border = BorderStroke(1.dp, colors.outlineVariant),
            shadowElevation = 10.dp
        ) {
            BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
                val slotWidth = maxWidth / slots
                Box(Modifier.matchParentSize().padding(vertical = 4.dp)) {
                    Box(Modifier.align(Alignment.CenterStart)
                        .offset {
                            val index = position.value.coerceIn(0f, (slots - 1).toFloat())
                            IntOffset((index * slotWidth.toPx() + 2.dp.toPx()).roundToInt(), 0)
                        }
                        .width((slotWidth - 4.dp).coerceAtLeast(0.dp)).fillMaxHeight()
                        .background(colors.primaryContainer, RoundedCornerShape(19.dp))
                        .testTag("nav_indicator"))
                }
                Row(Modifier.fillMaxWidth().selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
                    DockItem(stringResource(R.string.nav_torrents), DropletIcons.Download,
                        isTorrentsSelected, onSelectTorrents, Modifier.weight(1f).testTag("nav_torrents"),
                        showBadge = hasActiveDownloads)
                    if (exploreLabel != null) {
                        DockItem(exploreLabel, exploreIcon, isSearchSelected, onCustomAppClick,
                            Modifier.weight(1f).testTag("nav_custom_app"), onLongClick = onCustomAppLongClick)
                    }
                    DockItem(stringResource(R.string.nav_settings), DropletIcons.Settings,
                        isSettingsSelected, onSelectSettings, Modifier.weight(1f).testTag("nav_settings"))
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DockItem(
    label: String,
    icon: LucideIcon,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
    showBadge: Boolean = false,
    onLongClick: (() -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    var tap by remember { mutableIntStateOf(0) }
    val lift = animateFloatAsState(if (selected) 1f else 0f, tween(210), label = "dock_lift")
    val scale = animateFloatAsState(if (pressed) .92f else 1f,
        tween(if (pressed) 90 else 210, easing = FastOutSlowInEasing), label = "dock_icon_press")
    val tint by animateColorAsState(if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
        tween(190), label = "dock_icon_tint")
    val activate = { tap++; onClick() }
    val gesture = if (onLongClick == null) {
        Modifier.selectable(selected, interactions, indication = null, role = Role.Tab, onClick = activate)
    } else {
        Modifier.semantics { this.selected = selected }.combinedClickable(
            interactionSource = interactions, indication = null, role = Role.Tab,
            onClick = activate, onLongClick = onLongClick
        )
    }
    Column(
        modifier.heightIn(min = 64.dp).then(gesture).padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(Modifier.width(46.dp).height(29.dp).graphicsLayer {
            translationY = -1.5.dp.toPx() * lift.value
            scaleX = scale.value * (1f + .06f * lift.value)
            scaleY = scaleX
        }, contentAlignment = Alignment.Center) {
            DropletIcon(icon, contentDescription = null, modifier = Modifier.size(21.dp),
                tint = tint, tapSignal = tap, tapDurationMillis = 280)
            if (showBadge) {
                Surface(
                    modifier = Modifier.align(Alignment.TopEnd).padding(end = 4.dp).size(9.dp),
                    shape = CircleShape, color = DropletThemeTokens.semantic.downloading,
                    border = BorderStroke(1.dp, colors.surfaceContainerHigh)
                ) {}
            }
        }
        Text(label, color = tint, style = MaterialTheme.typography.labelMedium,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
