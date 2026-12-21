package com.eclipsevault.droplet

import com.eclipsevault.droplet.ui.icons.DropletIcons
import android.graphics.Color as AndroidColor
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import com.eclipsevault.droplet.ui.icons.DropletIcon as Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.zIndex
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.eclipsevault.droplet.ui.navigation.rememberSectionScroll
import com.eclipsevault.droplet.core.Formatters
import com.eclipsevault.droplet.core.tmdb.TmdbMediaUi
import com.eclipsevault.droplet.core.torrent.TorrentState
import com.eclipsevault.droplet.service.TorrentService
import com.eclipsevault.droplet.ui.DropletViewModel
import com.eclipsevault.droplet.ui.components.AddMagnetDialog
import com.eclipsevault.droplet.ui.components.CustomAppPickerDialog
import com.eclipsevault.droplet.ui.components.DetailModeOnboardingDialog
import com.eclipsevault.droplet.ui.components.DropletSplashOverlay
import com.eclipsevault.droplet.ui.components.NowPlayingBar
import com.eclipsevault.droplet.ui.components.NowPlayingSheet
import com.eclipsevault.droplet.ui.components.OnlineSubtitleDialog
import com.eclipsevault.droplet.core.stream.SubtitleProvider
import com.eclipsevault.droplet.ui.components.FetchingMagnetMetadataDialog
import com.eclipsevault.droplet.ui.components.FloatingPillBar
import com.eclipsevault.droplet.ui.components.QrScannerDialog
import com.eclipsevault.droplet.ui.components.TmdbMoreInfoFullscreenCard
import com.eclipsevault.droplet.ui.components.TorrentPreviewDialog
import com.eclipsevault.droplet.ui.navigation.ChangelogRoute
import com.eclipsevault.droplet.ui.navigation.CreateTorrentRoute
import com.eclipsevault.droplet.ui.navigation.RssFeedsRoute
import com.eclipsevault.droplet.ui.navigation.SettingsCategories
import com.eclipsevault.droplet.ui.navigation.SettingsCategoryRoute
import com.eclipsevault.droplet.ui.navigation.SettingsRoute
import com.eclipsevault.droplet.ui.navigation.StorageDashboardRoute
import com.eclipsevault.droplet.ui.navigation.TransferAnalyticsRoute
import com.eclipsevault.droplet.ui.navigation.TorrentDetailRoute
import com.eclipsevault.droplet.ui.navigation.DirectDownloadsRoute
import com.eclipsevault.droplet.ui.screens.DirectDownloadsScreen
import com.eclipsevault.droplet.ui.navigation.TorrentSearchRoute
import com.eclipsevault.droplet.ui.navigation.DiscoverRoute
import com.eclipsevault.droplet.ui.navigation.DiscoverShelfRoute
import com.eclipsevault.droplet.ui.navigation.DiscoverTitleRoute
import com.eclipsevault.droplet.ui.screens.DiscoverScreen
import com.eclipsevault.droplet.ui.screens.DiscoverShelfScreen
import com.eclipsevault.droplet.ui.screens.DiscoverTitleScreen
import com.eclipsevault.droplet.core.tmdb.DiscoverTitle
import com.eclipsevault.droplet.ui.navigation.TorrentsRoute
import com.eclipsevault.droplet.ui.screens.ChangelogScreen
import com.eclipsevault.droplet.ui.screens.CreateTorrentScreen
import com.eclipsevault.droplet.ui.screens.RssFeedsScreen
import com.eclipsevault.droplet.ui.screens.SettingsCategoryScreen
import com.eclipsevault.droplet.ui.screens.DesktopHandoffActivity
import com.eclipsevault.droplet.ui.screens.SettingsHubScreen
import com.eclipsevault.droplet.ui.screens.StorageDashboardScreen
import com.eclipsevault.droplet.ui.screens.TransferAnalyticsScreen
import com.eclipsevault.droplet.ui.screens.UpdatesActivity
import com.eclipsevault.droplet.ui.screens.TorrentDetailActions
import com.eclipsevault.droplet.ui.screens.TorrentDetailsScreen
import com.eclipsevault.droplet.ui.screens.TorrentSearchScreen
import com.eclipsevault.droplet.ui.screens.TorrentsScreen
import com.eclipsevault.droplet.ui.theme.DropletTheme
import com.eclipsevault.droplet.ui.theme.needsInitialDetailChoice
import com.eclipsevault.droplet.ui.theme.LivingThemeHost
import com.eclipsevault.droplet.ui.screens.LivingThemeSettingsScreen
import com.eclipsevault.droplet.ui.theme.LivingAppearance
import com.eclipsevault.droplet.data.settings.SettingsRepository
import com.eclipsevault.droplet.ui.theme.livingScreenColor
import com.eclipsevault.droplet.ui.theme.isDropletDarkTheme
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

class MainActivity : ComponentActivity() {

    private val viewModel: DropletViewModel by viewModels()
    private val pendingNotificationHash = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        (application as DropletApplication).appUpdates.schedule()
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val useDark = isDropletDarkTheme(settings.themeMode)

            DisposableEffect(useDark) {
                enableEdgeToEdge(
                    statusBarStyle = if (useDark) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    },
                    navigationBarStyle = if (useDark) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    }
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    window.isNavigationBarContrastEnforced = false
                }
                onDispose {}
            }

            DropletTheme(
                themeMode = settings.themeMode,
                dynamicColor = settings.dynamicColor,
                livingAppearance = settings.livingAppearance
            ) {
                DropletAppShell(
                    viewModel = viewModel,
                    pendingNotificationHash = pendingNotificationHash,
                    onConsumeNotificationHash = { pendingNotificationHash.value = null },
                    onExitConfirmed = { finish() }
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.onAppForegrounded()
    }

    override fun onStop() {
        viewModel.playback.pauseAndSave()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        viewModel.checkClipboardForMagnet()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val targetHash = intent.getStringExtra(TorrentService.EXTRA_TARGET_INFO_HASH)
        if (!targetHash.isNullOrBlank()) {
            pendingNotificationHash.value = targetHash
        }
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val streamUri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                if (streamUri != null) {
                    viewModel.handleIncomingTorrentUri(streamUri)
                    return
                }
                val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
                if (!sharedText.isNullOrBlank()) {
                    routeSharedUrlOrMagnet(sharedText)
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val streams = IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
                val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
                viewModel.handleBatchIncomingInputs(streams, sharedText)
            }
            else -> {
                val data: Uri = intent.data ?: return
                when (data.scheme?.lowercase()) {
                    "magnet" -> viewModel.openAddMagnet(data.toString())
                    "http", "https" -> viewModel.fetchAndPreviewRemoteTorrent(data.toString())
                    "content", "file" -> viewModel.handleIncomingTorrentUri(data)
                }
            }
        }
    }

    private fun routeSharedUrlOrMagnet(raw: String) {
        val lower = raw.lowercase()
        when {
            lower.startsWith("http://") || lower.startsWith("https://") -> {
                viewModel.fetchAndPreviewRemoteTorrent(raw)
            }
            Formatters.normalizeMagnetOrHash(raw) != null -> {
                viewModel.openAddMagnet(raw)
            }
            else -> {
                viewModel.openAddMagnet(raw)
            }
        }
    }
}

@Composable
private fun DropletAppShell(
    viewModel: DropletViewModel,
    pendingNotificationHash: MutableStateFlow<String?>,
    onConsumeNotificationHash: () -> Unit,
    onExitConfirmed: () -> Unit
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val nowPlaying by viewModel.playback.state.collectAsStateWithLifecycle()
    val storageOperations by viewModel.storageOperations.collectAsStateWithLifecycle()
    val desktopConnected by viewModel.desktopConnected.collectAsStateWithLifecycle()
    val pcRetry by viewModel.desktopRetryMessage.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, viewModel) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            viewModel.monitorDesktopConnection()
        }
    }
    val nextEpisode by viewModel.nextEpisodeAvailable.collectAsStateWithLifecycle()
    val musicPlaylist by viewModel.musicPlaylist.collectAsStateWithLifecycle()

    val settingsLoaded by viewModel.settingsLoaded.collectAsStateWithLifecycle()
    val discoverWatchlist by viewModel.discoverWatchlist.collectAsStateWithLifecycle()
    val unavailableSearchSources by viewModel.unavailableSearchSources.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val torrents by viewModel.filteredTorrents.collectAsStateWithLifecycle()
    val isQueueEmpty by viewModel.isQueueEmpty.collectAsStateWithLifecycle()
    val sessionStats = viewModel.sessionStats.collectAsStateWithLifecycle()
    val pauseReason by remember(sessionStats) { derivedStateOf { sessionStats.value.pausedByRuleReason } }
    val hasActiveDownloads by remember(sessionStats) { derivedStateOf { sessionStats.value.downloadingCount > 0 } }
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val selectedCategoryFilter by viewModel.selectedCategoryFilter.collectAsStateWithLifecycle()
    val selectedSort by viewModel.selectedSort.collectAsStateWithLifecycle()
    val selectedHashes by viewModel.selectedHashes.collectAsStateWithLifecycle()
    val selectedDetails by viewModel.selectedDetails.collectAsStateWithLifecycle()
    val tmdbState by viewModel.tmdbState.collectAsStateWithLifecycle()
    val tmdbFullState by viewModel.tmdbFullState.collectAsStateWithLifecycle()
    val seasonEpisodes by viewModel.seasonEpisodes.collectAsStateWithLifecycle()
    val loadingSeason by viewModel.loadingSeason.collectAsStateWithLifecycle()
    val episodeMappings by viewModel.episodeMappings.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val rssFeeds by viewModel.rssFeeds.collectAsStateWithLifecycle()
    val rssArticles by viewModel.rssArticles.collectAsStateWithLifecycle()
    val unreadRssCount by viewModel.unreadRssCount.collectAsStateWithLifecycle()
    val bannedPeers by viewModel.bannedPeers.collectAsStateWithLifecycle()
    val clipboardPromptMagnet by viewModel.clipboardPromptMagnet.collectAsStateWithLifecycle()
    val refreshingRssFeedId by viewModel.refreshingRssFeedId.collectAsStateWithLifecycle()
    val isRefreshingAllRss by viewModel.isRefreshingAllRss.collectAsStateWithLifecycle()
    val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()
    val isSearchingTorrents by viewModel.isSearchingTorrents.collectAsStateWithLifecycle()
    val torrentSearchError by viewModel.torrentSearchError.collectAsStateWithLifecycle()
    val torrentSearchSource by viewModel.torrentSearchSource.collectAsStateWithLifecycle()
    val diagnosticsReport by viewModel.diagnosticsReport.collectAsStateWithLifecycle()
    val isRunningDiagnostics by viewModel.isRunningDiagnostics.collectAsStateWithLifecycle()
    val proxyTestResult by viewModel.proxyTestResult.collectAsStateWithLifecycle()
    val pendingMagnet by viewModel.pendingMagnetInput.collectAsStateWithLifecycle()
    val pendingMagnetFetch by viewModel.pendingMagnetFetch.collectAsStateWithLifecycle()
    val pendingPreview by viewModel.pendingTorrentPreview.collectAsStateWithLifecycle()
    val isCreatingTorrent by viewModel.isCreatingTorrent.collectAsStateWithLifecycle()
    val createdTorrentFile by viewModel.createdTorrentFile.collectAsStateWithLifecycle()
    val createdTorrentMagnet by viewModel.createdTorrentMagnet.collectAsStateWithLifecycle()
    val notifTargetHash by pendingNotificationHash.collectAsStateWithLifecycle()

    var showSplash by rememberSaveable { mutableStateOf(true) }
    var pendingExportHash by remember { mutableStateOf<String?>(null) }
    var showAppPicker by remember { mutableStateOf(false) }
    var showQrScanner by remember { mutableStateOf(false) }
    var lastBackPressMillis by remember { mutableLongStateOf(0L) }
    var fabDismissSignal by remember { mutableIntStateOf(0) }
    var activeMoreInfoMedia by remember { mutableStateOf<TmdbMediaUi?>(null) }

    LaunchedEffect(notifTargetHash) {
        val hash = notifTargetHash ?: return@LaunchedEffect
        onConsumeNotificationHash()
        viewModel.watchTorrent(hash)
        navController.navigate(TorrentDetailRoute(hash)) {
            launchSingleTop = true
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* Granted or denied handled gracefully by system channel */ }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                runCatching { notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarMessage.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val openTorrentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.handleIncomingTorrentUri(uri)
    }

    val exportTorrentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/x-bittorrent")
    ) { destUri ->
        val hash = pendingExportHash
        if (destUri != null && hash != null) {
            viewModel.exportTorrentBytesToUri(hash, destUri)
        }
        pendingExportHash = null
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = navBackStackEntry?.destination
    // A child page may dispose its root screen. Keep the list state until the root back-stack entry is removed.
    val discoverOwner = remember(navBackStackEntry) { runCatching { navController.getBackStackEntry<DiscoverRoute>().id }.getOrNull() }
    val settingsOwner = remember(navBackStackEntry) { runCatching { navController.getBackStackEntry<SettingsRoute>().id }.getOrNull() }
    val discoverScroll by rememberUpdatedState(rememberSectionScroll(discoverOwner))
    val settingsScroll by rememberUpdatedState(rememberSectionScroll(settingsOwner))
    val searchSelected = currentDest?.hasRoute<DiscoverRoute>() == true
    fun isRoot(destination: NavDestination?): Boolean =
        destination?.hasRoute<TorrentsRoute>() == true ||
            destination?.hasRoute<SettingsRoute>() == true || destination?.hasRoute<DiscoverRoute>() == true
    val isTopLevel = isRoot(currentDest)

    LaunchedEffect(currentDest?.route) {
        if (currentDest?.hasRoute<TorrentDetailRoute>() != true && currentDest?.hasRoute<TorrentsRoute>() != true) {
            activeMoreInfoMedia = null
        }
    }

    // Double-swipe-back exit prompt on root Torrents screen
    BackHandler(
        enabled = currentDest?.hasRoute<TorrentsRoute>() == true &&
            settings.confirmExitSwipe &&
            activeMoreInfoMedia == null
    ) {
        val now = System.currentTimeMillis()
        if (now - lastBackPressMillis < 2200L) {
            onExitConfirmed()
        } else {
            lastBackPressMillis = now
            Toast.makeText(context, context.getString(R.string.exit_confirm_toast), Toast.LENGTH_SHORT).show()
        }
    }

    var showExploreChoices by rememberSaveable { mutableStateOf(false) }
    var showDiscoverInfo by rememberSaveable { mutableStateOf(false) }
    val discoverConfigured by rememberUpdatedState(settingsLoaded && viewModel.isDiscoverConfigured(settings.tmdbApiKey))
    val isDiscoverDestination = searchSelected || currentDest?.hasRoute<DiscoverShelfRoute>() == true ||
        currentDest?.hasRoute<DiscoverTitleRoute>() == true
    val showDiscoverShortcut = settings.showDiscoverInNavigation
    val customAppIntent = remember(context, settings.customAppPackage, installedApps) {
        settings.customAppPackage.takeIf { it.isNotBlank() }
            ?.let(context.packageManager::getLaunchIntentForPackage)
    }
    val exploreLabel = when {
        showDiscoverShortcut && customAppIntent != null -> "Explore"
        showDiscoverShortcut -> "Discover"
        customAppIntent != null -> "App shortcut"
        else -> null
    }
    val exploreIcon = if (showDiscoverShortcut) DropletIcons.Search else DropletIcons.Apps

    LaunchedEffect(settingsLoaded, discoverConfigured, isDiscoverDestination) {
        if (settingsLoaded && !discoverConfigured && isDiscoverDestination) {
            navController.popBackStack<TorrentsRoute>(inclusive = false)
            showDiscoverInfo = true
        }
    }

    val openDiscover: () -> Unit = {
        if (discoverConfigured && navController.currentDestination?.hasRoute<DiscoverRoute>() != true) {
            navController.navigate(DiscoverRoute) {
                popUpTo(TorrentsRoute)
                launchSingleTop = true
            }
        } else if (!discoverConfigured && settingsLoaded) {
            showDiscoverInfo = true
        }
    }
    val openCustomApp: () -> Unit = {
        if (customAppIntent != null) {
            runCatching { context.startActivity(customAppIntent) }.onFailure {
                Toast.makeText(context, "Shortcut app is unavailable", Toast.LENGTH_SHORT).show()
                if (showDiscoverShortcut) openDiscover()
            }
        }
    }
    val onExploreClick: () -> Unit = {
        fabDismissSignal++
        when {
            showDiscoverShortcut && customAppIntent != null -> showExploreChoices = true
            showDiscoverShortcut -> openDiscover()
            else -> openCustomApp()
        }
    }
    if (showExploreChoices && showDiscoverShortcut && customAppIntent != null) {
        AlertDialog(
            onDismissRequest = { showExploreChoices = false },
            title = { Text("Explore") },
            text = {
                androidx.compose.foundation.layout.Column {
                    TextButton(onClick = { showExploreChoices = false; openDiscover() }) { Text("Discover") }
                    TextButton(onClick = {
                        showExploreChoices = false
                        openCustomApp()
                    }) { Text(settings.customAppLabel.ifBlank { "Open shortcut app" }) }
                }
            },
            confirmButton = {}
        )
    }
    if (showDiscoverInfo && settingsLoaded && !discoverConfigured) {
        AlertDialog(
            onDismissRequest = { showDiscoverInfo = false },
            title = { Text("Set up Discover") },
            text = {
                Text("Discover lets you browse movies and series, watch trailers, and save a watchlist. Add your TMDB API key or read access token in Media & playback to open it.")
            },
            confirmButton = {
                TextButton(onClick = {
                    showDiscoverInfo = false
                    navController.navigate(SettingsCategoryRoute(SettingsCategories.MEDIA))
                }) { Text("Media settings") }
            },
            dismissButton = {
                TextButton(onClick = { showDiscoverInfo = false }) { Text("Not now") }
            }
        )
    }

    val detailActions = remember(viewModel, context, pauseReason, storageOperations, desktopConnected) {
        TorrentDetailActions(
            pauseReason = pauseReason,
            storageOperations = storageOperations,
            onTogglePause = { hash, wasPaused ->
                if (wasPaused) viewModel.resumeTorrent(hash) else viewModel.pauseTorrent(hash)
            },
            onDelete = { hash, deleteFiles -> viewModel.removeTorrent(hash, deleteFiles) },
            onRecheck = { viewModel.recheckTorrent(it) },
            onReannounce = { viewModel.forceReannounce(it) },
            onBoostPeerDiscovery = { viewModel.boostPeerDiscovery(it) },
            onRelatedTorrents = { hash, name -> viewModel.findRelatedTorrents(hash, name) { navController.navigate(TorrentSearchRoute) { launchSingleTop = true } } },
            onMergeSwarm = viewModel::mergeSwarmPieces,
            onMediaSettings = { navController.navigate(SettingsCategoryRoute(SettingsCategories.MEDIA)) },
            onSetSequential = { hash, enabled -> viewModel.setSequential(hash, enabled) },
            onSetFirstLastPiece = { hash, enabled -> viewModel.setFirstLastPiece(hash, enabled) },
            onSetFilePriority = { hash, idx, prio -> viewModel.setFilePriority(hash, idx, prio) },
            onOpenFile = { hash, fileItem ->
                val target = viewModel.resolveTorrentFileTarget(hash, fileItem)
                if (target.exists()) {
                    runCatching {
                        val contentUri = FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            target
                        )
                        val ext = target.extension.lowercase()
                        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
                        val openIntent = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(contentUri, mime)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(openIntent)
                    }.onFailure {
                        Toast.makeText(context, "No app found to open ${fileItem.name}", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    Toast.makeText(context, "File not found on disk", Toast.LENGTH_SHORT).show()
                }
            },
            onStreamFile = viewModel::playTorrentMedia,
            onRenameFile = { hash, fileIdx, newPath ->
                viewModel.renameTorrentFile(hash, fileIdx, newPath)
            },
            onAddTracker = { hash, url -> viewModel.addTracker(hash, url) },
            onRemoveTracker = { hash, url -> viewModel.removeTracker(hash, url) },
            onSetRateLimits = { hash, down, up -> viewModel.setTorrentRateLimits(hash, down, up) },
            onExportTorrent = { hash ->
                pendingExportHash = hash
                exportTorrentLauncher.launch("$hash.torrent")
            },
            onLoadTmdb = { hash, name, force, query ->
                viewModel.loadTmdbForTorrent(hash, name, force, query)
            },
            onLoadTmdbSeason = { tvId, seasonNum ->
                viewModel.loadTmdbSeason(tvId, seasonNum)
            },
            onAssignEpisodeMapping = { hash, fileIndex, seasonNum, epNum ->
                viewModel.assignFileToEpisode(hash, fileIndex, seasonNum, epNum)
            },
            onClearEpisodeMapping = { hash, fileIndex ->
                viewModel.clearEpisodeMapping(hash, fileIndex)
            },
            onOpenMoreInfo = { media ->
                activeMoreInfoMedia = media
                viewModel.loadFullTmdbInfo(media.id, media.mediaType)
            },
            onSetForceStart = { hash, enabled -> viewModel.setForceStart(hash, enabled) },
            onSetSuperSeeding = { hash, enabled -> viewModel.setSuperSeeding(hash, enabled) },
            onAssignCategory = { hash, cat -> viewModel.assignCategory(hash, cat) },
            onQueueTop = { viewModel.queueTop(it) },
            onQueueUp = { viewModel.queueUp(it) },
            onQueueDown = { viewModel.queueDown(it) },
            onQueueBottom = { viewModel.queueBottom(it) },
            onMoveStorage = { hash, dest -> viewModel.moveTorrentStorage(hash, dest) },
            onRetryStorageExport = viewModel::retryStorageExport,
            onRelinkStorage = { hash, destination -> viewModel.moveTorrentStorage(hash, destination, relink = true) },
            onRetryTransfer = viewModel::retryTransfer,
            onDesktopHandoff = (viewModel::sendToDesktop).takeIf { desktopConnected },
            onSetSeedLimits = { hash, ratio, mins -> viewModel.setTorrentSeedLimits(hash, ratio, mins) },
            onConnectPeer = { hash, ip, port -> viewModel.connectPeer(hash, ip, port) },
            onBanPeerIp = { ip -> viewModel.banPeerIp(ip) },
            onMessage = { msg -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() }
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp
        val useWideDetailLayout = maxWidth >= 840.dp

        Box(modifier = Modifier.fillMaxSize()) {
        LivingThemeHost(settings.livingAppearance,
            wallpaperVisible = !showSplash,
            surfacesVisible = !showSplash && activeMoreInfoMedia == null && (isTopLevel || currentDest?.hasRoute<TorrentDetailRoute>() == true),
            modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                containerColor = livingScreenColor(),
                contentColor = MaterialTheme.colorScheme.onBackground,
                snackbarHost = {
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier.padding(
                            bottom = if (!useNavRail && isTopLevel) 84.dp else 0.dp
                        )
                    ) { data ->
                        Snackbar(
                            snackbarData = data,
                            containerColor = MaterialTheme.colorScheme.inverseSurface,
                            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                            actionColor = MaterialTheme.colorScheme.inversePrimary,
                            shape = MaterialTheme.shapes.medium
                        )
                    }
                },
                contentWindowInsets = WindowInsets(0, 0, 0, 0)
            ) { outerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(outerPadding)
                ) {
                    if (useNavRail && isTopLevel) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            val railItemColors = NavigationRailItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            NavigationRailItem(
                                selected = currentDest?.hasRoute<TorrentsRoute>() == true,
                                onClick = {
                                    fabDismissSignal++
                                    if (currentDest?.hasRoute<TorrentsRoute>() != true) navController.navigate(TorrentsRoute) {
                                        popUpTo(TorrentsRoute)
                                        launchSingleTop = true
                                    }
                                },
                                colors = railItemColors,
                                icon = { Icon(DropletIcons.Download, contentDescription = null) },
                                label = { Text(stringResource(R.string.nav_torrents)) }
                            )
                            if (exploreLabel != null) {
                                NavigationRailItem(
                                    selected = searchSelected,
                                    onClick = onExploreClick,
                                    colors = railItemColors,
                                    icon = { Icon(exploreIcon, contentDescription = null) },
                                    label = { Text(exploreLabel) }
                                )
                            }
                            NavigationRailItem(
                                selected = currentDest?.hasRoute<SettingsRoute>() == true,
                                onClick = {
                                    fabDismissSignal++
                                    if (currentDest?.hasRoute<SettingsRoute>() != true) navController.navigate(SettingsRoute) {
                                        popUpTo(TorrentsRoute)
                                        launchSingleTop = true
                                    }
                                },
                                colors = railItemColors,
                                icon = { Icon(DropletIcons.Settings, contentDescription = null) },
                                label = { Text(stringResource(R.string.nav_settings)) }
                            )
                        }
                    }

                    val navEase = remember { CubicBezierEasing(0.2f, 0f, 0f, 1f) }
                    NavHost(
                        navController = navController,
                        startDestination = TorrentsRoute,
                        modifier = Modifier.weight(1f).fillMaxSize(),
                        enterTransition = {
                            if (isRoot(initialState.destination) && isRoot(targetState.destination)) {
                                fadeIn(tween(155, easing = navEase)) +
                                    slideInVertically(tween(190, easing = navEase)) { it / 55 }
                            } else {
                                slideInHorizontally(tween(210, easing = navEase)) { it / 8 } +
                                    fadeIn(tween(180, easing = navEase)) +
                                    scaleIn(initialScale = 0.98f, animationSpec = tween(210, easing = navEase))
                            }
                        },
                        exitTransition = {
                            if (isRoot(initialState.destination) && isRoot(targetState.destination)) {
                                fadeOut(tween(105, easing = navEase))
                            } else {
                                slideOutHorizontally(tween(200, easing = navEase)) { -it / 10 } +
                                    fadeOut(tween(140, easing = navEase))
                            }
                        },
                        popEnterTransition = {
                            val toSettings = targetState.destination.hasRoute<SettingsRoute>()
                            val fromSettings = initialState.destination.hasRoute<SettingsRoute>()
                            val toTorrents = targetState.destination.hasRoute<TorrentsRoute>()
                            val fromTorrents = initialState.destination.hasRoute<TorrentsRoute>()
                            when {
                                fromSettings && toTorrents -> {
                                    slideInHorizontally(tween(190, easing = navEase)) { -it / 18 } +
                                        fadeIn(tween(170, easing = navEase))
                                }
                                fromTorrents && toSettings -> {
                                    slideInHorizontally(tween(190, easing = navEase)) { it / 18 } +
                                        fadeIn(tween(170, easing = navEase))
                                }
                                else -> {
                                    slideInHorizontally(tween(190, easing = navEase)) { -it / 10 } +
                                        fadeIn(tween(170, easing = navEase))
                                }
                            }
                        },
                        popExitTransition = {
                            val toSettings = targetState.destination.hasRoute<SettingsRoute>()
                            val fromSettings = initialState.destination.hasRoute<SettingsRoute>()
                            val toTorrents = targetState.destination.hasRoute<TorrentsRoute>()
                            val fromTorrents = initialState.destination.hasRoute<TorrentsRoute>()
                            when {
                                fromSettings && toTorrents -> {
                                    slideOutHorizontally(tween(170, easing = navEase)) { it / 18 } +
                                        fadeOut(tween(130, easing = navEase))
                                }
                                fromTorrents && toSettings -> {
                                    slideOutHorizontally(tween(170, easing = navEase)) { -it / 18 } +
                                        fadeOut(tween(130, easing = navEase))
                                }
                                else -> {
                                    slideOutHorizontally(tween(190, easing = navEase)) { it / 8 } +
                                        fadeOut(tween(130, easing = navEase)) +
                                        scaleOut(targetScale = 0.98f, animationSpec = tween(190, easing = navEase))
                                }
                            }
                        }
                    ) {
                        composable<TorrentsRoute> {
                            val isWideLayout = useWideDetailLayout
                            val desktopQueue by viewModel.desktopHomeQueue.collectAsStateWithLifecycle()
                            val desktopActionPending by viewModel.desktopActionPending.collectAsStateWithLifecycle()
                            val retryingDesktop by viewModel.retryingDesktop.collectAsStateWithLifecycle()
                            TorrentsScreen(
                                torrents = torrents,
                                desktopQueue = desktopQueue,
                                desktopActionPending = desktopActionPending,
                                onDesktopAction = viewModel::controlDesktopTransfer,
                                onOpenDesktop = { context.startActivity(Intent(context, DesktopHandoffActivity::class.java)) },
                                retryingDesktop = retryingDesktop,
                                desktopRetryMessage = pcRetry,
                                onRetryDesktop = viewModel::retryDesktopConnection,
                                onPasteToDesktop = (viewModel::sendClipboardMagnetToDesktop).takeIf { desktopConnected },
                                miniPlayerVisible = nowPlaying?.expanded == false,
                                isQueueEmpty = isQueueEmpty,
                                sessionStats = sessionStats.value,
                                searchQuery = searchQuery,
                                selectedFilter = selectedFilter,
                                selectedSort = selectedSort,
                                selectedHashes = selectedHashes,
                                compactMode = settings.compactListMode,
                                isWide = isWideLayout,
                                activeDetailHash = selectedDetails?.summary?.infoHash,
                                activeDetails = selectedDetails,
                                activeTmdbState = tmdbState,
                                activeSeasonEpisodes = seasonEpisodes,
                                activeLoadingSeason = loadingSeason,
                                activeEpisodeMappings = episodeMappings,
                                detailMode = settings.detailMode,
                                showFloatingNavSpacer = !useNavRail,
                                fabDismissSignal = fabDismissSignal,
                                categories = categories,
                                selectedCategoryFilter = selectedCategoryFilter,
                                unreadRssCount = unreadRssCount,
                                clipboardPromptMagnet = clipboardPromptMagnet,
                                onSearchQueryChange = viewModel::setSearchQuery,
                                onFilterChange = viewModel::setFilter,
                                onCategoryFilterChange = viewModel::setCategoryFilter,
                                onSortChange = viewModel::setSort,
                                onOpenTorrentDetail = { hash ->
                                    fabDismissSignal++
                                    viewModel.watchTorrent(hash)
                                    if (!isWideLayout) {
                                        navController.navigate(TorrentDetailRoute(hash))
                                    }
                                },
                                onToggleSelection = viewModel::toggleSelection,
                                onClearSelection = viewModel::clearSelection,
                                onSelectAll = viewModel::selectAllVisible,
                                onTogglePause = { item ->
                                    if (item.state == TorrentState.PAUSED) {
                                        viewModel.resumeTorrent(item.infoHash)
                                    } else {
                                        viewModel.pauseTorrent(item.infoHash)
                                    }
                                },
                                onPauseAll = viewModel::pauseAll,
                                onResumeAll = viewModel::resumeAll,
                                onBatchPause = viewModel::batchPauseSelected,
                                onBatchResume = viewModel::batchResumeSelected,
                                onBatchAssignCategory = viewModel::batchAssignCategory,
                                onBatchDelete = viewModel::batchDeleteSelected,
                                onOpenAddMagnet = { viewModel.openAddMagnet() },
                                onPasteTorrentLink = {
                                    val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                                    viewModel.openAddMagnet(clipboard?.primaryClip?.let {
                                        if (it.itemCount > 0) it.getItemAt(0).coerceToText(context).toString() else ""
                                    }.orEmpty())
                                },
                                onOpenTorrentQr = { showQrScanner = true },
                                onOpenTorrentFilePicker = {
                                    openTorrentLauncher.launch(arrayOf("application/x-bittorrent", "application/octet-stream", "*/*"))
                                },
                                onOpenCreateTorrent = { navController.navigate(CreateTorrentRoute) },
                                onOpenRssFeeds = { navController.navigate(RssFeedsRoute) },
                                onOpenSearchTorrents = { navController.navigate(TorrentSearchRoute) { launchSingleTop = true } },
                                onOpenDirectDownloads = if (settings.directDownloadsEnabled) ({ navController.navigate(DirectDownloadsRoute) }) else null,
                                onScanWatchFolder = viewModel::triggerWatchFolderScan,
                                onAcceptClipboardPrompt = viewModel::acceptClipboardPrompt,
                                onDismissClipboardPrompt = viewModel::dismissClipboardPrompt,
                                onSetGlobalRateLimits = viewModel::setGlobalRateLimits,
                                onDetailActions = detailActions
                            )
                        }

                        composable<TorrentDetailRoute> { entry ->
                            val route = entry.toRoute<TorrentDetailRoute>()
                            LaunchedEffect(route.infoHash) {
                                viewModel.watchTorrent(route.infoHash)
                            }
                            DisposableEffect(route.infoHash) {
                                onDispose {
                                    viewModel.stopWatchingTorrent(route.infoHash)
                                }
                            }
                            val matchingDetails = selectedDetails?.takeIf {
                                it.summary.infoHash == route.infoHash
                            }
                            TorrentDetailsScreen(
                                details = matchingDetails,
                                tmdbState = tmdbState,
                                seasonEpisodes = seasonEpisodes,
                                loadingSeason = loadingSeason,
                                episodeMappings = episodeMappings,
                                categories = categories,
                                detailMode = settings.detailMode,
                                includeBottomFooter = !useNavRail,
                                onBack = {
                                    navController.popBackStack()
                                },
                                actions = detailActions
                            )
                        }

                        composable<CreateTorrentRoute> {
                            CreateTorrentScreen(
                                isCreating = isCreatingTorrent,
                                createdTorrentFile = createdTorrentFile,
                                createdTorrentMagnet = createdTorrentMagnet,
                                onCreateTorrent = viewModel::createTorrentFromUri,
                                onCreateTorrentFromTree = viewModel::createTorrentFromTreeUri,
                                onExportCreatedFile = viewModel::exportFileToUri,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<RssFeedsRoute> {
                            RssFeedsScreen(
                                feeds = rssFeeds,
                                articles = rssArticles,
                                categories = categories,
                                refreshingFeedId = refreshingRssFeedId,
                                isRefreshingAll = isRefreshingAllRss,
                                onSaveFeed = viewModel::saveRssFeed,
                                onDeleteFeed = viewModel::deleteRssFeed,
                                onRefreshFeed = viewModel::refreshRssFeed,
                                onRefreshAll = viewModel::refreshAllRssFeeds,
                                onQueueArticle = viewModel::queueRssArticle,
                                onToggleArticleRead = viewModel::markRssArticleRead,
                                onMarkFeedRead = viewModel::markAllFeedArticlesRead,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<DirectDownloadsRoute> {
                            if (settings.directDownloadsEnabled) DirectDownloadsScreen(
                                allowed = !settings.vpnKillSwitch && settings.bindNetworkInterface.isBlank() &&
                                    settings.proxyType == com.eclipsevault.droplet.data.settings.ProxyTypeOption.NONE,
                                wifiOnly = settings.wifiOnly,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<DiscoverRoute> {
                            if (!discoverConfigured) return@composable
                            DiscoverScreen(
                                scrollState = discoverScroll,
                                credentialRevision = settings.tmdbApiKey.hashCode(),
                                shelves = viewModel.discoverShelves, watchlist = discoverWatchlist,
                                load = viewModel::discoverShelf,
                                refresh = viewModel::refreshDiscover,
                                onOpenTitle = { navController.navigate(DiscoverTitleRoute(it.kind, it.id)) },
                                onOpenShelf = { shelf, kind -> navController.navigate(DiscoverShelfRoute(shelf.id, kind)) },
                                onSearch = { navController.navigate(TorrentSearchRoute) }
                            )
                        }

                        composable<DiscoverShelfRoute> { entry ->
                            if (!discoverConfigured) return@composable
                            val route = entry.toRoute<DiscoverShelfRoute>()
                            viewModel.discoverShelves.firstOrNull { it.id == route.id }?.let { shelf ->
                                DiscoverShelfScreen(shelf, discoverWatchlist, viewModel::discoverShelf, mediaKind = route.mediaKind,
                                    onOpenTitle = { navController.navigate(DiscoverTitleRoute(it.kind, it.id)) },
                                    onBack = { navController.popBackStack() })
                            }
                        }

                        composable<DiscoverTitleRoute> { entry ->
                            if (!discoverConfigured) return@composable
                            val route = entry.toRoute<DiscoverTitleRoute>()
                            DiscoverTitleScreen(route.kind, route.id, discoverWatchlist, viewModel::discoverDetails,
                                viewModel::discoverRelated, viewModel::toggleDiscoverWatchlist,
                                onSearch = { query ->
                                    viewModel.searchTorrents(query, com.eclipsevault.droplet.core.search.TorrentSearchSource.ALL)
                                    navController.navigate(TorrentSearchRoute)
                                },
                                onOpenTitle = { navController.navigate(DiscoverTitleRoute(it.kind, it.id)) { launchSingleTop = true } },
                                onBack = { navController.popBackStack() })
                        }

                        composable<TorrentSearchRoute> {
                            TorrentSearchScreen(
                                results = searchResults,
                                initialQuery = viewModel.lastSearchQuery,
                                isSearching = isSearchingTorrents,
                                errorMessage = torrentSearchError,
                                selectedSource = torrentSearchSource,
                                unavailableSources = unavailableSearchSources,
                                onSourceChange = viewModel::setTorrentSearchSource,
                                onSearch = { q -> viewModel.searchTorrents(q) },
                                onAddResult = viewModel::addSearchResult,
                                onSendToPc = (viewModel::sendSearchResultToDesktop).takeIf { desktopConnected },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<SettingsRoute> {
                            SettingsHubScreen(
                                scrollState = settingsScroll,
                                onOpenCategory = { cat -> navController.navigate(SettingsCategoryRoute(cat)) },
                                onOpenChangelog = { navController.navigate(ChangelogRoute) },
                                onOpenUpdates = { context.startActivity(Intent(context, UpdatesActivity::class.java)) },
                                onOpenDesktop = { context.startActivity(Intent(context, DesktopHandoffActivity::class.java)) },
                                onOpenStorageDashboard = { navController.navigate(StorageDashboardRoute) },
                                onOpenTransferAnalytics = { navController.navigate(TransferAnalyticsRoute) }
                            )
                        }

                        composable<StorageDashboardRoute> {
                            StorageDashboardScreen(context.applicationContext as DropletApplication) { navController.popBackStack() }
                        }

                        composable<TransferAnalyticsRoute> {
                            TransferAnalyticsScreen(context.applicationContext as DropletApplication) { navController.popBackStack() }
                        }

                        composable<SettingsCategoryRoute> { entry ->
                            val route = entry.toRoute<SettingsCategoryRoute>()
                            if (route.category == SettingsCategories.LIVING_THEME) {
                                LivingThemeSettingsScreen(settings.livingAppearance, settings.themeMode, settings.dynamicColor,
                                    onApply = { value ->
                                        viewModel.updateSetting { it[SettingsRepository.KEY_LIVING_APPEARANCE] = LivingAppearance.encode(value) }
                                        navController.popBackStack()
                                    },
                                    onBack = { navController.popBackStack() }
                                )
                            } else SettingsCategoryScreen(
                                category = route.category,
                                settings = settings,
                                installedApps = installedApps,
                                categories = categories,
                                bannedPeers = bannedPeers,
                                diagnosticsReport = diagnosticsReport,
                                isRunningDiagnostics = isRunningDiagnostics,
                                proxyTestResult = proxyTestResult,
                                onBack = { navController.popBackStack() },
                                onNavigateCategory = { nextCat -> navController.navigate(SettingsCategoryRoute(nextCat)) },
                                onOpenChangelog = { navController.navigate(ChangelogRoute) },
                                onSelectCustomApp = viewModel::setCustomNavApp,
                                onRefreshInstalledApps = viewModel::loadInstalledApps,
                                onSaveTmdbApiKey = viewModel::setTmdbApiKey,
                                onTestTmdbCredential = viewModel::testTmdbCredential,
                                onUpdateSetting = viewModel::updateSetting,
                                onImportIpFilter = viewModel::importIpFilterFromUri,
                                onSaveCategory = viewModel::saveCategory,
                                onDeleteCategory = viewModel::deleteCategory,
                                onScanWatchFolderNow = viewModel::triggerWatchFolderScan,
                                onRunDiagnostics = viewModel::runNetworkDiagnostics,
                                onTestProxy = viewModel::testProxyConnection,
                                onUnbanPeer = viewModel::unbanPeerIp,
                                onClearBannedPeers = viewModel::clearBannedPeers,
                                onExportBackup = viewModel::exportBackupToUri,
                                onImportBackup = viewModel::importBackupFromUri,
                                onResetPreferences = viewModel::resetSettingsOnly,
                                onShutdownEngine = viewModel::shutdownEngine,
                                onRestartEngine = viewModel::restartEngineService
                            )
                        }

                        composable<ChangelogRoute> {
                            ChangelogScreen(onBack = { navController.popBackStack() })
                        }
                    }
                }
            }

            nowPlaying?.takeIf { !it.expanded }?.let { now ->
                NowPlayingBar(
                    now = now,
                    playback = viewModel.playback,
                    modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(
                        start = 14.dp, end = 14.dp, bottom = if (!useNavRail && isTopLevel) 72.dp else 10.dp
                    )
                )
            }

        }
        }

            // Keep the dock outside the theme host so its selection survives backdrop changes.
            AnimatedVisibility(
                visible = !useNavRail && isTopLevel,
                enter = slideInVertically(tween(155)) { it / 6 } + fadeIn(tween(130)),
                exit = slideOutVertically(tween(105)) { it / 6 } + fadeOut(tween(95)),
                modifier = Modifier.align(Alignment.BottomCenter).zIndex(1f)
            ) {
                FloatingPillBar(
                    isTorrentsSelected = currentDest?.hasRoute<TorrentsRoute>() == true,
                    isSettingsSelected = currentDest?.hasRoute<SettingsRoute>() == true,
                    hasActiveDownloads = hasActiveDownloads,
                    isSearchSelected = searchSelected,
                    exploreLabel = exploreLabel,
                    exploreIcon = exploreIcon,
                    onSelectTorrents = {
                        fabDismissSignal++
                        if (navController.currentDestination?.hasRoute<TorrentsRoute>() != true) navController.navigate(TorrentsRoute) {
                            popUpTo(TorrentsRoute)
                            launchSingleTop = true
                        }
                    },
                    onCustomAppClick = onExploreClick,
                    onCustomAppLongClick = {
                        fabDismissSignal++
                        viewModel.loadInstalledApps()
                        showAppPicker = true
                    },
                    onSelectSettings = {
                        fabDismissSignal++
                        if (navController.currentDestination?.hasRoute<SettingsRoute>() != true) navController.navigate(SettingsRoute) {
                            popUpTo(TorrentsRoute)
                            launchSingleTop = true
                        }
                    }
                )
            }
        }
    }

    pendingMagnet?.let { initial ->
        AddMagnetDialog(
            initialInput = initial,
            defaultSavePath = settings.defaultSaveTreeUri.ifBlank { settings.defaultSavePath },
            defaultSequential = settings.sequentialByDefault,
            categories = categories,
            onScanQrClick = { showQrScanner = true },
            onDismiss = viewModel::dismissAddMagnet,
            onConfirm = { input, savePath, customName, seq, startNow, selectFilesFirst, category, skipHashCheck ->
                viewModel.addTorrentFromInput(
                    rawInput = input,
                    customSavePath = savePath,
                    customName = customName,
                    sequential = seq,
                    startImmediately = startNow,
                    selectFilesBeforeDownload = selectFilesFirst,
                    category = category,
                    skipHashCheck = skipHashCheck
                )
            }
        )
    }

    if (showQrScanner) {
        QrScannerDialog(
            onQrDecoded = { decoded ->
                showQrScanner = false
                viewModel.openAddMagnet(decoded)
            },
            onDismiss = { showQrScanner = false }
        )
    }

    pendingMagnetFetch?.let { fetchState ->
        FetchingMagnetMetadataDialog(
            state = fetchState,
            onCancel = viewModel::cancelMagnetMetadataFetch,
            onAddAllWithoutWaiting = viewModel::skipMagnetFileSelectionAndAdd
        )
    }

    pendingPreview?.let { preview ->
        TorrentPreviewDialog(
            preview = preview,
            defaultSavePath = viewModel.previewInitialSavePath(preview),
            stagingPath = settings.defaultSavePath,
            defaultSequential = viewModel.previewInitialSequential(preview),
            initialStartNow = viewModel.previewInitialStartNow(preview),
            categories = categories,
            initialCategory = viewModel.previewInitialCategory(preview),
            onSendToDesktop = if (desktopConnected) { indices, sequential, start, category ->
                viewModel.sendPreviewToDesktop(preview, indices, sequential, start, category)
            } else null,
            onDismiss = viewModel::dismissTorrentPreview,
            onConfirm = { savePath, selectedIndices, seq, startNow, category, skipHashCheck ->
                viewModel.confirmAddTorrentPreview(
                    preview = preview,
                    customSavePath = savePath,
                    selectedIndices = selectedIndices,
                    sequential = seq,
                    startImmediately = startNow,
                    category = category,
                    skipHashCheck = skipHashCheck
                )
            }
        )
    }

    if (showAppPicker) {
        CustomAppPickerDialog(
            apps = installedApps,
            currentPackage = settings.customAppPackage,
            onDismiss = { showAppPicker = false },
            onSelectApp = { app ->
                viewModel.setCustomNavApp(app.packageName, app.label)
                showAppPicker = false
            },
            onClearApp = {
                viewModel.setCustomNavApp("", "")
                showAppPicker = false
            }
        )
    }

    TmdbMoreInfoFullscreenCard(
        baseMedia = activeMoreInfoMedia,
        fullState = tmdbFullState,
        onRetry = { id, type -> viewModel.loadFullTmdbInfo(id, type, forceRefresh = true) },
        onClose = {
            activeMoreInfoMedia = null
            viewModel.clearFullTmdbState()
        }
    )

    val firstInstallation = remember(context) {
        @Suppress("DEPRECATION")
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
    }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { folder ->
        if (folder != null) viewModel.confirmDownloadFolder(folder)
    }
    val legacyStorage = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.confirmDownloadFolder(null)
    }
    if (settingsLoaded && !showSplash && !settings.downloadFolderConfirmed) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Default download folder") },
            text = { Text("Choose a folder for new downloads or use Downloads / Droplet. Existing torrents keep their current locations.") },
            confirmButton = {
                TextButton(onClick = { folderPicker.launch(null) }) { Text("Choose folder") }
            },
            dismissButton = {
                TextButton(onClick = {
                    if (Build.VERSION.SDK_INT >= 29) viewModel.confirmDownloadFolder(null)
                    else legacyStorage.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                }) { Text("Use Downloads / Droplet") }
            }
        )
    } else if (settingsLoaded && !showSplash && firstInstallation?.let {
            needsInitialDetailChoice(it.firstInstallTime, it.lastUpdateTime, settings.detailModeOnboarded)
        } == true) {
        DetailModeOnboardingDialog(
            initialMode = settings.detailMode,
            onConfirm = { chosenMode ->
                viewModel.completeDetailModeOnboarding(chosenMode)
            }
        )
    }

    nowPlaying?.takeIf { it.expanded }?.let { now ->
        var showSubtitles by remember(now.key, settings.onlineSubtitlesEnabled) { mutableStateOf(false) }
        val allowSubtitles = settings.onlineSubtitlesEnabled && now.mime.startsWith("video/")
        NowPlayingSheet(now, viewModel.playback, if (nextEpisode) viewModel::playNextEpisode else null,
            musicPlaylist, viewModel::playMusicTrack, if (allowSubtitles) ({ showSubtitles = true }) else null)
        if (allowSubtitles && showSubtitles) {
            OnlineSubtitleDialog(
                providers = buildList {
                    if (settings.openSubtitlesKey.isNotBlank()) add(SubtitleProvider.OPEN_SUBTITLES)
                    if (settings.subDlKey.isNotBlank()) add(SubtitleProvider.SUBDL)
                },
                onDismiss = { showSubtitles = false },
                onSearch = { provider, language, title -> viewModel.searchOnlineSubtitles(now.key, provider, language, title) },
                onDownload = { provider, match -> viewModel.downloadOnlineSubtitle(now.key, provider, match) }
            )
        }
    }

    DropletSplashOverlay(
        visible = showSplash,
        onDismissFinished = { showSplash = false }
    )
}
