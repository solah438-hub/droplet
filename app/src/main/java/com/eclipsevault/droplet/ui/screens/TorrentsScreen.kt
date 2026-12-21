package com.eclipsevault.droplet.ui.screens

import com.eclipsevault.droplet.ui.icons.DropletIcons
import com.eclipsevault.droplet.ui.theme.livingScreenColor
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import com.eclipsevault.droplet.ui.icons.DropletIcon as Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eclipsevault.droplet.R
import com.eclipsevault.droplet.core.Formatters
import com.eclipsevault.droplet.core.desktop.DesktopHomeQueue
import com.eclipsevault.droplet.core.desktop.DesktopJob
import com.eclipsevault.droplet.core.desktop.DesktopJobAction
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
import com.eclipsevault.droplet.ui.components.fieldMotion
import com.eclipsevault.droplet.ui.theme.DropletThemeTokens
import com.eclipsevault.droplet.ui.theme.MonoTelemetryStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TorrentsScreen(
    torrents: List<TorrentItemUi>,
    isQueueEmpty: Boolean,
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
    desktopQueue: DesktopHomeQueue = DesktopHomeQueue(),
    desktopActionPending: String? = null,
    onDesktopAction: (String, DesktopJobAction) -> Unit = { _, _ -> },
    onOpenDesktop: () -> Unit = {},
    retryingDesktop: Boolean = false,
    desktopRetryMessage: String? = null,
    onRetryDesktop: () -> Unit = {},
    onPasteToDesktop: (() -> Unit)? = null,
    miniPlayerVisible: Boolean = false,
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
    onPasteTorrentLink: () -> Unit,
    onOpenTorrentQr: () -> Unit,
    onOpenCreateTorrent: () -> Unit,
    onOpenRssFeeds: () -> Unit = {},
    onOpenSearchTorrents: () -> Unit = {},
    onOpenDirectDownloads: (() -> Unit)? = null,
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
    var stopDesktopJob by remember { mutableStateOf<DesktopJob?>(null) }
    var fabBoundsInRoot by remember { mutableStateOf<Rect?>(null) }
    var scaffoldOriginInRoot by remember { mutableStateOf(Offset.Zero) }

    val inSelectionMode = selectedHashes.isNotEmpty()
    val desktopJobs = remember(desktopQueue.jobs, selectedFilter, selectedSort, searchQuery) {
        visibleDesktopTransfers(desktopQueue.jobs, selectedFilter, selectedSort, searchQuery)
    }
    val showDesktop = desktopQueue.paired && !inSelectionMode && selectedCategoryFilter.isBlank() &&
        (desktopJobs.isNotEmpty() || (selectedFilter == TorrentFilter.ALL && searchQuery.isBlank()))
    stopDesktopJob?.let { job ->
        var deleteFiles by remember(job.id) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { stopDesktopJob = null },
            title = { Text("Remove PC torrent?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${job.name} will be removed from the PC queue.")
                    Row(Modifier.fillMaxWidth().toggleable(deleteFiles, role = Role.Checkbox) { deleteFiles = it }
                        .padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Checkbox(checked = deleteFiles, onCheckedChange = null)
                        Text("Also permanently delete the downloaded files from the PC")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    stopDesktopJob = null
                    onDesktopAction(job.id, if (deleteFiles) DesktopJobAction.RemoveWithFiles else DesktopJobAction.Stop)
                }, enabled = desktopQueue.connected && desktopActionPending == null &&
                    desktopQueue.jobs.any { it.id == job.id }) {
                    if (deleteFiles) Text("Remove and delete files", color = MaterialTheme.colorScheme.error)
                    else Text("Remove torrent")
                }
            },
            dismissButton = { TextButton(onClick = { stopDesktopJob = null }) { Text("Cancel") } }
        )
    }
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
        containerColor = livingScreenColor(),
        contentColor = MaterialTheme.colorScheme.onBackground,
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
                                Icon(DropletIcons.Close, contentDescription = "Clear selection")
                            }
                        },
                        actions = {
                            IconButton(onClick = onSelectAll, modifier = Modifier.testTag("select_all_btn")) {
                                Icon(DropletIcons.SelectAll, contentDescription = "Select all")
                            }
                            IconButton(onClick = { showBatchCategoryDialog = true }, modifier = Modifier.testTag("batch_category_btn")) {
                                Icon(DropletIcons.Label, contentDescription = "Assign category")
                            }
                            IconButton(onClick = onBatchResume, modifier = Modifier.testTag("batch_resume_btn")) {
                                Icon(DropletIcons.PlayArrow, contentDescription = "Resume selected")
                            }
                            IconButton(onClick = onBatchPause, modifier = Modifier.testTag("batch_pause_btn")) {
                                Icon(DropletIcons.Pause, contentDescription = "Pause selected")
                            }
                            IconButton(onClick = { showBatchDeleteDialog = true }, modifier = Modifier.testTag("batch_delete_btn")) {
                                Icon(DropletIcons.Delete, contentDescription = "Remove selected", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    )
                } else {
                    TorrentsHomeTopBar(
                        downloadRate = sessionStats.downloadRateBytes,
                        uploadRate = sessionStats.uploadRateBytes,
                        isThrottled = isThrottled,
                        onOpenBandwidth = { showBandwidthDialog = true },
                        actions = {
                            IconButton(
                                onClick = {
                                    showSearch = !showSearch
                                    if (!showSearch) onSearchQueryChange("")
                                },
                                modifier = Modifier.testTag("search_toggle_btn")
                            ) {
                                Icon(DropletIcons.Search, contentDescription = "Search torrents")
                            }
                            Box {
                                IconButton(onClick = { showSortMenu = true }, modifier = Modifier.testTag("sort_menu_btn")) {
                                    Icon(DropletIcons.Sort, contentDescription = "Sort torrents")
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
                                    Icon(DropletIcons.MoreVert, contentDescription = "More actions")
                                }
                                DropdownMenu(expanded = showOverflowMenu, onDismissRequest = { showOverflowMenu = false }) {
                                    onOpenDirectDownloads?.let { open ->
                                        DropdownMenuItem(text = { Text("Direct downloads") }, onClick = { showOverflowMenu = false; open() })
                                    }
                                    DropdownMenuItem(
                                        text = { Text("Search Torrents") },
                                        leadingIcon = { Icon(DropletIcons.TravelExplore, contentDescription = null) },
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
                                        leadingIcon = { Icon(DropletIcons.RssFeed, contentDescription = null) },
                                        onClick = {
                                            showOverflowMenu = false
                                            onOpenRssFeeds()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Scan Watch Folder") },
                                        leadingIcon = { Icon(DropletIcons.FolderOpen, contentDescription = null) },
                                        onClick = {
                                            showOverflowMenu = false
                                            onScanWatchFolder()
                                        }
                                    )
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        text = { Text("Bandwidth Limits") },
                                        leadingIcon = { Icon(DropletIcons.Speed, contentDescription = null) },
                                        onClick = {
                                            showOverflowMenu = false
                                            showBandwidthDialog = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.action_create_torrent)) },
                                        leadingIcon = { Icon(DropletIcons.Build, contentDescription = null) },
                                        onClick = {
                                            showOverflowMenu = false
                                            onOpenCreateTorrent()
                                        }
                                    )
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.action_resume_all)) },
                                        leadingIcon = { Icon(DropletIcons.PlayArrow, contentDescription = null) },
                                        onClick = {
                                            onResumeAll()
                                            showOverflowMenu = false
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.action_pause_all)) },
                                        leadingIcon = { Icon(DropletIcons.Pause, contentDescription = null) },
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
            if (!inSelectionMode) {
                // Sit directly above the floating pill nav bar with clean small padding so they never touch
                val bottomOffset = (if (showFloatingNavSpacer) 76.dp else 0.dp) +
                    (if (miniPlayerVisible) 74.dp else 0.dp)
                Column(
                    modifier = Modifier
                        .padding(bottom = bottomOffset)
                        .onGloballyPositioned { fabBoundsInRoot = it.boundsInRoot() },
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FloatingActionButton(
                        onClick = { fabExpanded = !fabExpanded },
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp),
                        modifier = Modifier.testTag("fab_add_torrent")
                    ) {
                        Icon(
                            imageVector = DropletIcons.Add,
                            contentDescription = "Add torrent",
                            modifier = Modifier.rotate(fabRotation)
                        )
                    }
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
                            leadingIcon = { Icon(DropletIcons.Search, contentDescription = null) },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { onSearchQueryChange("") }) {
                                        Icon(DropletIcons.Close, contentDescription = "Clear search")
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                                .fieldMotion()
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
                                    Icon(DropletIcons.PauseCircle, contentDescription = null, tint = semantic.checkingOnContainer)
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
                                    Icon(DropletIcons.Link, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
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
                                        Icon(DropletIcons.Close, contentDescription = "Dismiss")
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
                                        Icon(DropletIcons.Label, contentDescription = null, modifier = Modifier.size(14.dp))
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
                        targetState = torrents.isEmpty() && !showDesktop,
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
                                showArtwork = isQueueEmpty && torrents.isEmpty() && desktopQueue.jobs.isEmpty(),
                                onAddTorrent = { fabExpanded = true },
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
                                if (showDesktop) {
                                    item(key = "desktop_transfers_header") {
                                        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f)) {
                                                Text("PC transfers", style = MaterialTheme.typography.titleMedium)
                                                val status = when {
                                                    !desktopQueue.connected -> desktopRetryMessage ?: "Paired PC offline"
                                                    desktopQueue.scope == null -> "Update Droplet PC to view its transfers here"
                                                    desktopJobs.isEmpty() && desktopQueue.scope == "all" -> "The PC queue is empty"
                                                    desktopJobs.isEmpty() -> "Torrents you send to the PC appear here"
                                                    else -> null
                                                }
                                                status?.let { Text(it, style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant) }
                                            }
                                            if (desktopQueue.connected) {
                                                TextButton(onClick = onOpenDesktop) { Text("Connection") }
                                            } else {
                                                TextButton(onClick = onRetryDesktop, enabled = !retryingDesktop) {
                                                    Text(if (retryingDesktop) "Reconnecting…" else "Retry connection")
                                                }
                                            }
                                        }
                                    }
                                    items(desktopJobs, key = { "pc:${it.id}" }) { job ->
                                        DesktopTransferCard(job, desktopQueue.connected && desktopActionPending == null,
                                            onPauseOrResume = { onDesktopAction(job.id, if (job.state == "Paused")
                                                DesktopJobAction.Resume else DesktopJobAction.Pause) },
                                            onStop = { stopDesktopJob = job }, modifier = Modifier.animateItem())
                                    }
                                    if (torrents.isNotEmpty()) item(key = "local_transfers_header") {
                                        Text("On this device", Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                                            style = MaterialTheme.typography.titleMedium)
                                    }
                                }
                                items(torrents, key = { it.infoHash }) { item ->
                                    TorrentCard(
                                        item = item,
                                        compactMode = compactMode,
                                        isSelected = selectedHashes.contains(item.infoHash),
                                        pauseReason = sessionStats.pausedByRuleReason,
                                        sessionRunning = sessionStats.isRunning,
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

        }
    }

    if (fabExpanded) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { fabExpanded = false },
            title = { Text("Add torrent") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "Enter magnet or URL" to onOpenAddMagnet,
                        "Paste a link" to onPasteTorrentLink,
                        "Choose .torrent file" to onOpenTorrentFilePicker,
                        "Scan a QR code" to onOpenTorrentQr
                    ).plus(listOfNotNull(onPasteToDesktop?.let { "Send copied magnet to PC" to it })).forEach { (label, action) ->
                        androidx.compose.material3.OutlinedButton(
                            onClick = { fabExpanded = false; action() },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(label) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { fabExpanded = false }) { Text("Cancel") } }
        )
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

internal fun visibleDesktopTransfers(jobs: List<DesktopJob>, filter: TorrentFilter, sort: TorrentSort, query: String): List<DesktopJob> {
    val matching = jobs.filter { job ->
        val stateMatches = when (filter) {
            TorrentFilter.ALL -> true
            TorrentFilter.DOWNLOADING -> job.state in setOf("Downloading", "Fetching metadata", "Checking", "Allocating")
            else -> job.state.equals(filter.label, ignoreCase = true)
        }
        stateMatches && job.name.contains(query.trim(), ignoreCase = true)
    }
    return when (sort) {
        TorrentSort.NAME -> matching.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        TorrentSort.PROGRESS -> matching.sortedByDescending { it.progress }
        TorrentSort.DOWNLOAD_SPEED -> matching.sortedByDescending { it.downloadBytesPerSecond ?: 0 }
        TorrentSort.UPLOAD_SPEED -> matching.sortedByDescending { it.uploadBytesPerSecond ?: 0 }
        else -> matching
    }
}

@Composable
private fun DesktopTransferCard(job: DesktopJob, enabled: Boolean, onPauseOrResume: () -> Unit, onStop: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier.fillMaxWidth().testTag("desktop_transfer_${job.id}"), MaterialTheme.shapes.large,
        color = colors.surfaceContainer, border = BorderStroke(1.dp, colors.outlineVariant)) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = CircleShape, color = colors.secondaryContainer, contentColor = colors.onSecondaryContainer) {
                    Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(DropletIcons.Computer, contentDescription = null, modifier = Modifier.size(15.dp))
                        Text("PC", style = MaterialTheme.typography.labelSmall)
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(job.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                val paused = job.state == "Paused"
                IconButton(onClick = onPauseOrResume, enabled = enabled) {
                    Icon(if (paused) DropletIcons.PlayArrow else DropletIcons.Pause,
                        contentDescription = if (paused) "Resume PC transfer" else "Pause PC transfer")
                }
                IconButton(onClick = onStop, enabled = enabled) {
                    Icon(DropletIcons.Delete, contentDescription = "Remove PC torrent")
                }
            }
            val progress = job.progress.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            Text("${job.state} · ${(progress * 100).toInt()}%", style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant)
            if (job.downloadBytesPerSecond != null && job.uploadBytesPerSecond != null) {
                Text("↓ ${Formatters.formatSpeed(job.downloadBytesPerSecond)}    ↑ ${Formatters.formatSpeed(job.uploadBytesPerSecond)}",
                    style = MonoTelemetryStyle, color = colors.onSurfaceVariant)
            }
            job.message?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.error) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TorrentsHomeTopBar(
    downloadRate: Long,
    uploadRate: Long,
    isThrottled: Boolean,
    onOpenBandwidth: () -> Unit,
    actions: @Composable RowScope.() -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        // Keep placement stable as rates change, with room for the title and three action buttons.
        val inline = maxWidth / LocalDensity.current.fontScale.coerceAtLeast(1f) >= 520.dp
        val inlinePillWidth = maxWidth / 2f
        Column(modifier = Modifier.fillMaxWidth().background(scheme.background)) {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = scheme.background,
                    scrolledContainerColor = scheme.surfaceContainerLow,
                    titleContentColor = scheme.onBackground
                ),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            color = scheme.primaryContainer,
                            shape = CircleShape,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = DropletIcons.WaterDrop,
                                    contentDescription = null,
                                    tint = scheme.onPrimaryContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    if (inline) {
                        TransferSpeedPill(
                            downloadRate, uploadRate, isThrottled, onOpenBandwidth,
                            modifier = Modifier.padding(end = 4.dp).widthIn(max = inlinePillWidth)
                        )
                    }
                    actions()
                }
            )
            if (!inline) {
                TransferSpeedPill(
                    downloadRate, uploadRate, isThrottled, onOpenBandwidth,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TransferSpeedPill(
    downloadRate: Long,
    uploadRate: Long,
    isThrottled: Boolean,
    onOpenBandwidth: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val semantic = DropletThemeTokens.semantic
    Surface(
        color = if (isThrottled) scheme.primaryContainer else scheme.surfaceContainerHigh,
        contentColor = if (isThrottled) scheme.onPrimaryContainer else scheme.onSurface,
        border = BorderStroke(
            1.dp,
            if (isThrottled) scheme.primary.copy(alpha = 0.4f) else scheme.outlineVariant.copy(alpha = 0.65f)
        ),
        shape = CircleShape,
        modifier = modifier
            .clip(CircleShape)
            .clickable(onClickLabel = "Bandwidth limits", onClick = onOpenBandwidth)
            .testTag("speed_throttle_pill")
    ) {
        FlowRow(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(DropletIcons.ArrowDownward, "Download speed", Modifier.size(13.dp), tint = semantic.downloadingOnContainer)
                Spacer(modifier = Modifier.width(2.dp))
                Text(Formatters.formatSpeed(downloadRate), style = MonoTelemetryStyle)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(DropletIcons.ArrowUpward, "Upload speed", Modifier.size(13.dp), tint = semantic.seedingOnContainer)
                Spacer(modifier = Modifier.width(2.dp))
                Text(Formatters.formatSpeed(uploadRate), style = MonoTelemetryStyle)
            }
        }
    }
}

@Composable
internal fun EmptyTorrentsState(
    showArtwork: Boolean,
    onAddTorrent: () -> Unit,
    onOpenTorrent: () -> Unit,
    includeFooterSpacer: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = if (includeFooterSpacer) {
            modifier.navigationBarsPadding().padding(bottom = 76.dp)
        } else {
            modifier
        },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .fillMaxHeight()
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // The unweighted action row is measured first, so the artwork shrinks in short windows.
            Column(
                modifier = Modifier.weight(1f, fill = false),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (showArtwork) {
                    AnimatedEmptyTorrentsVector(
                        modifier = Modifier
                            .width(168.dp)
                            .weight(1f, fill = false)
                            .heightIn(max = 96.dp)
                            .testTag("empty_queue_art")
                    )
                }
                Text(
                    text = stringResource(if (showArtwork) R.string.empty_torrents_title else R.string.no_matching_torrents),
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onAddTorrent,
                    modifier = Modifier.weight(1f).testTag("empty_add_magnet_btn"),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                ) {
                    Text(stringResource(R.string.empty_add_torrent), textAlign = TextAlign.Center)
                }
                OutlinedButton(
                    onClick = onOpenTorrent,
                    modifier = Modifier.weight(1f).testTag("empty_open_torrent_btn"),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                ) {
                    Text(stringResource(R.string.empty_open_file), textAlign = TextAlign.Center)
                }
            }
        }
    }
}
