package com.eclipsevault.droplet.ui.screens

import com.eclipsevault.droplet.ui.theme.LivingRole
import com.eclipsevault.droplet.ui.theme.livingSurfaceArt
import com.eclipsevault.droplet.ui.theme.livingSurfaceColor
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.PlaylistRemove
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.eclipsevault.droplet.core.Formatters
import com.eclipsevault.droplet.core.storage.StorageUtils
import com.eclipsevault.droplet.core.tmdb.ParsedMediaKind
import com.eclipsevault.droplet.core.tmdb.TmdbEpisodeUi
import com.eclipsevault.droplet.core.tmdb.TmdbLookupState
import com.eclipsevault.droplet.core.tmdb.TmdbMediaUi
import com.eclipsevault.droplet.core.tmdb.TorrentMediaParser
import com.eclipsevault.droplet.core.torrent.FilePriorityLevel
import com.eclipsevault.droplet.core.torrent.TorrentDetailsUi
import com.eclipsevault.droplet.core.torrent.TorrentFileItem
import com.eclipsevault.droplet.core.torrent.TorrentPeerItem
import com.eclipsevault.droplet.core.torrent.TorrentState
import com.eclipsevault.droplet.core.torrent.StorageOperationUi
import com.eclipsevault.droplet.core.torrent.TorrentTrackerItem
import com.eclipsevault.droplet.data.db.CategoryEntity
import com.eclipsevault.droplet.data.settings.TorrentDetailMode
import com.eclipsevault.droplet.ui.components.AnimatedMediaPlaceholderVector
import com.eclipsevault.droplet.ui.components.CategoryPickerDialog
import com.eclipsevault.droplet.ui.components.ConfirmDeleteTorrentDialog
import com.eclipsevault.droplet.ui.components.TransferHealthDialog
import com.eclipsevault.droplet.ui.components.ConnectPeerDialog
import com.eclipsevault.droplet.ui.components.DropletAnimatedProgressBar
import com.eclipsevault.droplet.ui.components.FileExtraActionsRow
import com.eclipsevault.droplet.ui.components.FloatingNavFooterSpacer
import com.eclipsevault.droplet.ui.components.FolderGroupHeader
import com.eclipsevault.droplet.ui.components.MoveStorageDialog
import com.eclipsevault.droplet.ui.components.PUBLIC_OPEN_TRACKERS_PRESET
import com.eclipsevault.droplet.ui.components.PerTorrentSeedLimitsDialog
import com.eclipsevault.droplet.ui.components.PieceMapGrid
import com.eclipsevault.droplet.ui.components.QrShareDialog
import com.eclipsevault.droplet.ui.components.RenameTorrentFileDialog
import com.eclipsevault.droplet.ui.components.SpeedSparklineChart
import com.eclipsevault.droplet.ui.components.TorrentAdvancedControlsCard
import com.eclipsevault.droplet.ui.components.TorrentFilesToolbar
import com.eclipsevault.droplet.ui.components.TorrentStateBadge
import com.eclipsevault.droplet.ui.components.torrentStateColor
import com.eclipsevault.droplet.ui.theme.DropletThemeTokens
import com.eclipsevault.droplet.ui.theme.MonoTelemetryStyle
import java.util.Locale

data class TorrentDetailActions(
    val onTogglePause: (String, Boolean) -> Unit,
    val onDelete: (String, Boolean) -> Unit,
    val onRecheck: (String) -> Unit,
    val onReannounce: (String) -> Unit,
    val onBoostPeerDiscovery: (String) -> Unit,
    val onSetSequential: (String, Boolean) -> Unit,
    val onSetFirstLastPiece: (String, Boolean) -> Unit,
    val onSetFilePriority: (String, Int, FilePriorityLevel) -> Unit,
    val onOpenFile: (String, TorrentFileItem) -> Unit,
    val onMediaSettings: () -> Unit = {},
    val onRelatedTorrents: (String, String) -> Unit = { _, _ -> },
    val onMergeSwarm: (String) -> Unit = {},
    val onStreamFile: (String, TorrentFileItem) -> Unit = { _, _ -> },
    val onRenameFile: (String, Int, String) -> Unit = { _, _, _ -> },
    val onAddTracker: (String, String) -> Unit,
    val onRemoveTracker: (String, String) -> Unit,
    val onSetRateLimits: (String, Int, Int) -> Unit,
    val onExportTorrent: (String) -> Unit,
    val onLoadTmdb: (String, String, Boolean, String?) -> Unit,
    val onLoadTmdbSeason: (Int, Int) -> Unit,
    val onAssignEpisodeMapping: (String, Int, Int, Int) -> Unit,
    val onClearEpisodeMapping: (String, Int) -> Unit,
    val onOpenMoreInfo: (TmdbMediaUi) -> Unit = {},
    val onSetForceStart: (String, Boolean) -> Unit = { _, _ -> },
    val onSetSuperSeeding: (String, Boolean) -> Unit = { _, _ -> },
    val onAssignCategory: (String, String) -> Unit = { _, _ -> },
    val onQueueTop: (String) -> Unit = {},
    val onQueueUp: (String) -> Unit = {},
    val onQueueDown: (String) -> Unit = {},
    val onQueueBottom: (String) -> Unit = {},
    val onMoveStorage: (String, String) -> Unit = { _, _ -> },
    val onRetryStorageExport: (String) -> Unit = {},
    val onRelinkStorage: (String, String) -> Unit = { _, _ -> },
    val onRetryTransfer: (String) -> Unit = {},
    val onDesktopHandoff: (String) -> Unit = {},
    val pauseReason: String? = null,
    val storageOperations: Map<String, StorageOperationUi> = emptyMap(),
    val onSetSeedLimits: (String, Float, Int) -> Unit = { _, _, _ -> },
    val onConnectPeer: (String, String, Int) -> Unit = { _, _, _ -> },
    val onBanPeerIp: (String) -> Unit = {},
    val onMessage: (String) -> Unit
)

private val DetailMotionEase = CubicBezierEasing(0.2f, 0f, 0f, 1f)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TorrentDetailsScreen(
    details: TorrentDetailsUi?,
    tmdbState: TmdbLookupState,
    seasonEpisodes: Map<Int, List<TmdbEpisodeUi>>,
    loadingSeason: Int?,
    episodeMappings: Map<Int, Pair<Int, Int>>,
    categories: List<CategoryEntity> = emptyList(),
    detailMode: TorrentDetailMode,
    includeBottomFooter: Boolean,
    onBack: () -> Unit,
    actions: TorrentDetailActions,
    modifier: Modifier = Modifier
) {
    AnimatedContent(
        targetState = details != null,
        transitionSpec = {
            fadeIn(tween(180, easing = DetailMotionEase)) togetherWith
                fadeOut(tween(130, easing = DetailMotionEase))
        },
        label = "detail_load_transition",
        modifier = modifier.fillMaxSize()
    ) { hasDetails ->
        if (!hasDetails || details == null) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    TopAppBar(
                        title = { Text("Torrent Details", fontWeight = FontWeight.SemiBold) },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background
                        ),
                        navigationIcon = {
                            IconButton(onClick = onBack) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                            }
                        }
                    )
                }
            ) { pad ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(pad),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator()
                        Text("Loading torrent details...", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        } else {
            TorrentDetailsContent(
                details = details,
                tmdbState = tmdbState,
                seasonEpisodes = seasonEpisodes,
                loadingSeason = loadingSeason,
                episodeMappings = episodeMappings,
                categories = categories,
                detailMode = detailMode,
                showBackButton = true,
                includeBottomFooter = includeBottomFooter,
                onBack = onBack,
                actions = actions
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TorrentDetailsContent(
    details: TorrentDetailsUi,
    tmdbState: TmdbLookupState,
    seasonEpisodes: Map<Int, List<TmdbEpisodeUi>>,
    loadingSeason: Int?,
    episodeMappings: Map<Int, Pair<Int, Int>>,
    categories: List<CategoryEntity> = emptyList(),
    detailMode: TorrentDetailMode,
    showBackButton: Boolean,
    includeBottomFooter: Boolean,
    onBack: () -> Unit,
    actions: TorrentDetailActions,
    modifier: Modifier = Modifier
) {
    val summary = details.summary
    var selectedTab by remember(summary.infoHash, detailMode) { mutableStateOf(if (detailMode == TorrentDetailMode.MEDIA) "overview" else "files") }
    var showDeleteDialog by remember(summary.infoHash) { mutableStateOf(false) }
    var showAddTrackerDialog by remember(summary.infoHash) { mutableStateOf(false) }
    var showLimitsDialog by remember(summary.infoHash) { mutableStateOf(false) }
    var showTmdbSearchDialog by remember(summary.infoHash) { mutableStateOf(false) }
    var showCategoryDialog by remember(summary.infoHash) { mutableStateOf(false) }
    var showMoveStorageDialog by remember(summary.infoHash) { mutableStateOf(false) }
    var showRelinkDialog by remember(summary.infoHash) { mutableStateOf(false) }
    var showHealthDialog by remember(summary.infoHash) { mutableStateOf(false) }
    var showSeedLimitsDialog by remember(summary.infoHash) { mutableStateOf(false) }
    var showQrDialog by remember(summary.infoHash) { mutableStateOf(false) }
    var showConnectPeerDialog by remember(summary.infoHash) { mutableStateOf(false) }

    val filePaths = remember(detailMode, details.files) {
        if (detailMode == TorrentDetailMode.MEDIA) {
            details.files.map { it.path.ifBlank { it.name } }
        } else {
            emptyList()
        }
    }
    val parsedMedia = remember(detailMode, summary.name, filePaths) {
        if (detailMode == TorrentDetailMode.MEDIA) {
            TorrentMediaParser.parse(summary.name, filePaths)
        } else {
            null
        }
    }
    val tmdbMedia = (tmdbState as? TmdbLookupState.Found)?.media
    val showEpisodesTab = detailMode == TorrentDetailMode.MEDIA &&
        (tmdbMedia?.mediaType == "TV Series" || (tmdbMedia == null && parsedMedia?.mediaHint == ParsedMediaKind.SERIES))

    val tabKeys = remember(detailMode, showEpisodesTab, details.files.size, details.trackers.size, details.peers.size) {
        buildList {
            if (detailMode == TorrentDetailMode.MEDIA) add("overview" to "Overview")
            add("files" to "Files")
            if (showEpisodesTab) add("episodes" to "Episodes")
            add("state" to "Activity")
            add("trackers" to "Trackers")
            if (detailMode != TorrentDetailMode.MEDIA) add("overview" to "Overview")
            add("peers" to "Peers (${details.peers.size})")
            add("pieces" to "Pieces")
        }
    }

    LaunchedEffect(detailMode, summary.infoHash, summary.name, details.files.size) {
        if (detailMode == TorrentDetailMode.MEDIA) {
            actions.onLoadTmdb(summary.infoHash, summary.name, false, null)
        }
    }

    val isPaused = summary.state == TorrentState.PAUSED

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                title = {
                    Text(
                        text = summary.name,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                navigationIcon = {
                    if (showBackButton) {
                        IconButton(onClick = onBack, modifier = Modifier.testTag("detail_back_btn")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = { actions.onTogglePause(summary.infoHash, isPaused) },
                        modifier = Modifier.testTag("detail_pause_resume_btn")
                    ) {
                        Icon(
                            imageVector = if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                            contentDescription = if (isPaused) "Resume" else "Pause"
                        )
                    }
                    IconButton(
                        onClick = { showDeleteDialog = true },
                        modifier = Modifier.testTag("detail_delete_btn")
                    ) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = "Remove torrent",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${summary.state.label} · ${(Formatters.safeUnitFloat(summary.progress) * 100).toInt()}%",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelLarge
                    )
                    TextButton(onClick = { showHealthDialog = true }) { Text("Transfer health") }
                }
                val storageOperation = actions.storageOperations[summary.infoHash]
                val operationProgress = storageOperation?.progress
                if (storageOperation != null) Text(storageOperation.label, style = MaterialTheme.typography.labelMedium)
                if (storageOperation != null && operationProgress == null) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else {
                    LinearProgressIndicator(
                        progress = { operationProgress ?: Formatters.safeUnitFloat(summary.progress) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            val safeSelectedTab = tabKeys.indexOfFirst { it.first == selectedTab }.coerceAtLeast(0)
            ScrollableTabRow(
                selectedTabIndex = safeSelectedTab,
                edgePadding = 12.dp,
                containerColor = MaterialTheme.colorScheme.background,
                contentColor = MaterialTheme.colorScheme.primary,
                indicator = { tabPositions ->
                    if (safeSelectedTab < tabPositions.size) {
                        TabRowDefaults.PrimaryIndicator(
                            modifier = Modifier.tabIndicatorOffset(tabPositions[safeSelectedTab]),
                            width = 32.dp,
                            height = 3.dp,
                            shape = RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                divider = {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }
            ) {
                tabKeys.forEachIndexed { index, (key, title) ->
                    Tab(
                        selected = safeSelectedTab == index,
                        onClick = { selectedTab = tabKeys[index].first },
                        selectedContentColor = MaterialTheme.colorScheme.primary,
                        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        text = {
                            Text(
                                text = title,
                                fontWeight = if (safeSelectedTab == index) FontWeight.SemiBold else FontWeight.Medium
                            )
                        },
                        modifier = Modifier.testTag("detail_tab_$key")
                    )
                }
            }

            val currentKey = tabKeys.getOrNull(safeSelectedTab)?.first ?: "files"
            AnimatedContent(
                targetState = currentKey,
                transitionSpec = {
                    val fromIdx = tabKeys.indexOfFirst { it.first == initialState }
                    val toIdx = tabKeys.indexOfFirst { it.first == targetState }
                    val forward = toIdx >= fromIdx
                    (slideInHorizontally(tween(200, easing = DetailMotionEase)) { width ->
                        if (forward) width / 5 else -width / 5
                    } + fadeIn(tween(180, easing = DetailMotionEase))) togetherWith
                        (slideOutHorizontally(tween(170, easing = DetailMotionEase)) { width ->
                            if (forward) -width / 6 else width / 6
                        } + fadeOut(tween(130, easing = DetailMotionEase)))
                },
                label = "detail_tab_transition",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { key ->
                when (key) {
                    "overview" -> OverviewAndTmdbTab(
                        details = details,
                        tmdbState = tmdbState,
                        detailMode = detailMode,
                        includeBottomFooter = includeBottomFooter,
                        actions = actions,
                        onEditTmdbQuery = { showTmdbSearchDialog = true },
                        onOpenCategoryPicker = { showCategoryDialog = true },
                        onOpenMoveStorage = { showMoveStorageDialog = true },
                        onOpenRelinkStorage = { showRelinkDialog = true },
                        onOpenSeedLimits = { showSeedLimitsDialog = true },
                        onOpenQrShare = { showQrDialog = true }
                    )
                    "episodes" -> EpisodesTab(
                        infoHash = summary.infoHash,
                        torrentName = summary.name,
                        files = details.files,
                        tmdbState = tmdbState,
                        seasonEpisodes = seasonEpisodes,
                        loadingSeason = loadingSeason,
                        episodeMappings = episodeMappings,
                        defaultSeasonHint = parsedMedia?.seasonNumber,
                        defaultEpisodeHint = parsedMedia?.episodeNumber,
                        includeBottomFooter = includeBottomFooter,
                        onLoadSeason = actions.onLoadTmdbSeason,
                        onAssignMapping = { fileIdx, seasonNum, epNum ->
                            actions.onAssignEpisodeMapping(summary.infoHash, fileIdx, seasonNum, epNum)
                        },
                        onClearMapping = { fileIdx ->
                            actions.onClearEpisodeMapping(summary.infoHash, fileIdx)
                        },
                        onSetFilePriority = { fileIdx, priority ->
                            actions.onSetFilePriority(summary.infoHash, fileIdx, priority)
                        },
                        onOpenFile = { file -> actions.onOpenFile(summary.infoHash, file) },
                        onStreamFile = { file -> actions.onStreamFile(summary.infoHash, file) },
                        onEditTmdbQuery = { showTmdbSearchDialog = true },
                        onRefreshTmdb = { actions.onLoadTmdb(summary.infoHash, summary.name, true, null) }
                    )
                    "state" -> StateTab(
                        details = details,
                        includeBottomFooter = includeBottomFooter,
                        pauseReason = actions.pauseReason,
                        onEditLimits = { showLimitsDialog = true }
                    )
                    "files" -> FilesTab(
                        infoHash = summary.infoHash,
                        files = details.files,
                        includeBottomFooter = includeBottomFooter,
                        onSetPriority = actions.onSetFilePriority,
                        onOpenFile = { actions.onOpenFile(summary.infoHash, it) },
                        onStreamFile = { actions.onStreamFile(summary.infoHash, it) },
                        onRenameFile = { fileIdx, newPath ->
                            actions.onRenameFile(summary.infoHash, fileIdx, newPath)
                        }
                    )
                    "trackers" -> TrackersTab(
                        trackers = details.trackers,
                        includeBottomFooter = includeBottomFooter,
                        onForceReannounce = { actions.onReannounce(summary.infoHash) },
                        onBoostDiscovery = { actions.onBoostPeerDiscovery(summary.infoHash) },
                        onAddTracker = { showAddTrackerDialog = true },
                        onRelated = { actions.onRelatedTorrents(summary.infoHash, summary.name) },
                        onMergeSwarm = { actions.onMergeSwarm(summary.infoHash) },
                        onRemoveTracker = { actions.onRemoveTracker(summary.infoHash, it) }
                    )
                    "peers" -> PeersTab(
                        peers = details.peers,
                        includeBottomFooter = includeBottomFooter,
                        onBoostDiscovery = { actions.onBoostPeerDiscovery(summary.infoHash) },
                        onOpenConnectPeer = { showConnectPeerDialog = true },
                        onBanPeerIp = actions.onBanPeerIp
                    )
                    else -> PiecesTab(
                        details = details,
                        includeBottomFooter = includeBottomFooter
                    )
                }
            }
        }
    }

    if (showDeleteDialog) {
        ConfirmDeleteTorrentDialog(
            count = 1,
            onDismiss = { showDeleteDialog = false },
            onConfirm = { deleteFiles ->
                showDeleteDialog = false
                actions.onDelete(summary.infoHash, deleteFiles)
                if (showBackButton) onBack()
            }
        )
    }

    if (showAddTrackerDialog) {
        var urlText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddTrackerDialog = false },
            title = { Text("Add Tracker URL") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = urlText,
                        onValueChange = { urlText = it },
                        label = { Text("udp://, wss://, or https:// tracker URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Open Tracker Presets:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(PUBLIC_OPEN_TRACKERS_PRESET) { preset ->
                            AssistChip(
                                onClick = { urlText = preset },
                                label = { Text(preset.substringAfter("://").substringBefore('/'), maxLines = 1) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    actions.onAddTracker(summary.infoHash, urlText)
                    showAddTrackerDialog = false
                }) { Text("Add") }
            },
            dismissButton = {
                TextButton(onClick = { showAddTrackerDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showCategoryDialog) {
        CategoryPickerDialog(
            categories = categories,
            currentCategory = summary.category,
            onSelectCategory = { cat ->
                actions.onAssignCategory(summary.infoHash, cat)
                showCategoryDialog = false
            },
            onDismiss = { showCategoryDialog = false }
        )
    }

    if (showHealthDialog) {
        TransferHealthDialog(
            details, actions.pauseReason,
            onDismiss = { showHealthDialog = false },
            onRetry = { actions.onRetryTransfer(summary.infoHash) },
            onRelink = { showRelinkDialog = true },
            onReannounce = { actions.onReannounce(summary.infoHash) }
        )
    }

    if (showRelinkDialog) {
        MoveStorageDialog(
            currentPath = summary.savePath,
            onDismiss = { showRelinkDialog = false },
            onConfirm = { path ->
                showRelinkDialog = false
                actions.onRelinkStorage(summary.infoHash, path)
            },
            relink = true
        )
    }

    if (showMoveStorageDialog) {
        MoveStorageDialog(
            currentPath = summary.savePath,
            onDismiss = { showMoveStorageDialog = false },
            onConfirm = { dest ->
                actions.onMoveStorage(summary.infoHash, dest)
                showMoveStorageDialog = false
            }
        )
    }

    if (showSeedLimitsDialog) {
        PerTorrentSeedLimitsDialog(
            onApply = { ratio, minutes ->
                actions.onSetSeedLimits(summary.infoHash, ratio, minutes)
                showSeedLimitsDialog = false
            },
            onDismiss = { showSeedLimitsDialog = false }
        )
    }

    if (showQrDialog && details.magnetUri.isNotBlank()) {
        QrShareDialog(
            title = summary.name,
            payload = details.magnetUri,
            onDismiss = { showQrDialog = false }
        )
    }

    if (showConnectPeerDialog) {
        ConnectPeerDialog(
            onConnect = { ip, port ->
                actions.onConnectPeer(summary.infoHash, ip, port)
                showConnectPeerDialog = false
            },
            onDismiss = { showConnectPeerDialog = false }
        )
    }

    if (showLimitsDialog) {
        var downText by remember { mutableStateOf(details.downloadLimitKiB.toString()) }
        var upText by remember { mutableStateOf(details.uploadLimitKiB.toString()) }
        AlertDialog(
            onDismissRequest = { showLimitsDialog = false },
            title = { Text("Per-Torrent Speed Limits") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = downText,
                        onValueChange = { downText = it.filter(Char::isDigit) },
                        label = { Text("Download limit (KiB/s, 0 = unlimited)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = upText,
                        onValueChange = { upText = it.filter(Char::isDigit) },
                        label = { Text("Upload limit (KiB/s, 0 = unlimited)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    actions.onSetRateLimits(
                        summary.infoHash,
                        downText.toIntOrNull() ?: 0,
                        upText.toIntOrNull() ?: 0
                    )
                    showLimitsDialog = false
                }) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { showLimitsDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showTmdbSearchDialog) {
        var queryDraft by remember(summary.name) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showTmdbSearchDialog = false },
            title = { Text("Search TMDB Title") },
            text = {
                OutlinedTextField(
                    value = queryDraft,
                    onValueChange = { queryDraft = it },
                    label = { Text("Movie or series title") },
                    placeholder = { Text("e.g. Inception 2010") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (queryDraft.isNotBlank()) {
                            actions.onLoadTmdb(summary.infoHash, summary.name, true, queryDraft.trim())
                        }
                        showTmdbSearchDialog = false
                    }
                ) { Text("Search") }
            },
            dismissButton = {
                TextButton(onClick = { showTmdbSearchDialog = false }) { Text("Cancel") }
            }
        )
    }
}


@Composable
private fun OverviewAndTmdbTab(
    details: TorrentDetailsUi,
    tmdbState: TmdbLookupState,
    detailMode: TorrentDetailMode,
    includeBottomFooter: Boolean,
    actions: TorrentDetailActions,
    onEditTmdbQuery: () -> Unit,
    onOpenCategoryPicker: () -> Unit,
    onOpenMoveStorage: () -> Unit,
    onOpenRelinkStorage: () -> Unit,
    onOpenSeedLimits: () -> Unit,
    onOpenQrShare: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val s = details.summary

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        AnimatedContent(
            targetState = detailMode,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "overview_mode_hero"
        ) { mode ->
            if (mode == TorrentDetailMode.MEDIA) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    TmdbHeroCard(
                        tmdbState = tmdbState,
                        onRefresh = { actions.onLoadTmdb(s.infoHash, s.name, true, null) },
                        onEditQuery = onEditTmdbQuery,
                        onOpenMediaSettings = actions.onMediaSettings,
                        onOpenMoreInfo = actions.onOpenMoreInfo
                    )
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TorrentStateBadge(state = s.state)
                                Text(
                                    text = String.format(Locale.US, "%.1f%%", Formatters.safeUnitFloat(s.progress) * 100f),
                                    style = MonoTelemetryStyle,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            val isActive = s.state == TorrentState.DOWNLOADING ||
                                s.state == TorrentState.CHECKING ||
                                s.state == TorrentState.METADATA
                            DropletAnimatedProgressBar(
                                progress = s.progress,
                                color = torrentStateColor(s.state),
                                isActive = isActive,
                                indeterminate = s.state == TorrentState.METADATA && s.progress <= 0f,
                                height = 8.dp
                            )
                            TorrentCoreMetadataRows(details = details)
                        }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    StandardSwarmTelemetryCard(details = details)
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = "Torrent Metadata",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            TorrentCoreMetadataRows(details = details)
                        }
                    }
                }
            }
        }

        TorrentAdvancedControlsCard(
            queuePosition = s.queuePosition,
            forceStart = s.forceStart,
            superSeeding = s.superSeeding,
            category = s.category,
            hasMagnetUri = details.magnetUri.isNotBlank(),
            onToggleForceStart = { actions.onSetForceStart(s.infoHash, it) },
            onToggleSuperSeeding = { actions.onSetSuperSeeding(s.infoHash, it) },
            onOpenCategoryPicker = onOpenCategoryPicker,
            onOpenMoveStorage = onOpenMoveStorage,
            onOpenSeedLimits = onOpenSeedLimits,
            onOpenQrShare = onOpenQrShare,
            onQueueTop = { actions.onQueueTop(s.infoHash) },
            onQueueUp = { actions.onQueueUp(s.infoHash) },
            onQueueDown = { actions.onQueueDown(s.infoHash) },
            onQueueBottom = { actions.onQueueBottom(s.infoHash) }
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Sequential download", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Download pieces in order for media streaming",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = s.sequential,
                        onCheckedChange = { actions.onSetSequential(s.infoHash, it) }
                    )
                }
                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("First & last piece priority", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Prioritize header and footer pieces first",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = s.firstLastPiecePriority,
                        onCheckedChange = { actions.onSetFirstLastPiece(s.infoHash, it) }
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = {
                    val magnet = details.magnetUri
                    if (magnet.isNotBlank()) {
                        clipboard.setText(AnnotatedString(magnet))
                        actions.onMessage("Magnet URI copied")
                    }
                },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Copy Magnet")
            }
            OutlinedButton(
                onClick = { actions.onExportTorrent(s.infoHash) },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Save .torrent")
            }
        }

        if (s.state == TorrentState.ERROR || s.errorMessage != null) {
            Button(
                onClick = { actions.onRetryTransfer(s.infoHash) },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Retry transfer") }
        }
        OutlinedButton(
            onClick = onOpenRelinkStorage,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Relink existing files") }

        OutlinedButton(
            onClick = { actions.onDesktopHandoff(s.infoHash) },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Send to desktop") }

        if (details.safExportPending && s.progress >= 1f) {
            OutlinedButton(
                onClick = { actions.onRetryStorageExport(s.infoHash) },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Retry folder export") }
        }

        OutlinedButton(
            onClick = { actions.onRecheck(s.infoHash) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Force Hash Recheck")
        }

        if (includeBottomFooter) {
            FloatingNavFooterSpacer()
        }
    }
}

@Composable
private fun StandardSwarmTelemetryCard(details: TorrentDetailsUi) {
    val s = details.summary
    val semantic = DropletThemeTokens.semantic
    val isActive = s.state == TorrentState.DOWNLOADING ||
        s.state == TorrentState.CHECKING ||
        s.state == TorrentState.METADATA
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("standard_swarm_card")
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TorrentStateBadge(state = s.state)
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = CircleShape
                    ) {
                        Text(
                            text = "Standard Mode",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                Text(
                    text = String.format(Locale.US, "%.1f%%", Formatters.safeUnitFloat(s.progress) * 100f),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                DropletAnimatedProgressBar(
                    progress = s.progress,
                    color = torrentStateColor(s.state),
                    isActive = isActive,
                    indeterminate = s.state == TorrentState.METADATA && s.progress <= 0f,
                    height = 9.dp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${Formatters.formatBytes(s.downloadedBytes)} of ${Formatters.formatBytes(s.totalSizeBytes)}",
                        style = MonoTelemetryStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Ratio ${String.format(Locale.US, "%.2f", Formatters.safeNonNegFloat(s.ratio))}",
                        style = MonoTelemetryStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StandardMetricTile(
                    label = "Download",
                    value = "↓ ${Formatters.formatSpeed(s.downloadSpeedBytes)}",
                    accent = semantic.downloadingOnContainer,
                    modifier = Modifier.weight(1f)
                )
                StandardMetricTile(
                    label = "Upload",
                    value = "↑ ${Formatters.formatSpeed(s.uploadSpeedBytes)}",
                    accent = semantic.seedingOnContainer,
                    modifier = Modifier.weight(1f)
                )
                StandardMetricTile(
                    label = "ETA",
                    value = Formatters.formatEta(s.etaSeconds),
                    accent = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Seeds ${s.connectedSeeds}/${s.totalSeeds} • Peers ${s.connectedPeers}/${s.totalPeers}",
                        style = MonoTelemetryStyle,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Avail ${String.format(Locale.US, "%.2fx", Formatters.safeNonNegFloat(details.availability))}",
                        style = MonoTelemetryStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun StandardMetricTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MonoTelemetryStyle,
                fontWeight = FontWeight.SemiBold,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun TorrentCoreMetadataRows(details: TorrentDetailsUi) {
    val s = details.summary
    DetailKeyValue("InfoHash", s.infoHash, monospace = true)
    DetailKeyValue("Save location", s.savePath)
    DetailKeyValue("Total size", Formatters.formatBytes(s.totalSizeBytes))
    DetailKeyValue("Added on", Formatters.formatDateTime(s.addedAtMillis))
    if (details.creationDateMillis > 0L) {
        DetailKeyValue("Created on", Formatters.formatDateTime(details.creationDateMillis))
    }
    if (details.createdBy.isNotBlank()) {
        DetailKeyValue("Created by", details.createdBy)
    }
    if (details.comment.isNotBlank()) {
        DetailKeyValue("Comment", details.comment)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TmdbHeroCard(
    tmdbState: TmdbLookupState,
    onRefresh: () -> Unit,
    onEditQuery: () -> Unit,
    onOpenMediaSettings: () -> Unit,
    onOpenMoreInfo: (TmdbMediaUi) -> Unit
) {
    val semantic = DropletThemeTokens.semantic
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth().testTag("tmdb_hero_card")
    ) {
        when (tmdbState) {
            is TmdbLookupState.Idle,
            is TmdbLookupState.Loading -> {
                val queryLabel = (tmdbState as? TmdbLookupState.Loading)?.query ?: "media metadata"
                Row(
                    modifier = Modifier.fillMaxWidth().padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                    Text(
                        text = "Matching \"$queryLabel\" on TMDB...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            is TmdbLookupState.NotConfigured -> {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AnimatedMediaPlaceholderVector(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text("TMDB Media Metadata", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Add a TMDB key or read token to display posters, ratings, and series episodes.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(onClick = onOpenMediaSettings) { Text("Media settings") }
                    }
                }
            }

            is TmdbLookupState.NotFound -> {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AnimatedMediaPlaceholderVector(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("No TMDB match for \"${tmdbState.queryUsed}\"", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Tap Search to enter a custom movie or series title.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = onEditQuery) {
                        Text("Search")
                    }
                }
            }

            is TmdbLookupState.Error -> {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("TMDB lookup unavailable", style = MaterialTheme.typography.titleSmall, color = semantic.errorOnContainer)
                        Text(
                            text = tmdbState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = onRefresh) { Text("Retry") }
                }
            }

            is TmdbLookupState.Found -> {
                TmdbFoundContent(
                    media = tmdbState.media,
                    onEditQuery = onEditQuery,
                    onOpenMoreInfo = { onOpenMoreInfo(tmdbState.media) }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TmdbFoundContent(
    media: TmdbMediaUi,
    onEditQuery: () -> Unit,
    onOpenMoreInfo: () -> Unit
) {
    val semantic = DropletThemeTokens.semantic
    val cardSurface = MaterialTheme.colorScheme.surfaceContainerLow
    Column(modifier = Modifier.fillMaxWidth()) {
        Box(modifier = Modifier.fillMaxWidth()) {
            if (media.backdropUrl.isNotBlank()) {
                AsyncImage(
                    model = media.backdropUrl,
                    contentDescription = "${media.title} backdrop",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    cardSurface.copy(alpha = 0.88f),
                                    cardSurface.copy(alpha = 0.94f),
                                    cardSurface
                                )
                            )
                        )
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        top = if (media.backdropUrl.isNotBlank()) 64.dp else 16.dp,
                        start = 16.dp,
                        end = 16.dp,
                        bottom = 12.dp
                    ),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
                    modifier = Modifier
                        .width(104.dp)
                        .aspectRatio(2f / 3f)
                ) {
                    if (media.posterUrl.isNotBlank()) {
                        AsyncImage(
                            model = media.posterUrl,
                            contentDescription = "${media.title} poster",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        AnimatedMediaPlaceholderVector(modifier = Modifier.fillMaxSize())
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = CircleShape
                        ) {
                            Text(
                                text = media.mediaType,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                        if (media.voteAverage.isFinite() && media.voteAverage > 0.0) {
                            Surface(
                                color = semantic.checking.copy(alpha = 0.18f),
                                shape = CircleShape
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(Icons.Default.Star, contentDescription = null, tint = semantic.checkingOnContainer, modifier = Modifier.size(12.dp))
                                    Text(
                                        text = String.format(Locale.US, "%.1f", media.voteAverage),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = semantic.checkingOnContainer
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        text = media.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitleBits = buildList {
                        if (media.releaseDate.length >= 4) add(media.releaseDate.take(4))
                        if (media.runtimeMinutes > 0) add("${media.runtimeMinutes} min")
                        if (media.directorOrCreator.isNotBlank()) add(media.directorOrCreator)
                    }
                    if (subtitleBits.isNotEmpty()) {
                        Text(
                            text = subtitleBits.joinToString(" • "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = onEditQuery) {
                    Icon(Icons.Default.Edit, contentDescription = "Change TMDB match")
                }
            }
        }

        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (media.tagline.isNotBlank()) {
                Text(
                    text = "\"${media.tagline}\"",
                    style = MaterialTheme.typography.bodySmall,
                    fontStyle = FontStyle.Italic,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (media.genres.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    media.genres.forEach { genre ->
                        AssistChip(
                            onClick = {},
                            label = { Text(genre, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
            if (media.overview.isNotBlank()) {
                Text("Synopsis", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = media.overview,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (media.cast.isNotEmpty()) {
                Text("Cast", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = media.cast.joinToString(", "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            FilledTonalButton(
                onClick = onOpenMoreInfo,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("tmdb_more_info_btn")
            ) {
                Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("More Info")
            }
            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}

private data class ResolvedEpisodeFile(
    val file: TorrentFileItem,
    val seasonNumber: Int?,
    val episodeNumber: Int?,
    val endEpisodeNumber: Int?,
    val isManual: Boolean
)

@Composable
private fun EpisodesTab(
    infoHash: String,
    torrentName: String,
    files: List<TorrentFileItem>,
    tmdbState: TmdbLookupState,
    seasonEpisodes: Map<Int, List<TmdbEpisodeUi>>,
    loadingSeason: Int?,
    episodeMappings: Map<Int, Pair<Int, Int>>,
    defaultSeasonHint: Int?,
    defaultEpisodeHint: Int?,
    includeBottomFooter: Boolean,
    onLoadSeason: (Int, Int) -> Unit,
    onAssignMapping: (Int, Int, Int) -> Unit,
    onClearMapping: (Int) -> Unit,
    onSetFilePriority: (Int, FilePriorityLevel) -> Unit,
    onOpenFile: (TorrentFileItem) -> Unit,
    onStreamFile: (TorrentFileItem) -> Unit,
    onEditTmdbQuery: () -> Unit,
    onRefreshTmdb: () -> Unit
) {
    val tmdbMedia = (tmdbState as? TmdbLookupState.Found)?.media
    val availableSeasons = remember(tmdbMedia?.seasons, seasonEpisodes.keys, defaultSeasonHint) {
        val fromMedia = tmdbMedia?.seasons.orEmpty()
        when {
            fromMedia.isNotEmpty() -> fromMedia.map { it.seasonNumber }.distinct()
            seasonEpisodes.isNotEmpty() -> seasonEpisodes.keys.sorted()
            defaultSeasonHint != null -> listOf(defaultSeasonHint)
            else -> listOf(1)
        }
    }

    var selectedSeason by remember(infoHash, availableSeasons) {
        mutableIntStateOf(
            tmdbMedia?.detectedSeason?.takeIf { it in availableSeasons }
                ?: defaultSeasonHint?.takeIf { it in availableSeasons }
                ?: availableSeasons.firstOrNull { it >= 1 }
                ?: availableSeasons.firstOrNull()
                ?: 1
        )
    }

    LaunchedEffect(tmdbMedia?.id, selectedSeason) {
        if (tmdbMedia != null && tmdbMedia.mediaType == "TV Series") {
            onLoadSeason(tmdbMedia.id, selectedSeason)
        }
    }

    val candidateVideoFiles = remember(files) {
        val videos = files.filter {
            val path = it.path.ifBlank { it.name }
            TorrentMediaParser.isVideoFile(path) && !TorrentMediaParser.isSampleOrExtraFile(path)
        }
        videos.ifEmpty { files }
    }

    val resolvedFiles = remember(candidateVideoFiles, episodeMappings, selectedSeason, defaultSeasonHint, defaultEpisodeHint) {
        candidateVideoFiles.map { file ->
            val manual = episodeMappings[file.index]
            if (manual != null) {
                ResolvedEpisodeFile(
                    file = file,
                    seasonNumber = manual.first,
                    episodeNumber = manual.second,
                    endEpisodeNumber = null,
                    isManual = true
                )
            } else {
                val parsed = TorrentMediaParser.parseEpisodeFromFilePath(
                    filePath = file.path.ifBlank { file.name },
                    defaultSeason = selectedSeason
                )
                if (parsed != null) {
                    ResolvedEpisodeFile(
                        file = file,
                        seasonNumber = parsed.seasonNumber,
                        episodeNumber = parsed.episodeNumber,
                        endEpisodeNumber = parsed.endEpisodeNumber,
                        isManual = false
                    )
                } else if (candidateVideoFiles.size == 1 && defaultEpisodeHint != null) {
                    ResolvedEpisodeFile(
                        file = file,
                        seasonNumber = defaultSeasonHint ?: selectedSeason,
                        episodeNumber = defaultEpisodeHint,
                        endEpisodeNumber = null,
                        isManual = false
                    )
                } else {
                    ResolvedEpisodeFile(
                        file = file,
                        seasonNumber = null,
                        episodeNumber = null,
                        endEpisodeNumber = null,
                        isManual = false
                    )
                }
            }
        }
    }

    val episodesInSeason = seasonEpisodes[selectedSeason].orEmpty()
    val unmatchedFiles = remember(resolvedFiles) {
        resolvedFiles.filter { it.episodeNumber == null || it.seasonNumber == null }
    }

    var assigningForEpisode by remember { mutableStateOf<TmdbEpisodeUi?>(null) }
    var assigningForFile by remember { mutableStateOf<ResolvedEpisodeFile?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("episodes_tab_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (tmdbState is TmdbLookupState.Loading) {
            item(key = "ep_loading") {
                Card(shape = RoundedCornerShape(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                        Text("Loading TMDB series episodes...", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        } else if (tmdbMedia == null) {
            item(key = "ep_no_tmdb") {
                Card(shape = RoundedCornerShape(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AnimatedMediaPlaceholderVector(
                            modifier = Modifier.size(54.dp).clip(RoundedCornerShape(12.dp))
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Series Info Needed", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = when (tmdbState) {
                                    is TmdbLookupState.NotConfigured -> "Paste your TMDB API key in Settings → Media & playback to fetch episode posters and synopses."
                                    is TmdbLookupState.Error -> tmdbState.message
                                    else -> "Could not match \"$torrentName\" to a TMDB TV series yet."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (tmdbState is TmdbLookupState.NotFound) {
                            TextButton(onClick = onEditTmdbQuery) { Text("Search") }
                        } else if (tmdbState is TmdbLookupState.Error) {
                            TextButton(onClick = onRefreshTmdb) { Text("Retry") }
                        }
                    }
                }
            }
        }

        if (availableSeasons.isNotEmpty() && tmdbMedia?.mediaType == "TV Series") {
            item(key = "season_chips") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(availableSeasons, key = { it }) { seasonNum ->
                        val label = tmdbMedia.seasons.firstOrNull { it.seasonNumber == seasonNum }?.name
                            ?: if (seasonNum == 0) "Specials" else "Season $seasonNum"
                        FilterChip(
                            selected = selectedSeason == seasonNum,
                            onClick = {
                                selectedSeason = seasonNum
                                onLoadSeason(tmdbMedia.id, seasonNum)
                            },
                            label = { Text(label) },
                            modifier = Modifier.testTag("episode_season_chip_$seasonNum")
                        )
                    }
                }
            }
        }

        if (unmatchedFiles.isNotEmpty()) {
            item(key = "unmatched_header") {
                val semantic = DropletThemeTokens.semantic
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = semantic.checking.copy(alpha = 0.14f)
                    ),
                    border = BorderStroke(1.dp, semantic.checking.copy(alpha = 0.35f))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "${unmatchedFiles.size} file(s) need episode assignment",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Tap Assign to specify which season and episode a file belongs to.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        unmatchedFiles.forEach { item ->
                            val isQueued = item.file.priority != FilePriorityLevel.IGNORE
                            val progress = if (item.file.sizeBytes > 0L) {
                                Formatters.safeUnitFloat(item.file.downloadedBytes.toFloat() / item.file.sizeBytes.toFloat())
                            } else 0f
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.file.name,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${Formatters.formatBytes(item.file.sizeBytes)} • ${(progress * 100f).toInt()}%",
                                            style = MonoTelemetryStyle,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (progress >= 0.999f) {
                                        IconButton(onClick = { onOpenFile(item.file) }) {
                                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Open file")
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            onSetFilePriority(
                                                item.file.index,
                                                if (isQueued) FilePriorityLevel.IGNORE else FilePriorityLevel.NORMAL
                                            )
                                        }
                                    ) {
                                        Icon(
                                            imageVector = if (isQueued) Icons.Default.PlaylistRemove else Icons.Default.PlaylistAdd,
                                            contentDescription = if (isQueued) "Remove from queue" else "Add to queue"
                                        )
                                    }
                                    TextButton(onClick = { assigningForFile = item }) {
                                        Text("Assign")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (loadingSeason == selectedSeason && episodesInSeason.isEmpty()) {
            item(key = "season_loading") {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }
        } else if (episodesInSeason.isNotEmpty()) {
            itemsIndexed(
                episodesInSeason,
                key = { index, ep -> "${index}_${ep.id}_s${ep.seasonNumber}e${ep.episodeNumber}" }
            ) { _, ep ->
                val matched = resolvedFiles.filter { f ->
                    f.seasonNumber == ep.seasonNumber &&
                        (f.episodeNumber == ep.episodeNumber ||
                            (f.episodeNumber != null && f.endEpisodeNumber != null &&
                                ep.episodeNumber in f.episodeNumber..f.endEpisodeNumber))
                }
                TmdbEpisodeCard(
                    episode = ep,
                    matchedFiles = matched,
                    onToggleQueue = { file ->
                        val isQueued = file.priority != FilePriorityLevel.IGNORE
                        onSetFilePriority(
                            file.index,
                            if (isQueued) FilePriorityLevel.IGNORE else FilePriorityLevel.NORMAL
                        )
                    },
                    onOpenFile = onOpenFile,
                    onStreamFile = onStreamFile,
                    onPickFileForEpisode = { assigningForEpisode = ep },
                    onClearManualFile = { fileIndex -> onClearMapping(fileIndex) }
                )
            }
        } else if (resolvedFiles.isNotEmpty()) {
            itemsIndexed(resolvedFiles, key = { index, resolved -> "${index}_file_${resolved.file.index}" }) { _, resolved ->
                val file = resolved.file
                val isQueued = file.priority != FilePriorityLevel.IGNORE
                val progress = if (file.sizeBytes > 0L) {
                    Formatters.safeUnitFloat(file.downloadedBytes.toFloat() / file.sizeBytes.toFloat())
                } else 0f
                val epLabel = if (resolved.seasonNumber != null && resolved.episodeNumber != null) {
                    String.format(Locale.US, "S%02dE%02d", resolved.seasonNumber, resolved.episodeNumber)
                } else {
                    "Unassigned Episode"
                }

                val semantic = DropletThemeTokens.semantic
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            AnimatedMediaPlaceholderVector(
                                modifier = Modifier
                                    .width(88.dp)
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(epLabel, style = MonoTelemetryStyle, color = MaterialTheme.colorScheme.primary)
                                Text(file.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(
                                    text = "${Formatters.formatBytes(file.downloadedBytes)} / ${Formatters.formatBytes(file.sizeBytes)}",
                                    style = MonoTelemetryStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        DropletAnimatedProgressBar(
                            progress = progress,
                            color = if (progress >= 0.999f) semantic.seeding else semantic.downloading,
                            isActive = isQueued && progress < 0.999f,
                            height = 6.dp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { assigningForFile = resolved }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Set Episode")
                            }
                            Button(
                                onClick = {
                                    onSetFilePriority(
                                        file.index,
                                        if (isQueued) FilePriorityLevel.IGNORE else FilePriorityLevel.NORMAL
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = if (isQueued) Icons.Default.PlaylistRemove else Icons.Default.PlaylistAdd,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (isQueued) "Remove Queue" else "Add Queue")
                            }
                            if (StorageUtils.isStreamableMediaFile(file.name)) {
                                IconButton(onClick = { onStreamFile(file) }) {
                                    Icon(Icons.Default.PlayCircle, contentDescription = "Stream episode", tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                            if (progress >= 0.999f) {
                                FilledTonalOpenButton(onClick = { onOpenFile(file) })
                            }
                        }
                    }
                }
            }
        }

        if (includeBottomFooter) {
            item(key = "episodes_footer") { FloatingNavFooterSpacer() }
        }
    }

    assigningForEpisode?.let { targetEp ->
        AssignFileToEpisodeDialog(
            episode = targetEp,
            allFiles = candidateVideoFiles,
            resolvedFiles = resolvedFiles,
            onDismiss = { assigningForEpisode = null },
            onSelectFile = { file ->
                onAssignMapping(file.index, targetEp.seasonNumber, targetEp.episodeNumber)
                assigningForEpisode = null
            },
            onClearManual = { fileIndex ->
                onClearMapping(fileIndex)
                assigningForEpisode = null
            }
        )
    }

    assigningForFile?.let { targetFile ->
        AssignEpisodeToFileDialog(
            resolvedFile = targetFile,
            defaultSeason = targetFile.seasonNumber ?: selectedSeason,
            loadedEpisodes = seasonEpisodes,
            onDismiss = { assigningForFile = null },
            onConfirm = { sNum, eNum ->
                onAssignMapping(targetFile.file.index, sNum, eNum)
                assigningForFile = null
            },
            onClear = {
                onClearMapping(targetFile.file.index)
                assigningForFile = null
            }
        )
    }
}

@Composable
private fun FilledTonalOpenButton(onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
        )
    ) {
        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Open episode", modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text("Open")
    }
}

@Composable
private fun TmdbEpisodeCard(
    episode: TmdbEpisodeUi,
    matchedFiles: List<ResolvedEpisodeFile>,
    onToggleQueue: (TorrentFileItem) -> Unit,
    onOpenFile: (TorrentFileItem) -> Unit,
    onStreamFile: (TorrentFileItem) -> Unit,
    onPickFileForEpisode: () -> Unit,
    onClearManualFile: (Int) -> Unit
) {
    var expandedOverview by remember(episode.id) { mutableStateOf(false) }
    val epCode = String.format(Locale.US, "S%02dE%02d", episode.seasonNumber, episode.episodeNumber)
    val semantic = DropletThemeTokens.semantic

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("episode_card_${epCode.lowercase()}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .width(124.dp)
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(12.dp))
                ) {
                    if (episode.stillUrl.isNotBlank()) {
                        AsyncImage(
                            model = episode.stillUrl,
                            contentDescription = "$epCode ${episode.name}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        AnimatedMediaPlaceholderVector(modifier = Modifier.fillMaxSize())
                    }
                    Surface(
                        color = Color.Black.copy(alpha = 0.68f),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                    ) {
                        Text(
                            text = epCode,
                            style = MonoTelemetryStyle,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = episode.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = buildList {
                        if (episode.airDate.isNotBlank()) add(episode.airDate)
                        if (episode.runtimeMinutes > 0) add("${episode.runtimeMinutes}m")
                        if (episode.voteAverage.isFinite() && episode.voteAverage > 0.0) {
                            add("★ ${String.format(Locale.US, "%.1f", episode.voteAverage)}")
                        }
                    }
                    if (meta.isNotEmpty()) {
                        Text(
                            text = meta.joinToString(" • "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (episode.overview.isNotBlank()) {
                Text(
                    text = episode.overview,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (expandedOverview) Int.MAX_VALUE else 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .animateContentSize()
                        .clickable { expandedOverview = !expandedOverview }
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.18f))

            if (matchedFiles.isEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "No torrent file linked yet",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(onClick = onPickFileForEpisode) {
                        Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Assign File")
                    }
                }
            } else {
                matchedFiles.forEach { resolved ->
                    val file = resolved.file
                    val progress = if (file.sizeBytes > 0L) {
                        Formatters.safeUnitFloat(file.downloadedBytes.toFloat() / file.sizeBytes.toFloat())
                    } else 0f
                    val isQueued = file.priority != FilePriorityLevel.IGNORE
                    val isComplete = progress >= 0.999f

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = file.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${Formatters.formatBytes(file.downloadedBytes)} / ${Formatters.formatBytes(file.sizeBytes)}" +
                                            if (resolved.isManual) " • Manual link" else " • Auto-matched",
                                        style = MonoTelemetryStyle,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = onPickFileForEpisode) {
                                    Icon(Icons.Default.Edit, contentDescription = "Change linked file", modifier = Modifier.size(18.dp))
                                }
                                if (resolved.isManual) {
                                    IconButton(onClick = { onClearManualFile(file.index) }) {
                                        Icon(Icons.Default.LinkOff, contentDescription = "Clear manual link", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                            DropletAnimatedProgressBar(
                                progress = progress,
                                color = if (isComplete) semantic.seeding else semantic.downloading,
                                isActive = isQueued && !isComplete,
                                height = 6.dp
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = { onToggleQueue(file) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("ep_queue_${epCode.lowercase()}")
                                ) {
                                    Icon(
                                        imageVector = if (isQueued) Icons.Default.PlaylistRemove else Icons.Default.PlaylistAdd,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (isQueued) "Remove" else "Queue")
                                }
                                if (StorageUtils.isStreamableMediaFile(file.name)) {
                                    IconButton(onClick = { onStreamFile(file) }) {
                                        Icon(
                                            Icons.Default.PlayCircle,
                                            contentDescription = "Stream episode",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                Button(
                                    onClick = { onOpenFile(file) },
                                    enabled = isComplete,
                                    modifier = Modifier.testTag("ep_open_${epCode.lowercase()}")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Open")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AssignFileToEpisodeDialog(
    episode: TmdbEpisodeUi,
    allFiles: List<TorrentFileItem>,
    resolvedFiles: List<ResolvedEpisodeFile>,
    onDismiss: () -> Unit,
    onSelectFile: (TorrentFileItem) -> Unit,
    onClearManual: (Int) -> Unit
) {
    val epCode = String.format(Locale.US, "S%02dE%02d", episode.seasonNumber, episode.episodeNumber)
    val resolvedMap = remember(resolvedFiles) { resolvedFiles.associateBy { it.file.index } }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Link File to $epCode") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = episode.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (allFiles.isEmpty()) {
                    Text("No files available in torrent metadata yet.")
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(allFiles, key = { index, file -> "${index}_${file.index}" }) { _, file ->
                            val r = resolvedMap[file.index]
                            val currentlyThis = r?.seasonNumber == episode.seasonNumber && r.episodeNumber == episode.episodeNumber
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (currentlyThis) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                },
                                border = if (currentlyThis) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSelectFile(file) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(file.name, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        val badge = when {
                                            r?.seasonNumber != null && r.episodeNumber != null ->
                                                String.format(Locale.US, "Currently S%02dE%02d", r.seasonNumber, r.episodeNumber)
                                            else -> "Unassigned"
                                        }
                                        Text(
                                            text = "${Formatters.formatBytes(file.sizeBytes)} • $badge",
                                            style = MonoTelemetryStyle,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (currentlyThis) {
                                        Icon(Icons.Default.CheckCircle, contentDescription = "Linked", tint = MaterialTheme.colorScheme.primary)
                                        if (r.isManual) {
                                            IconButton(onClick = { onClearManual(file.index) }) {
                                                Icon(Icons.Default.LinkOff, contentDescription = "Unlink")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun AssignEpisodeToFileDialog(
    resolvedFile: ResolvedEpisodeFile,
    defaultSeason: Int,
    loadedEpisodes: Map<Int, List<TmdbEpisodeUi>>,
    onDismiss: () -> Unit,
    onConfirm: (seasonNumber: Int, episodeNumber: Int) -> Unit,
    onClear: () -> Unit
) {
    var seasonText by remember { mutableStateOf((resolvedFile.seasonNumber ?: defaultSeason).coerceAtLeast(0).toString()) }
    var episodeText by remember { mutableStateOf((resolvedFile.episodeNumber ?: 1).coerceAtLeast(1).toString()) }
    val seasonNum = seasonText.toIntOrNull() ?: defaultSeason
    val knownEpisodes = loadedEpisodes[seasonNum].orEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Assign Episode") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = resolvedFile.file.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = seasonText,
                        onValueChange = { seasonText = it.filter(Char::isDigit) },
                        label = { Text("Season") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = episodeText,
                        onValueChange = { episodeText = it.filter(Char::isDigit) },
                        label = { Text("Episode") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (knownEpisodes.isNotEmpty()) {
                    Text("Or tap a TMDB episode from Season $seasonNum:", style = MaterialTheme.typography.labelMedium)
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 180.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        itemsIndexed(knownEpisodes, key = { index, ep -> "${index}_${ep.id}_s${ep.seasonNumber}e${ep.episodeNumber}" }) { _, ep ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onConfirm(ep.seasonNumber, ep.episodeNumber)
                                    }
                            ) {
                                Text(
                                    text = String.format(Locale.US, "S%02dE%02d • %s", ep.seasonNumber, ep.episodeNumber, ep.name),
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val s = seasonText.toIntOrNull() ?: defaultSeason
                    val e = episodeText.toIntOrNull() ?: 1
                    onConfirm(s, e)
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            Row {
                if (resolvedFile.isManual) {
                    TextButton(onClick = onClear) { Text("Reset Auto") }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@Composable
private fun StateTab(
    details: TorrentDetailsUi,
    includeBottomFooter: Boolean,
    pauseReason: String?,
    onEditLimits: () -> Unit
) {
    val summary = details.summary
    val semantic = DropletThemeTokens.semantic
    val progress = Formatters.safeUnitFloat(summary.progress)
    val active = summary.state == TorrentState.DOWNLOADING || summary.state == TorrentState.SEEDING
    val down = Formatters.formatSpeed(summary.downloadSpeedBytes)
    val up = Formatters.formatSpeed(summary.uploadSpeedBytes)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
        ) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    TorrentStateBadge(summary.state)
                    Text((progress * 100).toInt().toString() + "%", style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold)
                }
                DropletAnimatedProgressBar(progress, torrentStateColor(summary.state), isActive = active)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(Formatters.formatBytes(summary.downloadedBytes) + " of " + Formatters.formatBytes(summary.totalSizeBytes),
                        style = MaterialTheme.typography.labelMedium)
                    if (summary.etaSeconds > 0) Text(Formatters.formatEta(summary.etaSeconds) + " left",
                        style = MaterialTheme.typography.labelMedium)
                }
                summary.errorMessage?.takeIf { it.isNotBlank() }?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                if (summary.state == TorrentState.PAUSED || summary.state == TorrentState.QUEUED) {
                    pauseReason?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall) }
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ActivitySpeedTile("Download", down, semantic.downloadingOnContainer, Modifier.weight(1f))
            ActivitySpeedTile("Upload", up, semantic.seedingOnContainer, Modifier.weight(1f))
        }

        ActivitySection("Speed history") {
            SpeedSparklineChart(samples = details.speedHistory)
        }

        ActivitySection("Swarm") {
            DetailKeyValue("Seeds connected", summary.connectedSeeds.toString() + " / " + summary.totalSeeds, monospace = true)
            DetailKeyValue("Peers connected", summary.connectedPeers.toString() + " / " + summary.totalPeers, monospace = true)
            DetailKeyValue("Availability", String.format(Locale.US, "%.2fx", Formatters.safeNonNegFloat(details.availability)), monospace = true)
            if (details.totalPieces > 0) DetailKeyValue("Pieces verified",
                details.completedPieces.toString() + " / " + details.totalPieces, monospace = true)
        }

        ActivitySection("Transfer totals") {
            DetailKeyValue("Downloaded", Formatters.formatBytes(summary.downloadedBytes), monospace = true)
            DetailKeyValue("Uploaded", Formatters.formatBytes(summary.uploadedBytes), monospace = true)
            DetailKeyValue("Share ratio", String.format(Locale.US, "%.2f", Formatters.safeNonNegFloat(summary.ratio)), monospace = true)
            DetailKeyValue("Wasted data", Formatters.formatBytes(details.wastedBytes), monospace = true)
        }

        ActivitySection("Speed limits") {
            fun limit(value: Int) = if (value <= 0) "Unlimited" else value.toString() + " KiB/s"
            DetailKeyValue("Download", limit(details.downloadLimitKiB))
            DetailKeyValue("Upload", limit(details.uploadLimitKiB))
            OutlinedButton(onClick = onEditLimits, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Edit torrent limits")
            }
        }
        if (includeBottomFooter) FloatingNavFooterSpacer()
    }
}

@Composable
private fun ActivitySpeedTile(title: String, speed: String, tint: Color, modifier: Modifier) {
    Surface(modifier, shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = tint)
            Text(speed, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ActivitySection(title: String, content: @Composable ColumnScope.() -> Unit) {
    val base = MaterialTheme.colorScheme.surfaceContainerLow
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = livingSurfaceColor(base),
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(Modifier.livingSurfaceArt(LivingRole.PANEL, base).padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
private fun FilesTab(
    infoHash: String,
    files: List<TorrentFileItem>,
    includeBottomFooter: Boolean,
    onSetPriority: (String, Int, FilePriorityLevel) -> Unit,
    onOpenFile: (TorrentFileItem) -> Unit,
    onStreamFile: (TorrentFileItem) -> Unit,
    onRenameFile: (Int, String) -> Unit
) {
    if (files.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Metadata not available yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val semantic = DropletThemeTokens.semantic
    var query by remember(infoHash) { mutableStateOf("") }
    var treeMode by remember(infoHash) { mutableStateOf(files.size > 1) }
    var collapsedFolders by remember(infoHash) { mutableStateOf<Set<String>>(emptySet()) }
    var renamingFile by remember { mutableStateOf<TorrentFileItem?>(null) }

    val visibleFiles = remember(files, query) {
        if (query.isBlank()) files
        else files.filter {
            it.name.contains(query, ignoreCase = true) ||
                it.path.contains(query, ignoreCase = true)
        }
    }
    val folderGroups = remember(visibleFiles, treeMode) {
        if (!treeMode) emptyMap()
        else visibleFiles.groupBy { file ->
            val p = file.path.ifBlank { file.name }.replace('\\', '/')
            if ('/' in p) p.substringBeforeLast('/') else ""
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val firstTrack = files.filter { StorageUtils.guessMimeType(it.name).startsWith("audio/") }.minByOrNull { it.path.lowercase() }
        firstTrack?.let { track ->
            item(key = "audio_playlist") { OutlinedButton(onClick = { onStreamFile(track) }, modifier = Modifier.fillMaxWidth()) { Text("Play music playlist") } }
        }
        item(key = "files_toolbar") {
            TorrentFilesToolbar(
                query = query,
                treeMode = treeMode,
                onQueryChange = { query = it },
                onToggleTreeMode = { treeMode = it },
                onSelectAllHigh = {
                    visibleFiles.forEach { onSetPriority(infoHash, it.index, FilePriorityLevel.NORMAL) }
                },
                onSkipAll = {
                    visibleFiles.forEach { onSetPriority(infoHash, it.index, FilePriorityLevel.IGNORE) }
                },
                onSelectVideosOnly = {
                    files.forEach {
                        val prio = if (TorrentMediaParser.isVideoFile(it.path.ifBlank { it.name })) {
                            FilePriorityLevel.NORMAL
                        } else {
                            FilePriorityLevel.IGNORE
                        }
                        onSetPriority(infoHash, it.index, prio)
                    }
                }
            )
        }

        if (!treeMode) {
            itemsIndexed(visibleFiles, key = { index, file -> "${index}_${file.index}" }) { _, file ->
                TorrentDetailFileCard(
                    infoHash = infoHash,
                    file = file,
                    semantic = semantic,
                    onSetPriority = onSetPriority,
                    onOpenFile = onOpenFile,
                    onStreamFile = onStreamFile,
                    onRequestRename = { renamingFile = file },
                    modifier = Modifier.animateItem()
                )
            }
        } else {
            folderGroups.entries.forEach { (folder, groupFiles) ->
                val expanded = !collapsedFolders.contains(folder)
                item(key = "folder_$folder") {
                    FolderGroupHeader(
                        folderPath = folder,
                        fileCount = groupFiles.size,
                        totalBytes = groupFiles.sumOf { it.sizeBytes },
                        expanded = expanded,
                        onToggleExpand = {
                            collapsedFolders = if (expanded) {
                                collapsedFolders + folder
                            } else {
                                collapsedFolders - folder
                            }
                        },
                        onSetFolderPriority = { prio ->
                            groupFiles.forEach { onSetPriority(infoHash, it.index, prio) }
                        }
                    )
                }
                if (expanded) {
                    itemsIndexed(groupFiles, key = { index, file -> "tree_${folder}_${index}_${file.index}" }) { _, file ->
                        TorrentDetailFileCard(
                            infoHash = infoHash,
                            file = file,
                            semantic = semantic,
                            onSetPriority = onSetPriority,
                            onOpenFile = onOpenFile,
                            onStreamFile = onStreamFile,
                            onRequestRename = { renamingFile = file },
                            modifier = Modifier.animateItem()
                        )
                    }
                }
            }
        }

        if (includeBottomFooter) {
            item(key = "files_footer") { FloatingNavFooterSpacer() }
        }
    }

    renamingFile?.let { target ->
        RenameTorrentFileDialog(
            file = target,
            onDismiss = { renamingFile = null },
            onConfirm = { newRelPath ->
                onRenameFile(target.index, newRelPath)
                renamingFile = null
            }
        )
    }
}

@Composable
private fun TorrentDetailFileCard(
    infoHash: String,
    file: TorrentFileItem,
    semantic: com.eclipsevault.droplet.ui.theme.DropletSemanticColors,
    onSetPriority: (String, Int, FilePriorityLevel) -> Unit,
    onOpenFile: (TorrentFileItem) -> Unit,
    onStreamFile: (TorrentFileItem) -> Unit,
    onRequestRename: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menuOpen by remember { mutableStateOf(false) }
    val progress = if (file.sizeBytes > 0L) {
        Formatters.safeUnitFloat(file.downloadedBytes.toFloat() / file.sizeBytes.toFloat())
    } else 0f
    val isQueued = file.priority != FilePriorityLevel.IGNORE
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(file.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = "${Formatters.formatBytes(file.downloadedBytes)} / ${Formatters.formatBytes(file.sizeBytes)}",
                        style = MonoTelemetryStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FileExtraActionsRow(
                    canStream = StorageUtils.isStreamableMediaFile(file.name),
                    onStream = { onStreamFile(file) },
                    onRename = onRequestRename
                )
                if (progress >= 0.999f) {
                    IconButton(onClick = { onOpenFile(file) }) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Open file")
                    }
                }
                Box {
                    TextButton(onClick = { menuOpen = true }) {
                        Text(file.priority.label)
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        FilePriorityLevel.entries.forEach { level ->
                            DropdownMenuItem(
                                text = { Text(level.label) },
                                onClick = {
                                    onSetPriority(infoHash, file.index, level)
                                    menuOpen = false
                                }
                            )
                        }
                    }
                }
            }
            DropletAnimatedProgressBar(
                progress = progress,
                color = when {
                    !isQueued -> semantic.paused
                    progress >= 0.999f -> semantic.seeding
                    else -> semantic.downloading
                },
                isActive = isQueued && progress < 0.999f,
                height = 6.dp
            )
        }
    }
}

@Composable
private fun TrackersTab(
    trackers: List<TorrentTrackerItem>,
    includeBottomFooter: Boolean,
    onForceReannounce: () -> Unit,
    onBoostDiscovery: () -> Unit,
    onAddTracker: () -> Unit,
    onRelated: () -> Unit,
    onMergeSwarm: () -> Unit,
    onRemoveTracker: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(onClick = onAddTracker, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Add Tracker")
            }
            OutlinedButton(onClick = onBoostDiscovery, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Boost Peers")
            }
            IconButton(onClick = onForceReannounce) {
                Icon(Icons.Default.Refresh, contentDescription = "Reannounce")
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onRelated, modifier = Modifier.weight(1f)) { Text("Find related torrents") }
            TextButton(onClick = onMergeSwarm, modifier = Modifier.weight(1f)) { Text("Merge matching pieces") }
        }
        if (trackers.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No trackers configured (using DHT / PeX).", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            val semantic = DropletThemeTokens.semantic
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(trackers, key = { index, tracker -> "${index}_${tracker.tier}_${tracker.url}" }) { _, tracker ->
                    Card(
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                        modifier = Modifier.animateItem()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(tracker.url, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Tier ${tracker.tier} • ${tracker.statusText}" +
                                        if (tracker.seeders >= 0) " • S:${tracker.seeders} L:${tracker.leechers}" else "",
                                    style = MonoTelemetryStyle,
                                    color = if (tracker.isWorking) semantic.seedingOnContainer else if (tracker.fails > 0) semantic.errorOnContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onRemoveTracker(tracker.url) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Remove tracker")
                            }
                        }
                    }
                }
                if (includeBottomFooter) {
                    item(key = "trackers_footer") { FloatingNavFooterSpacer() }
                }
            }
        }
    }
}

@Composable
private fun PeersTab(
    peers: List<TorrentPeerItem>,
    includeBottomFooter: Boolean,
    onBoostDiscovery: () -> Unit,
    onOpenConnectPeer: () -> Unit,
    onBanPeerIp: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(onClick = onOpenConnectPeer, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Connect Peer")
            }
            OutlinedButton(onClick = onBoostDiscovery, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Boost Peers")
            }
        }

        if (peers.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text("No active peers connected.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            val semantic = DropletThemeTokens.semantic
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(peers, key = { index, peer -> "${index}_${peer.ip}:${peer.port}" }) { _, peer ->
                    Card(
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                        modifier = Modifier.animateItem()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "${peer.ip}:${peer.port}",
                                    style = MonoTelemetryStyle,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    "${String.format(Locale.US, "%.0f%%", Formatters.safeUnitFloat(peer.progress) * 100f)} • ${peer.sourceText}",
                                    style = MonoTelemetryStyle,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                IconButton(onClick = { onBanPeerIp(peer.ip) }) {
                                    Icon(
                                        Icons.Default.Block,
                                        contentDescription = "Ban peer IP ${peer.ip}",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Text(
                                "${peer.client} • ${if (peer.isUtp) "µTP" else "TCP"}${if (peer.isEncrypted) " • Encrypted" else ""}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                Text("↓ ${Formatters.formatSpeed(peer.downSpeedBytes)}", style = MonoTelemetryStyle, color = semantic.downloadingOnContainer)
                                Text("↑ ${Formatters.formatSpeed(peer.upSpeedBytes)}", style = MonoTelemetryStyle, color = semantic.seedingOnContainer)
                            }
                        }
                    }
                }
                if (includeBottomFooter) {
                    item(key = "peers_footer") { FloatingNavFooterSpacer() }
                }
            }
        }
    }
}

@Composable
private fun PiecesTab(
    details: TorrentDetailsUi,
    includeBottomFooter: Boolean
) {
    val semantic = DropletThemeTokens.semantic
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Piece Completion & Availability Heatmap", style = MaterialTheme.typography.titleMedium)
                Text(
                    "${details.completedPieces} / ${details.totalPieces} pieces (${Formatters.formatBytes(details.pieceLengthBytes.toLong())} each)",
                    style = MonoTelemetryStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LegendDot(semantic.seeding, "Owned")
                    LegendDot(MaterialTheme.colorScheme.primary, "3+ peers")
                    LegendDot(semantic.checking, "Rare (1-2)")
                    LegendDot(MaterialTheme.colorScheme.surfaceContainerHighest, "0 peers")
                }
                if (details.pieceCompletion.isEmpty()) {
                    Text("No piece metadata available yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    PieceMapGrid(
                        pieces = details.pieceCompletion,
                        availability = details.pieceAvailability
                    )
                    if (details.totalPieces > details.pieceCompletion.size) {
                        Text(
                            "Showing first ${details.pieceCompletion.size} of ${details.totalPieces} pieces.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        if (includeBottomFooter) {
            FloatingNavFooterSpacer()
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Surface(color = color, shape = CircleShape, modifier = Modifier.size(8.dp)) {}
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DetailKeyValue(label: String, value: String, monospace: Boolean = false) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = if (monospace) MonoTelemetryStyle else MaterialTheme.typography.bodyMedium
        )
    }
}
