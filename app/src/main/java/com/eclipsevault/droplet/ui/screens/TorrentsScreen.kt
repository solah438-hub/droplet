package com.eclipsevault.droplet.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eclipsevault.droplet.R
import com.eclipsevault.droplet.core.Formatters
import com.eclipsevault.droplet.core.tmdb.TmdbEpisodeUi
import com.eclipsevault.droplet.core.tmdb.TmdbLookupState
import com.eclipsevault.droplet.core.torrent.SessionStatsUi
import com.eclipsevault.droplet.core.torrent.TorrentDetailsUi
import com.eclipsevault.droplet.core.torrent.TorrentFilter
import com.eclipsevault.droplet.core.torrent.TorrentItemUi
import com.eclipsevault.droplet.core.torrent.TorrentSort
import com.eclipsevault.droplet.core.torrent.TorrentState
import com.eclipsevault.droplet.data.db.CategoryEntity
import com.eclipsevault.droplet.data.settings.TorrentDetailMode
import com.eclipsevault.droplet.ui.components.AnimatedEmptyTorrentsVector
import com.eclipsevault.droplet.ui.components.CategoryPickerDialog
import com.eclipsevault.droplet.ui.components.ConfirmDeleteTorrentDialog
import com.eclipsevault.droplet.ui.components.FloatingNavFooterSpacer
import com.eclipsevault.droplet.ui.components.QuickBandwidthDialog
import com.eclipsevault.droplet.ui.components.TorrentCard
import com.eclipsevault.droplet.ui.theme.DropletThemeTokens
import com.eclipsevault.droplet.ui.theme.MonoTelemetryStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TorrentsScreen(
    torrents: List<TorrentItemUi>,
    sessionStats: SessionStatsUi,
    searchQuery: String,
    selectedFilter: TorrentFilter,
    selectedSort: TorrentSort,
    selectedHashes: Set<String>,
    compactMode: Boolean,
    isWide: Boolean,
    activeDetailHash: String?,
    activeDetails: TorrentDetailsUi?,
    activeTmdbState: TmdbLookupState,
    activeSeasonEpisodes: Map<Int, List<TmdbEpisodeUi>>,
    activeLoadingSeason: Int?,
    activeEpisodeMappings: Map<Int, Pair<Int, Int>>,
    detailMode: TorrentDetailMode,
    showFloatingNavSpacer: Boolean,
    fabDismissSignal: Int = 0,
    categories: List<CategoryEntity> = emptyList(),
    selectedCategoryFilter: String = "",
    unreadRssCount: Int = 0,
    clipboardPromptMagnet: String? = null,
    onSearchQueryChange: (String) -> Unit,
    onFilterChange: (TorrentFilter) -> Unit,
    onCategoryFilterChange: (String) -> Unit = {},
    onSortChange: (TorrentSort) -> Unit,
    onOpenTorrentDetail: (String) -> Unit,
    onToggleSelection: (String) -> Unit,
    onClearSelection: () -> Unit,
    onSelectAll: () -> Unit,
    onTogglePause: (TorrentItemUi) -> Unit,
    onPauseAll: () -> Unit,
    onResumeAll: () -> Unit,
    onBatchPause: () -> Unit,
    onBatchResume: () -> Unit,
    onBatchAssignCategory: (String) -> Unit = {},
    onBatchDelete: (Boolean) -> Unit,
    onOpenAddMagnet: () -> Unit,
    onOpenTorrentFilePicker: () -> Unit,
    onOpenCreateTorrent: () -> Unit,
    onOpenRssFeeds: () -> Unit = {},
    onOpenSearchTorrents: () -> Unit = {},
    onScanWatchFolder: () -> Unit = {},
    onAcceptClipboardPrompt: () -> Unit = {},
    onDismissClipboardPrompt: () -> Unit = {},
    onSetGlobalRateLimits: (Int, Int) -> Unit,
    onDetailActions: TorrentDetailActions,
    modifier: Modifier = Modifier
) {
    var showSearch by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var fabExpanded by remember { mutableStateOf(false) }
    var showBatchDeleteDialog by remember { mutableStateOf(false) }
    var showBatchCategoryDialog by remember { mutableStateOf(false) }
    var showBandwidthDialog by remember { mutableStateOf(false) }
    var fabBoundsInRoot by remember { mutableStateOf<Rect?>(null) }
    var scaffoldOriginInRoot by remember { mutableStateOf(Offset.Zero) }

    val inSelectionMode = selectedHashes.isNotEmpty()
    LaunchedEffect(fabDismissSignal, inSelectionMode) {
        fabExpanded = false
    }
    BackHandler(enabled = fabExpanded) {
        fabExpanded = false
    }

    val fabRotation by animateFloatAsState(
        targetValue = if (fabExpanded) 45f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "fab_rotation"
    )
    val isThrottled = sessionStats.downloadLimitKiB > 0 || sessionStats.uploadLimitKiB > 0

    val semantic = DropletThemeTokens.semantic
    val motionEase = remember { CubicBezierEasing(0.2f, 0f, 0f, 1f) }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { scaffoldOriginInRoot = it.localToRoot(Offset.Zero) }
            .pointerInput(fabExpanded) {
                if (!fabExpanded) return@pointerInput
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type == PointerEventType.Press) {
                            val firstChange = event.changes.firstOrNull()
                            if (firstChange != null) {
                                val rootPos = firstChange.position + scaffoldOriginInRoot
                                val bounds = fabBoundsInRoot
                                if (bounds == null || !bounds.contains(rootPos)) {
                                    fabExpanded = false
                                }
                            }
                        }
                    }
                }
            },
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            AnimatedContent(
                targetState = inSelectionMode,
                transitionSpec = {
                    fadeIn(tween(140, easing = FastOutSlowInEasing)) togetherWith
                        fadeOut(tween(110, easing = FastOutSlowInEasing))
                },
                label = "top_bar_mode"
            ) { selecting ->
                if (selecting) {
                    TopAppBar(
                        title = { Text("${selectedHashes.size} selected", fontWeight = FontWeight.SemiBold) },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            titleContentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        navigationIcon = {
                            IconButton(onClick = onClearSelection) {
                                Icon(Icons.Default.Close, contentDescription = "Clear selection")
                            }
                        },
                        actions = {
                            IconButton(onClick = onSelectAll, modifier = Modifier.testTag("select_all_btn")) {
                                Icon(Icons.Default.SelectAll, contentDescription = "Select all")
                            }
                            IconButton(onClick = { showBatchCategoryDialog = true }, modifier = Modifier.testTag("batch_category_btn")) {
                                Icon(Icons.Default.Label, contentDescription = "Assign category")
                            }
                            IconButton(onClick = onBatchResume, modifier = Modifier.testTag("batch_resume_btn")) {
                                Icon(Icons.Default.PlayArrow, contentDescription = "Resume selected")
                            }
                            IconButton(onClick = onBatchPause, modifier = Modifier.testTag("batch_pause_btn")) {
                                Icon(Icons.Default.Pause, contentDescription = "Pause selected")
                            }
                            IconButton(onClick = { showBatchDeleteDialog = true }, modifier = Modifier.testTag("batch_delete_btn")) {
                                Icon(Icons.Default.Delete, contentDescription = "Remove selected", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    )
                } else {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background,
                            scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            titleContentColor = MaterialTheme.colorScheme.onBackground
                        ),
                        title = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = CircleShape,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.WaterDrop,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = stringResource(R.string.app_name),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        },
                        actions = {
                            Surface(
                                color = if (isThrottled) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (isThrottled) {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                                    }
                                ),
                                shape = CircleShape,
                                modifier = Modifier
                                    .padding(end = 4.dp)
                                    .clip(CircleShape)
                                    .clickable { showBandwidthDialog = true }
                                    .testTag("speed_throttle_pill")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.ArrowDownward, contentDescription = null, modifier = Modifier.size(13.dp), tint = semantic.downloadingOnContainer)
                                        Spacer(modifier = Modifier.width(2.dp))
                                        Text(
                                            text = Formatters.formatSpeed(sessionStats.downloadRateBytes),
                                            style = MonoTelemetryStyle,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.ArrowUpward, contentDescription = null, modifier = Modifier.size(13.dp), tint = semantic.seedingOnContainer)
                                        Spacer(modifier = Modifier.width(2.dp))
                                        Text(
                                            text = Formatters.formatSpeed(sessionStats.uploadRateBytes),
                                            style = MonoTelemetryStyle,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                            IconButton(
                                onClick = {
                                    showSearch = !showSearch
                                    if (!showSearch) onSearchQueryChange("")
                                },
                                modifier = Modifier.testTag("search_toggle_btn")
                            ) {
                                Icon(Icons.Default.Search, contentDescription = "Search torrents")
                            }
                            Box {
                                IconButton(onClick = { showSortMenu = true }, modifier = Modifier.testTag("sort_menu_btn")) {
                                    Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort torrents")
                                }
                                DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                                    TorrentSort.entries.forEach { sort ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    sort.label,
                                                    fontWeight = if (sort == selectedSort) FontWeight.Bold else FontWeight.Normal
                                                )
                                            },
                                            onClick = {
                                                onSortChange(sort)
                                                showSortMenu = false
                                            }
                                        )
                                    }
                                }
                            }
                            Box {
                                IconButton(onClick = { showOverflowMenu = true }, modifier = Modifier.testTag("torrents_overflow_btn")) {
                                    Icon(Icons.Default.MoreVert, contentDescription = "More actions")
                                }
                                DropdownMenu(expanded = showOverflowMenu, onDismissRequest = { showOverflowMenu = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Search Torrents") },
                                        leadingIcon = { Icon(Icons.Default.TravelExplore, contentDescription = null) },
                                        onClick = {
                                            showOverflowMenu = false
                                            onOpenSearchTorrents()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                if (unreadRssCount > 0) "RSS Feeds ($unreadRssCount new)"
                                                else "RSS Feeds"
                                            )
                                        },
                                        leadingIcon = { Icon(Icons.Default.RssFeed, contentDescription = null) },
                                        onClick = {
                                            showOverflowMenu = false
                                            onOpenRssFeeds()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Scan Watch Folder") },
                                        leadingIcon = { Icon(Icons.Default.FolderOpen, contentDescription = null) },
                                        onClick = {
                                            showOverflowMenu = false
                                            onScanWatchFolder()
                                        }
                                    )
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        text = { Text("Bandwidth Limits") },
                                        leadingIcon = { Icon(Icons.Default.Speed, contentDescription = null) },
                                        onClick = {
                                            showOverflowMenu = false
                                            showBandwidthDialog = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.action_create_torrent)) },
                                        leadingIcon = { Icon(Icons.Default.Build, contentDescription = null) },
                                        onClick = {
                                            showOverflowMenu = false
                                            onOpenCreateTorrent()
                                        }
                                    )
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.action_resume_all)) },
                                        leadingIcon = { Icon(Icons.Default.PlayArrow, contentDescription = null) },
                                        onClick = {
                                            onResumeAll()
                                            showOverflowMenu = false
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.action_pause_all)) },
                                        leadingIcon = { Icon(Icons.Default.Pause, contentDescription = null) },
                                        onClick = {
                                            onPauseAll()
                                            showOverflowMenu = false
                                        }
                                    )
                                }
                            }
                        }
                    )
                }
            }
        },
        floatingActionButton = {
            // Sit directly above the floating pill nav bar with clean small padding so they never touch
            val bottomOffset = if (showFloatingNavSpacer) 64.dp else 0.dp
            Column(
                modifier = Modifier
                    .padding(bottom = bottomOffset)
                    .onGloballyPositioned { fabBoundsInRoot = it.boundsInRoot() },
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AnimatedVisibility(
                    visible = fabExpanded,
                    enter = fadeIn() + scaleIn() + slideInVertically { it / 2 },
                    exit = fadeOut() + scaleOut() + slideOutVertically { it / 2 }
                ) {
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                                shadowElevation = 3.dp
                            ) {
                                Text(
                                    text = stringResource(R.string.action_open_torrent),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            SmallFloatingActionButton(
                                onClick = {
                                    fabExpanded = false
                                    onOpenTorrentFilePicker()
                                },
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.testTag("fab_open_torrent")
                            ) {
                                Icon(Icons.Default.FolderOpen, contentDescription = "Open .torrent file")
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                                shadowElevation = 3.dp
                            ) {
                                Text(
                                    text = stringResource(R.string.action_add_magnet),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            SmallFloatingActionButton(
                                onClick = {
                                    fabExpanded = false
                                    onOpenAddMagnet()
                                },
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.testTag("fab_add_magnet")
                            ) {
                                Icon(Icons.Default.Link, contentDescription = "Add magnet or URL")
                            }
                        }
                    }
                }
                FloatingActionButton(
                    onClick = { fabExpanded = !fabExpanded },
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp),
                    modifier = Modifier.testTag("fab_add_torrent")
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Add torrent",
                        modifier = Modifier.rotate(fabRotation)
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Row(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = if (isWide) Modifier.weight(0.45f).fillMaxHeight() else Modifier.fillMaxSize()
            ) {
                    AnimatedVisibility(
                        visible = showSearch,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = onSearchQueryChange,
                            placeholder = { Text("Search torrents by name or hash...") },
                            singleLine = true,
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { onSearchQueryChange("") }) {
                                        Icon(Icons.Default.Close, contentDescription = "Clear search")
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                                .testTag("search_torrents_field")
                        )
                    }

                    AnimatedVisibility(visible = sessionStats.pausedByRuleReason != null) {
                        sessionStats.pausedByRuleReason?.let { reason ->
                            Surface(
                                color = semantic.checking.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, semantic.checking.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                shape = MaterialTheme.shapes.medium
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Outlined.PauseCircle, contentDescription = null, tint = semantic.checkingOnContainer)
                                    Text(
                                        text = reason,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }

                    AnimatedVisibility(visible = sessionStats.engineError != null) {
                        sessionStats.engineError?.let { err ->
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                shape = MaterialTheme.shapes.medium
                            ) {
                                Text(
                                    text = err,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = clipboardPromptMagnet != null) {
                        clipboardPromptMagnet?.let { detected ->
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp)
                                    .testTag("clipboard_magnet_banner")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.Link, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Magnet link detected in clipboard",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = detected,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    TextButton(onClick = onAcceptClipboardPrompt) {
                                        Text("Add")
                                    }
                                    IconButton(onClick = onDismissClipboardPrompt) {
                                        Icon(Icons.Default.Close, contentDescription = "Dismiss")
                                    }
                                }
                            }
                        }
                    }

                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(TorrentFilter.entries) { filter ->
                            FilterChip(
                                selected = filter == selectedFilter,
                                onClick = { onFilterChange(filter) },
                                label = { Text(filter.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = filter == selectedFilter,
                                    borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                                ),
                                shape = CircleShape,
                                modifier = Modifier.testTag("filter_chip_${filter.name.lowercase()}")
                            )
                        }
                    }

                    if (categories.isNotEmpty()) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            item {
                                FilterChip(
                                    selected = selectedCategoryFilter.isBlank(),
                                    onClick = { onCategoryFilterChange("") },
                                    label = { Text("All Categories") },
                                    leadingIcon = {
                                        Icon(Icons.Default.Label, contentDescription = null, modifier = Modifier.size(14.dp))
                                    }
                                )
                            }
                            items(categories, key = { it.name }) { cat ->
                                FilterChip(
                                    selected = selectedCategoryFilter.equals(cat.name, ignoreCase = true),
                                    onClick = { onCategoryFilterChange(cat.name) },
                                    label = { Text(cat.name) }
                                )
                            }
                        }
                    }

                    AnimatedContent(
                        targetState = torrents.isEmpty(),
                        transitionSpec = {
                            (fadeIn(tween(180, easing = motionEase)) +
                                scaleIn(initialScale = 0.985f, animationSpec = tween(180, easing = motionEase))) togetherWith
                                fadeOut(tween(130, easing = motionEase))
                        },
                        label = "torrents_empty_vs_list",
                        modifier = Modifier.fillMaxSize()
                    ) { isEmpty ->
                        if (isEmpty) {
                            EmptyTorrentsState(
                                onAddMagnet = onOpenAddMagnet,
                                onOpenTorrent = onOpenTorrentFilePicker,
                                includeFooterSpacer = showFloatingNavSpacer,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            LazyColumn(
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 6.dp,
                                    bottom = 16.dp
                                ),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(torrents, key = { it.infoHash }) { item ->
                                    TorrentCard(
                                        item = item,
                                        compactMode = compactMode,
                                        isSelected = selectedHashes.contains(item.infoHash),
                                        isActiveDetail = isWide && item.infoHash == activeDetailHash,
                                        onClick = {
                                            if (fabExpanded) {
                                                fabExpanded = false
                                            } else if (inSelectionMode) {
                                                onToggleSelection(item.infoHash)
                                            } else {
                                                onOpenTorrentDetail(item.infoHash)
                                            }
                                        },
                                        onLongClick = { onToggleSelection(item.infoHash) },
                                        onTogglePause = { onTogglePause(item) },
                                        modifier = Modifier.animateItem()
                                    )
                                }
                                if (showFloatingNavSpacer) {
                                    item(key = "torrents_nav_footer") {
                                        FloatingNavFooterSpacer()
                                    }
                                }
                            }
                        }
                    }
                }

                if (isWide) {
                    HorizontalDivider(modifier = Modifier.fillMaxHeight().width(1.dp))
                    Box(modifier = Modifier.weight(0.55f).fillMaxHeight()) {
                        AnimatedContent(
                            targetState = activeDetails?.summary?.infoHash,
                            transitionSpec = {
                                (slideInHorizontally(tween(190, easing = motionEase)) { it / 12 } +
                                    fadeIn(tween(180, easing = motionEase))) togetherWith
                                    fadeOut(tween(120, easing = motionEase))
                            },
                            label = "wide_detail_pane_transition",
                            modifier = Modifier.fillMaxSize()
                        ) { targetHash ->
                            val paneDetails = activeDetails?.takeIf { it.summary.infoHash == targetHash }
                            if (paneDetails != null) {
                                TorrentDetailsContent(
                                    details = paneDetails,
                                    tmdbState = activeTmdbState,
                                    seasonEpisodes = activeSeasonEpisodes,
                                    loadingSeason = activeLoadingSeason,
                                    episodeMappings = activeEpisodeMappings,
                                    categories = categories,
                                    detailMode = detailMode,
                                    showBackButton = false,
                                    includeBottomFooter = false,
                                    onBack = {},
                                    actions = onDetailActions
                                )
                            } else {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Select a torrent to inspect TMDB info, files, peers, trackers, and pieces.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(24.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Dismiss scrim whenever FAB speed-dial is expanded so tapping content collapses it cleanly
            AnimatedVisibility(
                visible = fabExpanded,
                enter = fadeIn(tween(140)),
                exit = fadeOut(tween(140)),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.14f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { fabExpanded = false }
                        )
                        .testTag("fab_dismiss_scrim")
                )
            }
        }
    }

    if (showBatchDeleteDialog) {
        ConfirmDeleteTorrentDialog(
            count = selectedHashes.size,
            onDismiss = { showBatchDeleteDialog = false },
            onConfirm = { deleteFiles ->
                showBatchDeleteDialog = false
                onBatchDelete(deleteFiles)
            }
        )
    }

    if (showBatchCategoryDialog) {
        CategoryPickerDialog(
            categories = categories,
            currentCategory = "",
            onSelectCategory = { cat ->
                showBatchCategoryDialog = false
                onBatchAssignCategory(cat)
            },
            onDismiss = { showBatchCategoryDialog = false }
        )
    }

    if (showBandwidthDialog) {
        QuickBandwidthDialog(
            currentDownKiB = sessionStats.downloadLimitKiB,
            currentUpKiB = sessionStats.uploadLimitKiB,
            onDismiss = { showBandwidthDialog = false },
            onApply = { downKiB, upKiB ->
                showBandwidthDialog = false
                onSetGlobalRateLimits(downKiB, upKiB)
            }
        )
    }
}

@Composable
private fun EmptyTorrentsState(
    onAddMagnet: () -> Unit,
    onOpenTorrent: () -> Unit,
    includeFooterSpacer: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .verticalScroll(rememberScrollState()),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AnimatedEmptyTorrentsVector(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.large)
            )
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = stringResource(R.string.empty_torrents_title),
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.empty_torrents_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = onAddMagnet,
                    modifier = Modifier.testTag("empty_add_magnet_btn")
                ) {
                    Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.action_add_magnet))
                }
                OutlinedButton(
                    onClick = onOpenTorrent,
                    modifier = Modifier.testTag("empty_open_torrent_btn")
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.action_open_torrent))
                }
            }
            if (includeFooterSpacer) {
                FloatingNavFooterSpacer()
            }
        }
    }
}
