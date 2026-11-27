package com.eclipsevault.droplet.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.drawable.toBitmap
import com.eclipsevault.droplet.R
import com.eclipsevault.droplet.core.Formatters
import com.eclipsevault.droplet.core.storage.StorageUtils
import com.eclipsevault.droplet.core.tmdb.TorrentMediaParser
import com.eclipsevault.droplet.core.torrent.ParsedTorrentFilePreview
import com.eclipsevault.droplet.core.torrent.SpeedSample
import com.eclipsevault.droplet.core.torrent.TorrentItemUi
import com.eclipsevault.droplet.core.torrent.TorrentState
import com.eclipsevault.droplet.data.db.CategoryEntity
import com.eclipsevault.droplet.data.settings.TorrentDetailMode
import com.eclipsevault.droplet.ui.InstalledAppItem
import com.eclipsevault.droplet.ui.MagnetMetadataFetchState
import com.eclipsevault.droplet.ui.theme.DropletThemeTokens
import com.eclipsevault.droplet.ui.theme.MonoTelemetryStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

val FLOATING_NAV_FOOTER_DP = 112.dp

@Composable
fun FloatingNavFooterSpacer(modifier: Modifier = Modifier) {
    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .height(FLOATING_NAV_FOOTER_DP)
            .navigationBarsPadding()
    )
}

/**
 * Material Design 3 Expressive animated progress bar.
 * - Smooth spring/tween value transitions.
 * - Subtle animated shimmer wave sweeps across the filled bar ONLY when [isActive] is true.
 * - Smooth indeterminate capsule travel when [indeterminate] is true.
 */
@Composable
fun DropletAnimatedProgressBar(
    progress: Float,
    color: Color,
    isActive: Boolean,
    modifier: Modifier = Modifier,
    height: Dp = 7.dp,
    indeterminate: Boolean = false,
    trackColor: Color = color.copy(alpha = 0.16f)
) {
    val safeTarget = Formatters.safeUnitFloat(progress)
    val animatedProgress by animateFloatAsState(
        targetValue = safeTarget,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "droplet_bar_progress"
    )

    val shimmerPhase: Float = if (isActive || indeterminate) {
        val infinite = rememberInfiniteTransition(label = "progress_energy")
        val anim by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "progress_shimmer"
        )
        anim
    } else {
        0f
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val radius = CornerRadius(h / 2f, h / 2f)

        // Track background
        drawRoundRect(
            color = trackColor,
            topLeft = Offset.Zero,
            size = size,
            cornerRadius = radius
        )

        if (indeterminate) {
            val segW = (w * 0.36f).coerceAtLeast(h)
            val travel = w + segW
            val startX = -segW + shimmerPhase * travel
            val clampedLeft = startX.coerceIn(0f, w)
            val clampedRight = (startX + segW).coerceIn(0f, w)
            val drawW = (clampedRight - clampedLeft).coerceAtLeast(0f)
            if (drawW > 0f) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            color.copy(alpha = 0.72f),
                            color,
                            color.copy(alpha = 0.72f)
                        ),
                        startX = clampedLeft,
                        endX = clampedRight
                    ),
                    topLeft = Offset(clampedLeft, 0f),
                    size = Size(drawW, h),
                    cornerRadius = radius
                )
            }
            return@Canvas
        }

        val fillW = (w * animatedProgress).coerceIn(0f, w)
        if (fillW > 0.5f) {
            drawRoundRect(
                color = color,
                topLeft = Offset.Zero,
                size = Size(fillW, h),
                cornerRadius = radius
            )

            if (isActive && fillW > h * 1.5f) {
                // Animated energy pulse gliding along the active download/checking bar
                val waveSpan = (w * 0.28f).coerceAtLeast(h * 2f)
                val pulseCenter = -waveSpan + shimmerPhase * (fillW + waveSpan * 2f)
                val sheenStart = (pulseCenter - waveSpan * 0.5f).coerceIn(0f, fillW)
                val sheenEnd = (pulseCenter + waveSpan * 0.5f).coerceIn(0f, fillW)
                val sheenW = sheenEnd - sheenStart
                if (sheenW > 1f) {
                    val pulseAlpha = 0.34f + 0.14f * sin(shimmerPhase * 2f * PI.toFloat())
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = pulseAlpha),
                                Color.Transparent
                            ),
                            startX = sheenStart,
                            endX = sheenEnd
                        ),
                        topLeft = Offset(sheenStart, 0f),
                        size = Size(sheenW, h),
                        cornerRadius = radius
                    )
                }
            }
        }

        // M3 Expressive end-stop indicator dot on determinate tracks that aren't complete
        if (animatedProgress < 0.985f && w > h * 3f) {
            val dotRadius = (h * 0.24f).coerceAtLeast(1.5f)
            drawCircle(
                color = color.copy(alpha = 0.65f),
                radius = dotRadius,
                center = Offset(w - h * 0.5f, h / 2f)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FloatingPillNavBar(
    isTorrentsSelected: Boolean,
    isSettingsSelected: Boolean,
    activeDownloadCount: Int,
    customAppLabel: String,
    customAppPackage: String,
    installedApps: List<InstalledAppItem>,
    onSelectTorrents: () -> Unit,
    onCustomAppClick: () -> Unit,
    onCustomAppLongClick: () -> Unit,
    onSelectSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val customAppItem = remember(customAppPackage, installedApps) {
        installedApps.firstOrNull { it.packageName == customAppPackage }
    }
    val customAppBitmap = remember(customAppItem) {
        customAppItem?.icon?.let { runCatching { it.toBitmap(64, 64).asImageBitmap() }.getOrNull() }
    }
    val semantic = DropletThemeTokens.semantic

    // Transparent wrapper so scrolling content remains clearly visible around the floating pill
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Transparent)
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 420.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f),
            tonalElevation = 6.dp,
            shadowElevation = 12.dp,
            border = BorderStroke(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                PillNavItem(
                    label = stringResource(R.string.nav_torrents),
                    selected = isTorrentsSelected,
                    badgeCount = activeDownloadCount,
                    badgeColor = semantic.downloading,
                    onClick = onSelectTorrents,
                    onLongClick = null,
                    modifier = Modifier.weight(1f).testTag("nav_torrents")
                ) { tint ->
                    Icon(
                        imageVector = if (isTorrentsSelected) Icons.Filled.Download else Icons.Outlined.Download,
                        contentDescription = stringResource(R.string.nav_torrents),
                        tint = tint,
                        modifier = Modifier.size(22.dp)
                    )
                }

                PillNavItem(
                    label = if (customAppPackage.isNotBlank()) customAppLabel else "Set App",
                    selected = false,
                    badgeCount = 0,
                    badgeColor = semantic.downloading,
                    onClick = onCustomAppClick,
                    onLongClick = onCustomAppLongClick,
                    modifier = Modifier.weight(1f).testTag("nav_custom_app")
                ) { tint ->
                    if (customAppBitmap != null) {
                        Image(
                            bitmap = customAppBitmap,
                            contentDescription = customAppLabel,
                            modifier = Modifier
                                .size(22.dp)
                                .clip(RoundedCornerShape(6.dp))
                        )
                    } else {
                        Icon(
                            imageVector = if (customAppPackage.isNotBlank()) Icons.Default.OpenInNew else Icons.Default.Apps,
                            contentDescription = "Custom app shortcut",
                            tint = tint,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                PillNavItem(
                    label = stringResource(R.string.nav_settings),
                    selected = isSettingsSelected,
                    badgeCount = 0,
                    badgeColor = semantic.downloading,
                    onClick = onSelectSettings,
                    onLongClick = null,
                    modifier = Modifier.weight(1f).testTag("nav_settings")
                ) { tint ->
                    Icon(
                        imageVector = if (isSettingsSelected) Icons.Filled.Settings else Icons.Outlined.Settings,
                        contentDescription = stringResource(R.string.nav_settings),
                        tint = tint,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PillNavItem(
    label: String,
    selected: Boolean,
    badgeCount: Int,
    badgeColor: Color,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    iconContent: @Composable (Color) -> Unit
) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            Color.Transparent
        },
        animationSpec = tween(180, easing = FastOutSlowInEasing),
        label = "pill_bg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(180, easing = FastOutSlowInEasing),
        label = "pill_fg"
    )
    val itemScale by animateFloatAsState(
        targetValue = if (selected) 1.02f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "pill_scale"
    )

    Surface(
        modifier = modifier
            .scale(itemScale)
            .clip(CircleShape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        shape = CircleShape,
        color = bgColor
    ) {
        Row(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                iconContent(contentColor)
                if (badgeCount > 0) {
                    Surface(
                        color = badgeColor,
                        shape = CircleShape,
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.surfaceContainerHigh),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(9.dp)
                    ) {}
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun torrentStateColor(state: TorrentState): Color {
    val semantic = DropletThemeTokens.semantic
    return when (state) {
        TorrentState.DOWNLOADING, TorrentState.ALLOCATING -> semantic.downloading
        TorrentState.SEEDING, TorrentState.FINISHED -> semantic.seeding
        TorrentState.PAUSED -> semantic.paused
        TorrentState.CHECKING, TorrentState.METADATA -> semantic.checking
        TorrentState.QUEUED -> semantic.queued
        TorrentState.ERROR -> semantic.error
    }
}

@Composable
fun torrentStateTextColor(state: TorrentState): Color {
    val semantic = DropletThemeTokens.semantic
    return when (state) {
        TorrentState.DOWNLOADING, TorrentState.ALLOCATING -> semantic.downloadingOnContainer
        TorrentState.SEEDING, TorrentState.FINISHED -> semantic.seedingOnContainer
        TorrentState.PAUSED -> semantic.pausedOnContainer
        TorrentState.CHECKING, TorrentState.METADATA -> semantic.checkingOnContainer
        TorrentState.QUEUED -> semantic.queuedOnContainer
        TorrentState.ERROR -> semantic.errorOnContainer
    }
}

@Composable
fun TorrentStateBadge(state: TorrentState, modifier: Modifier = Modifier) {
    val dotColor = torrentStateColor(state)
    val textColor = torrentStateTextColor(state)
    Surface(
        modifier = modifier,
        color = dotColor.copy(alpha = 0.14f),
        shape = CircleShape
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(modifier = Modifier.size(7.dp), shape = CircleShape, color = dotColor) {}
            Text(
                text = state.label,
                style = MaterialTheme.typography.labelSmall,
                color = textColor,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TorrentCard(
    item: TorrentItemUi,
    compactMode: Boolean,
    isSelected: Boolean,
    isActiveDetail: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onTogglePause: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = DropletThemeTokens.semantic
    val stateColor = torrentStateColor(item.state)
    val stateTextColor = torrentStateTextColor(item.state)
    val safeProgress = Formatters.safeUnitFloat(item.progress)
    val isActiveTransfer = item.state == TorrentState.DOWNLOADING ||
        item.state == TorrentState.CHECKING ||
        item.state == TorrentState.METADATA ||
        item.state == TorrentState.ALLOCATING
    val isIndeterminate = (item.state == TorrentState.METADATA || item.state == TorrentState.ALLOCATING) &&
        safeProgress <= 0.001f

    val cardScale by animateFloatAsState(
        targetValue = if (isSelected) 0.982f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "card_select_scale"
    )
    val containerColor by animateColorAsState(
        targetValue = when {
            isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
            isActiveDetail -> MaterialTheme.colorScheme.surfaceContainerHigh
            else -> MaterialTheme.colorScheme.surfaceContainerLow
        },
        animationSpec = tween(160),
        label = "card_bg"
    )
    val border = when {
        isSelected -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        isActiveDetail -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f))
        else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .scale(cardScale)
            .testTag("torrent_card_${item.infoHash}")
            .clip(MaterialTheme.shapes.medium)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = border,
        elevation = CardDefaults.cardElevation(defaultElevation = if (isSelected) 3.dp else 0.5.dp)
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = 16.dp,
                vertical = if (compactMode) 11.dp else 15.dp
            )
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AnimatedVisibility(
                    visible = isSelected,
                    enter = fadeIn() + scaleIn(),
                    exit = fadeOut() + scaleOut()
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = if (compactMode) 1 else 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!compactMode) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            TorrentStateBadge(state = item.state)
                            if (item.queuePosition >= 0) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    shape = CircleShape
                                ) {
                                    Text(
                                        text = "#${item.queuePosition + 1}",
                                        style = MonoTelemetryStyle,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    )
                                }
                            }
                            if (item.category.isNotBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.tertiaryContainer,
                                    shape = CircleShape
                                ) {
                                    Text(
                                        text = item.category,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                            if (item.forceStart) {
                                Surface(
                                    color = semantic.downloading.copy(alpha = 0.16f),
                                    shape = CircleShape
                                ) {
                                    Text(
                                        text = "FORCE",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = semantic.downloadingOnContainer,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    )
                                }
                            }
                            if (item.superSeeding) {
                                Surface(
                                    color = semantic.seeding.copy(alpha = 0.16f),
                                    shape = CircleShape
                                ) {
                                    Text(
                                        text = "SUPER",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = semantic.seedingOnContainer,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    )
                                }
                            }
                            if (item.sequential) {
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    shape = CircleShape
                                ) {
                                    Text(
                                        text = "SEQ",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))
                val isPaused = item.state == TorrentState.PAUSED
                Surface(
                    color = if (isPaused) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        stateColor.copy(alpha = 0.14f)
                    },
                    shape = CircleShape
                ) {
                    IconButton(
                        onClick = onTogglePause,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(44.dp)
                            .testTag("toggle_pause_${item.infoHash}")
                    ) {
                        Icon(
                            imageVector = if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                            contentDescription = if (isPaused) "Resume ${item.name}" else "Pause ${item.name}",
                            tint = if (isPaused) MaterialTheme.colorScheme.onPrimaryContainer else stateTextColor
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(if (compactMode) 8.dp else 12.dp))

            DropletAnimatedProgressBar(
                progress = safeProgress,
                color = stateColor,
                isActive = isActiveTransfer,
                indeterminate = isIndeterminate,
                height = if (compactMode) 6.dp else 7.dp
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val pct = String.format(Locale.US, "%.1f%%", safeProgress * 100f)
                Text(
                    text = "${Formatters.formatBytes(item.downloadedBytes)} / ${Formatters.formatBytes(item.totalSizeBytes)} ($pct)",
                    style = MonoTelemetryStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (item.state == TorrentState.DOWNLOADING) {
                    Text(
                        text = "ETA ${Formatters.formatEta(item.etaSeconds)}",
                        style = MonoTelemetryStyle,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else {
                    Text(
                        text = "R ${String.format(Locale.US, "%.2f", Formatters.safeNonNegFloat(item.ratio))}",
                        style = MonoTelemetryStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (!compactMode) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.ArrowDownward,
                                contentDescription = "Download speed",
                                modifier = Modifier.size(14.dp),
                                tint = semantic.downloadingOnContainer
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = Formatters.formatSpeed(item.downloadSpeedBytes),
                                style = MonoTelemetryStyle,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.ArrowUpward,
                                contentDescription = "Upload speed",
                                modifier = Modifier.size(14.dp),
                                tint = semantic.seedingOnContainer
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = Formatters.formatSpeed(item.uploadSpeedBytes),
                                style = MonoTelemetryStyle,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    Text(
                        text = "S:${item.connectedSeeds}/${item.totalSeeds} • P:${item.connectedPeers}/${item.totalPeers}",
                        style = MonoTelemetryStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            AnimatedVisibility(visible = !item.errorMessage.isNullOrBlank()) {
                Column {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = item.errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SpeedSparklineChart(
    samples: List<SpeedSample>,
    modifier: Modifier = Modifier
) {
    val semantic = DropletThemeTokens.semantic
    val downColor = semantic.downloading
    val upColor = semantic.seeding
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(140.dp)
            .clip(RoundedCornerShape(16.dp))
    ) {
        if (samples.size < 2) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.surfaceContainer
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "Collecting live session throughput...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.55f)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    if (w <= 0f || h <= 0f) return@Canvas
                    val maxRate = samples.maxOf { maxOf(it.downloadBytesPerSec, it.uploadBytesPerSec) }
                        .coerceAtLeast(1024L).toFloat()
                    val padV = 12f
                    val usableH = (h - padV * 2f).coerceAtLeast(1f)

                    for (i in 1..3) {
                        val y = padV + usableH * (i / 4f)
                        drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                    }

                    val stepX = w / (samples.size - 1).coerceAtLeast(1)
                    val downPath = Path()
                    val downFill = Path()
                    val upPath = Path()

                    samples.forEachIndexed { idx, s ->
                        val x = idx * stepX
                        val downY = padV + usableH * (1f - (s.downloadBytesPerSec / maxRate))
                        val upY = padV + usableH * (1f - (s.uploadBytesPerSec / maxRate))
                        if (idx == 0) {
                            downPath.moveTo(x, downY)
                            downFill.moveTo(x, h)
                            downFill.lineTo(x, downY)
                            upPath.moveTo(x, upY)
                        } else {
                            downPath.lineTo(x, downY)
                            downFill.lineTo(x, downY)
                            upPath.lineTo(x, upY)
                        }
                    }
                    downFill.lineTo((samples.size - 1) * stepX, h)
                    downFill.close()

                    drawPath(
                        path = downFill,
                        brush = Brush.verticalGradient(
                            listOf(downColor.copy(alpha = 0.28f), Color.Transparent)
                        )
                    )
                    drawPath(
                        path = downPath,
                        color = downColor,
                        style = Stroke(width = 4f, cap = StrokeCap.Round)
                    )
                    drawPath(
                        path = upPath,
                        color = upColor,
                        style = Stroke(width = 3f, cap = StrokeCap.Round)
                    )
                }
            }
        }
    }
}

@Composable
fun PieceMapGrid(
    pieces: List<Boolean>,
    availability: List<Int> = emptyList(),
    modifier: Modifier = Modifier
) {
    val filled = DropletThemeTokens.semantic.seeding
    val rareColor = DropletThemeTokens.semantic.checking
    val abundantColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
    val missing = MaterialTheme.colorScheme.surfaceContainerHighest
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 120.dp, max = 260.dp)
    ) {
        if (pieces.isEmpty() || size.width <= 0f || size.height <= 0f) return@Canvas
        val cols = 32
        val gap = 3f
        val cell = ((size.width - gap * (cols - 1)) / cols).coerceAtLeast(4f)
        pieces.forEachIndexed { idx, complete ->
            val col = idx % cols
            val row = idx / cols
            val x = col * (cell + gap)
            val y = row * (cell + gap)
            if (y + cell <= size.height) {
                val cellColor = when {
                    complete -> filled
                    idx < availability.size && availability[idx] >= 3 -> abundantColor
                    idx < availability.size && availability[idx] > 0 -> rareColor
                    else -> missing
                }
                drawRoundRect(
                    color = cellColor,
                    topLeft = Offset(x, y),
                    size = Size(cell, cell),
                    cornerRadius = CornerRadius(3f, 3f)
                )
            }
        }
    }
}

@Composable
fun AddMagnetDialog(
    initialInput: String,
    defaultSavePath: String,
    defaultSequential: Boolean,
    categories: List<CategoryEntity> = emptyList(),
    onScanQrClick: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onConfirm: (
        magnetOrUrl: String,
        savePath: String,
        name: String,
        sequential: Boolean,
        startNow: Boolean,
        selectFilesFirst: Boolean,
        category: String,
        skipHashCheck: Boolean
    ) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var magnetText by remember(initialInput) { mutableStateOf(initialInput) }
    var savePath by remember(defaultSavePath) { mutableStateOf(defaultSavePath) }
    var pathManuallyEdited by remember { mutableStateOf(false) }
    var customName by remember { mutableStateOf("") }
    var sequential by remember { mutableStateOf(defaultSequential) }
    var startImmediately by remember { mutableStateOf(true) }
    var selectFilesFirst by remember { mutableStateOf(false) }
    var selectedCategory by remember { mutableStateOf("") }
    var skipHashCheck by remember { mutableStateOf(false) }
    var showFolderPicker by remember { mutableStateOf(false) }

    val safFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            StorageUtils.takePersistableTreePermission(context, treeUri)
            savePath = StorageUtils.resolveTreeUriToPosixPath(context, treeUri) ?: treeUri.toString()
            pathManuallyEdited = true
        }
    }

    val batchLines = remember(magnetText) {
        magnetText.lines().count { it.isNotBlank() }
    }
    val trimmedInput = magnetText.trim()
    val isRemoteUrl = batchLines <= 1 && (trimmedInput.startsWith("http://", ignoreCase = true) ||
        trimmedInput.startsWith("https://", ignoreCase = true))
    val isBatch = batchLines > 1

    val savePathDisplay = remember(savePath) {
        if (savePath.startsWith("content://")) {
            "SAF: ${StorageUtils.getSafTreeDisplayName(context, savePath)}"
        } else {
            val free = StorageUtils.getStorageFreeSpaceBytes(savePath)
            if (free >= 0L) "Free space: ${Formatters.formatBytes(free)}" else "Path will be created if needed"
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        icon = {
            Icon(
                imageVector = Icons.Default.Link,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = "Add Torrent Link or URL",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = magnetText,
                    onValueChange = { magnetText = it },
                    label = { Text("Magnet URI, .torrent URL, or InfoHash") },
                    placeholder = { Text("magnet:?xt=... (one per line for batch)") },
                    trailingIcon = {
                        Row {
                            if (onScanQrClick != null) {
                                IconButton(onClick = onScanQrClick, modifier = Modifier.testTag("add_magnet_qr_btn")) {
                                    Icon(Icons.Default.QrCodeScanner, contentDescription = "Scan magnet QR")
                                }
                            }
                            IconButton(onClick = {
                                clipboard.getText()?.text?.let { magnetText = it }
                            }) {
                                Icon(Icons.Default.ContentPaste, contentDescription = "Paste from clipboard")
                            }
                        }
                    },
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("magnet_input")
                )

                if (isBatch) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Batch mode: $batchLines links detected (1 per line)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                if (!isBatch) {
                    OutlinedTextField(
                        value = customName,
                        onValueChange = { customName = it },
                        label = { Text("Custom name (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    OutlinedTextField(
                        value = savePath,
                        onValueChange = {
                            savePath = it
                            pathManuallyEdited = true
                        },
                        label = { Text("Save directory") },
                        singleLine = true,
                        trailingIcon = {
                            IconButton(
                                onClick = { showFolderPicker = true },
                                modifier = Modifier.testTag("add_magnet_browse_folder_btn")
                            ) {
                                Icon(Icons.Default.FolderOpen, contentDescription = "Browse save folder")
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = savePathDisplay,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                }

                if (categories.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Category", style = MaterialTheme.typography.labelMedium)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                FilterChip(
                                    selected = selectedCategory.isBlank(),
                                    onClick = { selectedCategory = "" },
                                    label = { Text("None") }
                                )
                            }
                            items(categories, key = { it.name }) { cat ->
                                FilterChip(
                                    selected = selectedCategory.equals(cat.name, ignoreCase = true),
                                    onClick = {
                                        selectedCategory = cat.name
                                        if (!pathManuallyEdited && cat.savePath.isNotBlank()) {
                                            savePath = cat.savePath
                                        }
                                    },
                                    label = { Text(cat.name) }
                                )
                            }
                        }
                    }
                }

                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Sequential download", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = sequential, onCheckedChange = { sequential = it })
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Start immediately", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = startImmediately, onCheckedChange = { startImmediately = it })
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Skip initial hash check (fast resume)", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = skipHashCheck, onCheckedChange = { skipHashCheck = it })
                        }
                        if (!isRemoteUrl && !isBatch) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectFilesFirst = !selectFilesFirst }
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text("Select files before downloading", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        text = "Load file list from peers first without downloading payload",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = selectFilesFirst,
                                    onCheckedChange = { selectFilesFirst = it },
                                    modifier = Modifier.testTag("magnet_select_files_switch")
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!isRemoteUrl && !isBatch && !selectFilesFirst) {
                    FilledTonalButton(
                        onClick = {
                            onConfirm(
                                magnetText,
                                savePath,
                                customName,
                                sequential,
                                startImmediately,
                                true,
                                selectedCategory,
                                skipHashCheck
                            )
                        },
                        enabled = trimmedInput.isNotBlank(),
                        modifier = Modifier.testTag("select_files_magnet")
                    ) {
                        Icon(Icons.Default.Checklist, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Pick Files")
                    }
                }
                Button(
                    onClick = {
                        onConfirm(
                            magnetText,
                            savePath,
                            customName,
                            sequential,
                            startImmediately,
                            selectFilesFirst && !isBatch,
                            selectedCategory,
                            skipHashCheck
                        )
                    },
                    modifier = Modifier.testTag("confirm_add_magnet")
                ) {
                    Text(
                        when {
                            isBatch -> "Queue $batchLines"
                            selectFilesFirst && !isRemoteUrl -> "Inspect Files"
                            else -> "Add"
                        }
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )

    if (showFolderPicker) {
        FolderPickerDialog(
            initialPath = savePath,
            onSelectPosixPath = { chosen ->
                savePath = chosen
                pathManuallyEdited = true
                showFolderPicker = false
            },
            onLaunchSystemSafPicker = { safFolderLauncher.launch(null) },
            onDismiss = { showFolderPicker = false }
        )
    }
}

@Composable
fun FetchingMagnetMetadataDialog(
    state: MagnetMetadataFetchState,
    onCancel: () -> Unit,
    onAddAllWithoutWaiting: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = false),
        modifier = Modifier.testTag("fetching_magnet_metadata_dialog"),
        title = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AnimatedDropletEmblemVector(modifier = Modifier.size(52.dp))
                Text(
                    text = "Loading Torrent File List",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = state.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                DropletAnimatedProgressBar(
                    progress = 0f,
                    color = MaterialTheme.colorScheme.primary,
                    isActive = true,
                    indeterminate = true,
                    height = 7.dp
                )
                Text(
                    text = "Connecting via DHT, PeX, and trackers to fetch the file list. Zero payload data is downloaded before you choose files.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            FilledTonalButton(
                onClick = onAddAllWithoutWaiting,
                modifier = Modifier.testTag("skip_wait_add_all_btn")
            ) {
                Text("Queue All Now")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onCancel,
                modifier = Modifier.testTag("cancel_magnet_fetch_btn")
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun TorrentPreviewDialog(
    preview: ParsedTorrentFilePreview,
    defaultSavePath: String,
    stagingPath: String,
    defaultSequential: Boolean,
    initialStartNow: Boolean = true,
    categories: List<CategoryEntity> = emptyList(),
    initialCategory: String = "",
    onDismiss: () -> Unit,
    onConfirm: (
        savePath: String,
        selectedIndices: Set<Int>,
        sequential: Boolean,
        startNow: Boolean,
        category: String,
        skipHashCheck: Boolean
    ) -> Unit
) {
    val context = LocalContext.current
    var savePath by remember(preview.infoHash) { mutableStateOf(defaultSavePath) }
    var pathManuallyEdited by remember(preview.infoHash) { mutableStateOf(false) }
    var sequential by remember(preview.infoHash) { mutableStateOf(defaultSequential) }
    var startImmediately by remember(preview.infoHash) { mutableStateOf(initialStartNow) }
    var selectedCategory by remember(preview.infoHash) { mutableStateOf(initialCategory) }
    var skipHashCheck by remember(preview.infoHash) { mutableStateOf(false) }
    var fileQuery by remember(preview.infoHash) { mutableStateOf("") }
    var selectedIndices by remember(preview.infoHash) {
        mutableStateOf(preview.files.map { it.index }.toSet())
    }
    var showFolderPicker by remember { mutableStateOf(false) }

    val safFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            StorageUtils.takePersistableTreePermission(context, treeUri)
            savePath = StorageUtils.resolveTreeUriToPosixPath(context, treeUri) ?: treeUri.toString()
            pathManuallyEdited = true
        }
    }

    val hasVideos = remember(preview.files) {
        preview.files.any { TorrentMediaParser.isVideoFile(it.path.ifBlank { it.name }) }
    }
    val visibleFiles = remember(preview.files, fileQuery) {
        if (fileQuery.isBlank()) preview.files
        else preview.files.filter {
            it.name.contains(fileQuery, ignoreCase = true) ||
                it.path.contains(fileQuery, ignoreCase = true)
        }
    }
    val selectedBytes = remember(preview.files, selectedIndices) {
        preview.files.filter { selectedIndices.contains(it.index) }.sumOf { it.sizeBytes }
    }
    val storagePreview by produceState(initialValue = (-1L to false), savePath, stagingPath) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val direct = if (savePath.startsWith("content://")) {
                StorageUtils.resolveTreeUriToPosixPath(context, savePath)
            } else savePath
            StorageUtils.getStorageFreeSpaceBytes(direct ?: stagingPath) to (direct == null)
        }
    }
    val (freeBytes, usesStaging) = storagePreview
    val lowSpaceWarning = freeBytes in 0L until selectedBytes

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("torrent_file_selection_dialog"),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = CircleShape
                    ) {
                        Text(
                            text = if (preview.isStagedMagnet) "Magnet Files" else ".torrent Files",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Text(
                        text = "${preview.files.size} file(s)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = preview.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Selected ${Formatters.formatBytes(selectedBytes)} / ${Formatters.formatBytes(preview.totalSizeBytes)}",
                    style = MonoTelemetryStyle,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = savePath,
                    onValueChange = {
                        savePath = it
                        pathManuallyEdited = true
                    },
                    label = { Text("Download path") },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(onClick = { showFolderPicker = true }) {
                            Icon(Icons.Default.FolderOpen, contentDescription = "Browse folder")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                if (savePath.startsWith("content://")) {
                    Text(
                        text = "SAF destination: ${StorageUtils.getSafTreeDisplayName(context, savePath)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else if (freeBytes >= 0L) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (lowSpaceWarning) {
                            Icon(
                                Icons.Default.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        Text(
                            text = if (lowSpaceWarning) {
                                "Low free space: ${Formatters.formatBytes(freeBytes)} available (< ${Formatters.formatBytes(selectedBytes)})"
                            } else {
                                "Free space: ${Formatters.formatBytes(freeBytes)}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (lowSpaceWarning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (usesStaging) {
                    Text(
                        "This folder needs a copy after download. Keep ${Formatters.formatBytes(selectedBytes)} free in both storage locations.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (categories.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            FilterChip(
                                selected = selectedCategory.isBlank(),
                                onClick = { selectedCategory = "" },
                                label = { Text("No Category") }
                            )
                        }
                        items(categories, key = { it.name }) { cat ->
                            FilterChip(
                                selected = selectedCategory.equals(cat.name, ignoreCase = true),
                                onClick = {
                                    selectedCategory = cat.name
                                    if (!pathManuallyEdited && cat.savePath.isNotBlank()) {
                                        savePath = cat.savePath
                                    }
                                },
                                label = { Text(cat.name) }
                            )
                        }
                    }
                }

                if (preview.files.size > 4) {
                    OutlinedTextField(
                        value = fileQuery,
                        onValueChange = { fileQuery = it },
                        placeholder = { Text("Filter files by name...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        trailingIcon = {
                            if (fileQuery.isNotEmpty()) {
                                IconButton(onClick = { fileQuery = "" }) {
                                    Icon(Icons.Default.Close, contentDescription = "Clear filter", modifier = Modifier.size(18.dp))
                                }
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    item {
                        FilterChip(
                            selected = selectedIndices.size == preview.files.size,
                            onClick = { selectedIndices = preview.files.map { it.index }.toSet() },
                            label = { Text("All (${preview.files.size})") },
                            modifier = Modifier.testTag("select_all_preview_files")
                        )
                    }
                    item {
                        FilterChip(
                            selected = selectedIndices.isEmpty(),
                            onClick = { selectedIndices = emptySet() },
                            label = { Text("None") },
                            modifier = Modifier.testTag("select_none_preview_files")
                        )
                    }
                    if (hasVideos) {
                        item {
                            val videoIndices = preview.files
                                .filter { TorrentMediaParser.isVideoFile(it.path.ifBlank { it.name }) }
                                .map { it.index }
                                .toSet()
                            FilterChip(
                                selected = selectedIndices == videoIndices && videoIndices.isNotEmpty(),
                                onClick = { selectedIndices = videoIndices },
                                label = { Text("Videos (${videoIndices.size})") },
                                modifier = Modifier.testTag("select_video_preview_files")
                            )
                        }
                    }
                    if (preview.files.size > 1) {
                        item {
                            val mainFile = preview.files.maxByOrNull { it.sizeBytes }?.index
                            FilterChip(
                                selected = mainFile != null && selectedIndices == setOf(mainFile),
                                onClick = {
                                    if (mainFile != null) selectedIndices = setOf(mainFile)
                                },
                                label = { Text("Largest") }
                            )
                        }
                    }
                }

                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 190.dp),
                        contentPadding = PaddingValues(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(visibleFiles, key = { it.index }) { file ->
                            val checked = selectedIndices.contains(file.index)
                            val folder = file.path.substringBeforeLast('/', "").takeIf { it != file.path && it.isNotBlank() }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (checked) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
                                } else {
                                    Color.Transparent
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        selectedIndices = if (checked) {
                                            selectedIndices - file.index
                                        } else {
                                            selectedIndices + file.index
                                        }
                                    }
                                    .testTag("preview_file_row_${file.index}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = { isChecked ->
                                            selectedIndices = if (isChecked) {
                                                selectedIndices + file.index
                                            } else {
                                                selectedIndices - file.index
                                            }
                                        },
                                        modifier = Modifier.testTag("preview_file_checkbox_${file.index}")
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = file.name,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = if (checked) FontWeight.Medium else FontWeight.Normal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = buildString {
                                                append(Formatters.formatBytes(file.sizeBytes))
                                                if (!folder.isNullOrBlank()) {
                                                    append(" • ")
                                                    append(folder)
                                                }
                                            },
                                            style = MonoTelemetryStyle,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Sequential download", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = sequential, onCheckedChange = { sequential = it })
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Start immediately", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = startImmediately, onCheckedChange = { startImmediately = it })
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Skip initial hash check", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = skipHashCheck, onCheckedChange = { skipHashCheck = it })
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(savePath, selectedIndices, sequential, startImmediately, selectedCategory, skipHashCheck)
                },
                enabled = selectedIndices.isNotEmpty(),
                modifier = Modifier.testTag("confirm_add_torrent_file")
            ) {
                Text(
                    if (startImmediately) {
                        "Download (${selectedIndices.size})"
                    } else {
                        "Add Paused (${selectedIndices.size})"
                    }
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )

    if (showFolderPicker) {
        FolderPickerDialog(
            initialPath = savePath,
            onSelectPosixPath = { chosen ->
                savePath = chosen
                pathManuallyEdited = true
                showFolderPicker = false
            },
            onLaunchSystemSafPicker = { safFolderLauncher.launch(null) },
            onDismiss = { showFolderPicker = false }
        )
    }
}

@Composable
fun ConfirmDeleteTorrentDialog(
    count: Int,
    onDismiss: () -> Unit,
    onConfirm: (deleteFiles: Boolean) -> Unit
) {
    var deleteFiles by remember { mutableStateOf(false) }
    val errorColor = DropletThemeTokens.semantic.error

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        icon = { Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = errorColor) },
        title = { Text(if (count == 1) "Remove torrent?" else "Remove $count torrents?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Choose whether to keep downloaded files on device storage or permanently delete them.")
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.small)
                        .clickable { deleteFiles = !deleteFiles }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Checkbox(checked = deleteFiles, onCheckedChange = { deleteFiles = it })
                        Text("Also delete downloaded data", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(deleteFiles) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier.testTag("confirm_delete_torrent")
            ) {
                Text("Remove")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun CustomAppPickerDialog(
    apps: List<InstalledAppItem>,
    currentPackage: String,
    onDismiss: () -> Unit,
    onSelectApp: (InstalledAppItem) -> Unit,
    onClearApp: () -> Unit
) {
    var search by remember { mutableStateOf("") }
    val filtered = remember(apps, search) {
        if (search.isBlank()) apps
        else apps.filter {
            it.label.contains(search, ignoreCase = true) ||
                it.packageName.contains(search, ignoreCase = true)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text("Choose Nav Bar App Shortcut") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Tap the middle nav pill button anytime to launch your chosen app. Long-press it to change.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Search installed apps...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (search.isNotEmpty()) {
                            IconButton(onClick = { search = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear")
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (filtered.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No matching launchable apps found",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(filtered, key = { it.packageName }) { appItem ->
                            val bitmap = remember(appItem.packageName) {
                                appItem.icon?.let { runCatching { it.toBitmap(72, 72).asImageBitmap() }.getOrNull() }
                            }
                            val selected = appItem.packageName == currentPackage
                            Surface(
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSelectApp(appItem) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (bitmap != null) {
                                        Image(
                                            bitmap = bitmap,
                                            contentDescription = appItem.label,
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                        )
                                    } else {
                                        Icon(Icons.Default.Apps, contentDescription = null, modifier = Modifier.size(34.dp))
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(appItem.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            appItem.packageName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (selected) {
                                        Icon(Icons.Default.CheckCircle, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (currentPackage.isNotBlank()) {
                TextButton(onClick = onClearApp) {
                    Text("Reset")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun QuickBandwidthDialog(
    currentDownKiB: Int,
    currentUpKiB: Int,
    onDismiss: () -> Unit,
    onApply: (downKiB: Int, upKiB: Int) -> Unit
) {
    var downText by remember { mutableStateOf(currentDownKiB.toString()) }
    var upText by remember { mutableStateOf(currentUpKiB.toString()) }
    val presets = listOf(0 to "∞", 256 to "256K", 1024 to "1M", 5120 to "5M")

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        icon = { Icon(Icons.Default.Speed, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("Global Bandwidth Throttle") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Set session download and upload speed limits (0 = unlimited).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = downText,
                    onValueChange = { downText = it.filter(Char::isDigit) },
                    label = { Text("Download cap (KiB/s)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.forEach { (kib, label) ->
                        FilterChip(
                            selected = downText.toIntOrNull() == kib,
                            onClick = { downText = kib.toString() },
                            label = { Text(label) }
                        )
                    }
                }
                OutlinedTextField(
                    value = upText,
                    onValueChange = { upText = it.filter(Char::isDigit) },
                    label = { Text("Upload cap (KiB/s)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.forEach { (kib, label) ->
                        FilterChip(
                            selected = upText.toIntOrNull() == kib,
                            onClick = { upText = kib.toString() },
                            label = { Text(label) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onApply(downText.toIntOrNull() ?: 0, upText.toIntOrNull() ?: 0)
            }) {
                Text("Apply")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun DetailModeOnboardingDialog(
    initialMode: TorrentDetailMode,
    onConfirm: (TorrentDetailMode) -> Unit
) {
    var selectedMode by remember { mutableStateOf(initialMode) }

    AlertDialog(
        onDismissRequest = {},
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        modifier = Modifier.testTag("onboarding_mode_dialog"),
        title = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AnimatedDropletEmblemVector(modifier = Modifier.size(64.dp))
                Text(
                    text = "Welcome to Droplet",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Choose your Default Torrent Detail Page Mode. You can change this anytime later in Settings.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TorrentDetailMode.entries.forEach { mode ->
                    val isSelected = selectedMode == mode
                    val icon = if (mode == TorrentDetailMode.MEDIA) Icons.Default.Movie else Icons.Default.Dns
                    val desc = if (mode == TorrentDetailMode.MEDIA) {
                        "Fetches movie & TV posters, synopsis, ratings, and unlocks the Series Episodes page via TMDB."
                    } else {
                        "Displays clean BitTorrent swarm telemetry, files, trackers, peers & pieces without TMDB lookups."
                    }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        border = BorderStroke(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { selectedMode = mode }
                            .testTag("onboarding_mode_${mode.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = { selectedMode = mode }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = mode.label,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = desc,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selectedMode) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("onboarding_mode_confirm")
            ) {
                Text("Continue with ${selectedMode.label}")
            }
        }
    )
}
