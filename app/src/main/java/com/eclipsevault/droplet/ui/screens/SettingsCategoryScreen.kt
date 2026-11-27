package com.eclipsevault.droplet.ui.screens

import kotlinx.coroutines.launch
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.MutablePreferences
import com.eclipsevault.droplet.core.Formatters
import com.eclipsevault.droplet.core.network.NetworkDiagnostics
import com.eclipsevault.droplet.core.network.NetworkDiagnosticsReport
import com.eclipsevault.droplet.core.storage.StorageUtils
import com.eclipsevault.droplet.data.db.BannedPeerEntity
import com.eclipsevault.droplet.data.db.CategoryEntity
import com.eclipsevault.droplet.data.settings.DropletSettings
import com.eclipsevault.droplet.data.settings.EncryptionMode
import com.eclipsevault.droplet.data.settings.ProxyTypeOption
import com.eclipsevault.droplet.data.settings.SettingsRepository
import com.eclipsevault.droplet.data.settings.TorrentDetailMode
import com.eclipsevault.droplet.ui.InstalledAppItem
import com.eclipsevault.droplet.ui.components.CustomAppPickerDialog
import com.eclipsevault.droplet.ui.components.FloatingNavFooterSpacer
import com.eclipsevault.droplet.ui.components.FolderPickerDialog
import com.eclipsevault.droplet.ui.components.PUBLIC_OPEN_TRACKERS_PRESET
import com.eclipsevault.droplet.ui.navigation.SettingsCategories
import com.eclipsevault.droplet.ui.theme.AppThemeMode
import com.eclipsevault.droplet.ui.theme.DropletThemeTokens
import com.eclipsevault.droplet.ui.theme.MonoTelemetryStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsCategoryScreen(
    category: String,
    settings: DropletSettings,
    installedApps: List<InstalledAppItem>,
    categories: List<CategoryEntity> = emptyList(),
    bannedPeers: List<BannedPeerEntity> = emptyList(),
    diagnosticsReport: NetworkDiagnosticsReport? = null,
    isRunningDiagnostics: Boolean = false,
    proxyTestResult: String? = null,
    onBack: () -> Unit,
    onNavigateCategory: (String) -> Unit,
    onOpenChangelog: () -> Unit,
    onSelectCustomApp: (String, String) -> Unit,
    onRefreshInstalledApps: () -> Unit,
    onSaveTmdbApiKey: (String) -> Unit,
    onTestTmdbCredential: suspend (String) -> Result<Unit>,
    onUpdateSetting: ((MutablePreferences) -> Unit) -> Unit,
    onImportIpFilter: (Uri) -> Unit,
    onSaveCategory: (String, String, String) -> Unit = { _, _, _ -> },
    onDeleteCategory: (String) -> Unit = {},
    onScanWatchFolderNow: () -> Unit = {},
    onRunDiagnostics: () -> Unit = {},
    onTestProxy: () -> Unit = {},
    onUnbanPeer: (String) -> Unit = {},
    onClearBannedPeers: () -> Unit = {},
    onExportBackup: (Uri) -> Unit = {},
    onImportBackup: (Uri, String?) -> Unit = { _, _ -> },
    onResetPreferences: () -> Unit,
    onShutdownEngine: () -> Unit,
    onRestartEngine: () -> Unit
) {
    if (category == SettingsCategories.ABOUT) {
        AboutDropletScreen(onBack = onBack, onOpenChangelog = onOpenChangelog)
        return
    }

    val title = when (category) {
        SettingsCategories.GENERAL -> "Storage"
        SettingsCategories.TRANSFER_DEFAULTS -> "Torrent defaults"
        SettingsCategories.TRACKER_DEFAULTS -> "Default trackers"
        SettingsCategories.APP_BEHAVIOR -> "App behavior"
        SettingsCategories.APPEARANCE -> "Appearance"
        SettingsCategories.MEDIA -> "Media & playback"
        SettingsCategories.SHORTCUT -> "Navigation shortcut"
        SettingsCategories.SEARCH -> "Torrent search sources"
        SettingsCategories.DIRECT -> "Direct downloads"
        SettingsCategories.CATEGORIES -> "Categories & Auto-Folders"
        SettingsCategories.WATCH_FOLDER -> "Watch Folder Automation"
        SettingsCategories.NETWORK -> "Network & Peer Discovery"
        SettingsCategories.DIAGNOSTICS -> "Network & Port Diagnostics"
        SettingsCategories.PROXY -> "Proxy Configuration"
        SettingsCategories.IP_FILTER -> "IP Filtering & Peer Bans"
        SettingsCategories.BANDWIDTH -> "Bandwidth, Queue & Seed Caps"
        SettingsCategories.POWER -> "Power & Data"
        SettingsCategories.PROFILES -> "Transfer profiles"
        SettingsCategories.SCHEDULE -> "Active Hours Schedule"
        SettingsCategories.NOTIFICATIONS -> "Notifications"
        SettingsCategories.BACKUP -> "Backup & Restore (JSON)"
        else -> "Settings"
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(title, fontWeight = FontWeight.SemiBold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("settings_sub_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (category) {
                    SettingsCategories.GENERAL -> StorageSettingsContent(settings, onUpdateSetting)
                    SettingsCategories.TRANSFER_DEFAULTS -> TorrentDefaultSettings(settings, onUpdateSetting)
                    SettingsCategories.TRACKER_DEFAULTS -> TrackerDefaultSettings(settings, onUpdateSetting)
                    SettingsCategories.APP_BEHAVIOR -> AppBehaviorSettings(
                        settings = settings,
                        onUpdateSetting = onUpdateSetting,
                        onResetPreferences = onResetPreferences,
                        onShutdownEngine = onShutdownEngine,
                        onRestartEngine = onRestartEngine
                    )
                    SettingsCategories.APPEARANCE -> AppearanceSettingsContent(settings, onUpdateSetting)
                    SettingsCategories.MEDIA -> MediaSettingsContent(settings, onSaveTmdbApiKey, onTestTmdbCredential, onUpdateSetting)
                    SettingsCategories.SHORTCUT -> ShortcutSettingsContent(settings, installedApps, onSelectCustomApp, onRefreshInstalledApps)
                    SettingsCategories.SEARCH -> SearchSourceSettings(settings, onUpdateSetting)
                    SettingsCategories.DIRECT -> DirectDownloadsSettings(settings, onUpdateSetting)
                    SettingsCategories.CATEGORIES -> CategoriesSettingsContent(
                        categories = categories,
                        defaultSavePath = settings.defaultSavePath,
                        onSaveCategory = onSaveCategory,
                        onDeleteCategory = onDeleteCategory
                    )
                    SettingsCategories.WATCH_FOLDER -> WatchFolderSettingsContent(
                        settings = settings,
                        onUpdateSetting = onUpdateSetting,
                        onScanWatchFolderNow = onScanWatchFolderNow
                    )
                    SettingsCategories.NETWORK -> NetworkSettingsContent(
                        settings = settings,
                        onUpdateSetting = onUpdateSetting,
                        onOpenProxy = { onNavigateCategory(SettingsCategories.PROXY) },
                        onOpenIpFilter = { onNavigateCategory(SettingsCategories.IP_FILTER) },
                        onOpenDiagnostics = { onNavigateCategory(SettingsCategories.DIAGNOSTICS) }
                    )
                    SettingsCategories.DIAGNOSTICS -> DiagnosticsSettingsContent(
                        report = diagnosticsReport,
                        isRunning = isRunningDiagnostics,
                        onRunDiagnostics = onRunDiagnostics
                    )
                    SettingsCategories.PROXY -> ProxySettingsContent(
                        settings = settings,
                        proxyTestResult = proxyTestResult,
                        onUpdateSetting = onUpdateSetting,
                        onTestProxy = onTestProxy
                    )
                    SettingsCategories.IP_FILTER -> IpFilterSettingsContent(
                        settings = settings,
                        bannedPeers = bannedPeers,
                        onUpdateSetting = onUpdateSetting,
                        onImportIpFilter = onImportIpFilter,
                        onUnbanPeer = onUnbanPeer,
                        onClearBannedPeers = onClearBannedPeers
                    )
                    SettingsCategories.BANDWIDTH -> BandwidthSettingsContent(settings, onUpdateSetting)
                    SettingsCategories.POWER -> PowerSettingsContent(
                        settings = settings,
                        onUpdateSetting = onUpdateSetting,
                        onOpenSchedule = { onNavigateCategory(SettingsCategories.SCHEDULE) }
                    )
                    SettingsCategories.SCHEDULE -> ScheduleSettingsContent(settings, onUpdateSetting)
                    SettingsCategories.PROFILES -> TransferProfilesContent(settings)
                    SettingsCategories.NOTIFICATIONS -> NotificationSettingsContent(settings, onUpdateSetting)
                    SettingsCategories.BACKUP -> BackupSettingsContent(
                        onExportBackup = onExportBackup,
                        onImportBackup = onImportBackup
                    )
                }
                FloatingNavFooterSpacer()
            }
        }
    }
}

@Composable
private fun StorageSettingsContent(
    settings: DropletSettings,
    onUpdateSetting: ((MutablePreferences) -> Unit) -> Unit
) {
    val context = LocalContext.current
    var pathDraft by remember(settings.defaultSavePath) { mutableStateOf(settings.defaultSavePath) }
    var incompletePathDraft by remember(settings.incompleteSavePath) { mutableStateOf(settings.incompleteSavePath) }
    var lowSpaceThresholdDraft by remember(settings.lowStorageThresholdMb) { mutableStateOf(settings.lowStorageThresholdMb.toString()) }


    var showDefaultFolderPicker by remember { mutableStateOf(false) }
    var showIncompleteFolderPicker by remember { mutableStateOf(false) }

    val defaultSafPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            StorageUtils.takePersistableTreePermission(context, treeUri)
            val posix = StorageUtils.resolveTreeUriToPosixPath(context, treeUri)
            onUpdateSetting { prefs ->
                if (posix != null) {
                    prefs[SettingsRepository.KEY_DEFAULT_SAVE_PATH] = posix
                    prefs[SettingsRepository.KEY_DEFAULT_SAVE_TREE_URI] = ""
                    pathDraft = posix
                } else {
                    prefs[SettingsRepository.KEY_DEFAULT_SAVE_TREE_URI] = treeUri.toString()
                }
            }
        }
    }

    val freeSpaceBytes = remember(pathDraft) { StorageUtils.getStorageFreeSpaceBytes(pathDraft) }

    OneUiSectionCard {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Default Download Folder", style = MaterialTheme.typography.titleSmall)
            OutlinedTextField(
                value = pathDraft,
                onValueChange = { pathDraft = it },
                trailingIcon = {
                    IconButton(onClick = { showDefaultFolderPicker = true }) {
                        Icon(Icons.Default.FolderOpen, contentDescription = "Browse folder")
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            if (settings.defaultSaveTreeUri.isNotBlank()) {
                Text(
                    text = "External SAF folder: ${StorageUtils.getSafTreeDisplayName(context, settings.defaultSaveTreeUri)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            } else if (freeSpaceBytes >= 0L) {
                Text(
                    text = "Free space: ${Formatters.formatBytes(freeSpaceBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        if (pathDraft.isNotBlank()) {
                            onUpdateSetting {
                                it[SettingsRepository.KEY_DEFAULT_SAVE_PATH] = pathDraft.trim()
                                it[SettingsRepository.KEY_DEFAULT_SAVE_TREE_URI] = ""
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Save Path")
                }
                OutlinedButton(
                    onClick = { showDefaultFolderPicker = true },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Browse")
                }
            }
            if (settings.defaultSaveTreeUri.isNotBlank()) {
                TextButton(
                    onClick = {
                        onUpdateSetting { it[SettingsRepository.KEY_DEFAULT_SAVE_TREE_URI] = "" }
                    }
                ) { Text("Clear External SAF Folder") }
            }
        }
    }

    OneUiSectionCard {
        OneUiSwitchRow(
            title = "Use separate Incomplete folder",
            subtitle = "Download partial pieces in an incomplete staging folder",
            checked = settings.useIncompleteDir,
            onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_USE_INCOMPLETE_DIR] = v } }
        )
        AnimatedVisibility(
            visible = settings.useIncompleteDir,
            enter = fadeIn(tween(160)) + expandVertically(tween(190)),
            exit = fadeOut(tween(130)) + shrinkVertically(tween(160))
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = incompletePathDraft,
                    onValueChange = { incompletePathDraft = it },
                    label = { Text("Incomplete Downloads Folder") },
                    trailingIcon = {
                        IconButton(onClick = { showIncompleteFolderPicker = true }) {
                            Icon(Icons.Default.FolderOpen, contentDescription = "Browse incomplete folder")
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        if (incompletePathDraft.isNotBlank()) {
                            onUpdateSetting { it[SettingsRepository.KEY_INCOMPLETE_SAVE_PATH] = incompletePathDraft.trim() }
                        }
                    }
                ) { Text("Save Incomplete Path") }
                OneUiSwitchRow(
                    title = "Auto-move completed torrents",
                    subtitle = "Relocate files to destination folder when download reaches 100%",
                    checked = settings.autoMoveOnComplete,
                    onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_AUTO_MOVE_ON_COMPLETE] = v } }
                )
            }
        }
        OneUiDivider()
        OneUiSwitchRow(
            title = "Low-storage guard",
            subtitle = "Auto-pause downloads when free disk space drops below threshold",
            checked = settings.pauseOnLowStorage,
            onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_PAUSE_ON_LOW_STORAGE] = v } }
        )
        AnimatedVisibility(
            visible = settings.pauseOnLowStorage,
            enter = fadeIn(tween(160)) + expandVertically(tween(190)),
            exit = fadeOut(tween(130)) + shrinkVertically(tween(160))
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = lowSpaceThresholdDraft,
                    onValueChange = { lowSpaceThresholdDraft = it.filter(Char::isDigit) },
                    label = { Text("Minimum free space (MiB)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(onClick = {
                    val mb = (lowSpaceThresholdDraft.toIntOrNull() ?: 512).coerceAtLeast(64)
                    onUpdateSetting { it[SettingsRepository.KEY_LOW_STORAGE_THRESHOLD_MB] = mb }
                }) { Text("Apply") }
            }
        }
    }


    if (showDefaultFolderPicker) {
        FolderPickerDialog(
            initialPath = pathDraft,
            onSelectPosixPath = { chosen ->
                pathDraft = chosen
                onUpdateSetting {
                    it[SettingsRepository.KEY_DEFAULT_SAVE_PATH] = chosen
                    it[SettingsRepository.KEY_DEFAULT_SAVE_TREE_URI] = ""
                }
                showDefaultFolderPicker = false
            },
            onLaunchSystemSafPicker = {
                showDefaultFolderPicker = false
                defaultSafPicker.launch(null)
            },
            onDismiss = { showDefaultFolderPicker = false }
        )
    }

    if (showIncompleteFolderPicker) {
        FolderPickerDialog(
            initialPath = incompletePathDraft,
            title = "Choose Incomplete Staging Folder",
            onSelectPosixPath = { chosen ->
                incompletePathDraft = chosen
                onUpdateSetting { it[SettingsRepository.KEY_INCOMPLETE_SAVE_PATH] = chosen }
                showIncompleteFolderPicker = false
            },
            onDismiss = { showIncompleteFolderPicker = false }
        )
    }


}

@Composable
private fun TorrentDefaultSettings(settings: DropletSettings, onUpdateSetting: ((MutablePreferences) -> Unit) -> Unit) {
    OneUiSectionCard {
        OneUiSwitchRow(
            title = "Keep .torrent metadata files",
            subtitle = "Cache .torrent files internally for fast session restore",
            checked = settings.keepTorrentFiles,
            onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_KEEP_TORRENT_FILES] = v } }
        )
        OneUiDivider()
        OneUiSwitchRow(
            title = "Keep seeding after completion",
            subtitle = "Automatically pause when unchecked",
            checked = settings.keepSeedingOnComplete,
            onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_KEEP_SEEDING] = v } }
        )
        OneUiDivider()
        OneUiSwitchRow(
            title = "Sequential download by default",
            subtitle = "Download pieces in order when adding new torrents",
            checked = settings.sequentialByDefault,
            onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_SEQUENTIAL_DEFAULT] = v } }
        )

    }
}

@Composable
private fun TrackerDefaultSettings(settings: DropletSettings, onUpdateSetting: ((MutablePreferences) -> Unit) -> Unit) {
    var defaultTrackersDraft by remember(settings.customDefaultTrackers) { mutableStateOf(settings.customDefaultTrackers) }
    OneUiSectionCard {
        OneUiSwitchRow(
            title = "Auto-inject default trackers",
            subtitle = "Append custom trackers automatically to newly added magnets",
            checked = settings.autoInjectDefaultTrackers,
            onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_AUTO_INJECT_DEFAULT_TRACKERS] = v } }
        )
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = defaultTrackersDraft,
                onValueChange = { defaultTrackersDraft = it },
                label = { Text("Default tracker URLs (one per line)") },
                minLines = 3,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(
                    onClick = {
                        val existing = defaultTrackersDraft.lines().map { it.trim() }.filter { it.isNotBlank() }
                        defaultTrackersDraft = (existing + PUBLIC_OPEN_TRACKERS_PRESET).distinct().joinToString("\n")
                    },
                    label = { Text("Insert Open Trackers") }
                )
                Button(
                    onClick = {
                        onUpdateSetting { it[SettingsRepository.KEY_CUSTOM_DEFAULT_TRACKERS] = defaultTrackersDraft.trim() }
                    }
                ) { Text("Save Trackers") }
            }
        }
    }


}

@Composable
private fun AppBehaviorSettings(settings: DropletSettings, onUpdateSetting: ((MutablePreferences) -> Unit) -> Unit, onResetPreferences: () -> Unit, onShutdownEngine: () -> Unit, onRestartEngine: () -> Unit) {
    var showResetConfirm by remember { mutableStateOf(false) }
    OneUiSectionCard {
        OneUiSwitchRow(
            title = "Clipboard magnet auto-detect",
            subtitle = "Offer to queue a copied magnet URI when returning to Droplet",
            checked = settings.clipboardAutoDetect,
            onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_CLIPBOARD_AUTO_DETECT] = v } }
        )
        OneUiDivider()
        OneUiSwitchRow(
            title = "Start engine on device boot",
            checked = settings.autoStartOnBoot,
            onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_AUTO_START_BOOT] = v } }
        )
        OneUiDivider()
        OneUiSwitchRow(
            title = "Confirm swipe-back exit",
            subtitle = "Require a second back swipe on the main screen to exit",
            checked = settings.confirmExitSwipe,
            onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_CONFIRM_EXIT] = v } }
        )
    }


    OneUiSectionCard {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Engine Control & Reset", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onRestartEngine, modifier = Modifier.weight(1f)) {
                    Text("Start Engine")
                }
                OutlinedButton(onClick = onShutdownEngine, modifier = Modifier.weight(1f)) {
                    Text("Stop Engine")
                }
            }
            OutlinedButton(
                onClick = { showResetConfirm = true },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Reset Preferences Only")
            }
        }
    }


    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("Reset preferences?") },
            text = { Text("This restores all Droplet settings to their defaults without removing your active torrents or downloaded files.") },
            confirmButton = {
                Button(
                    onClick = {
                        showResetConfirm = false
                        onResetPreferences()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) { Text("Reset") }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun AppearanceSettingsContent(settings: DropletSettings, onUpdateSetting: ((MutablePreferences) -> Unit) -> Unit) {
    OneUiSectionCard {
        Column(modifier = Modifier.padding(vertical = 8.dp)) {
            Text(
                "Theme Mode",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            AppThemeMode.entries.forEach { mode ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onUpdateSetting { it[SettingsRepository.KEY_THEME_MODE] = mode.name }
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = settings.themeMode == mode,
                        onClick = { onUpdateSetting { it[SettingsRepository.KEY_THEME_MODE] = mode.name } }
                    )
                    Text(mode.label, modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
    }

    OneUiSectionCard {
        OneUiSwitchRow(
            title = "Dynamic Color (Material You)",
            subtitle = "Adapt accent palette to device wallpaper on Android 12+",
            checked = settings.dynamicColor,
            onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_DYNAMIC_COLOR] = v } }
        )
        OneUiDivider()
        OneUiSwitchRow(
            title = "Compact torrent cards",
            subtitle = "Show single-line titles and denser progress rows",
            checked = settings.compactListMode,
            onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_COMPACT_LIST] = v } }
        )
    }


}

@Composable
private fun ShortcutSettingsContent(settings: DropletSettings, installedApps: List<InstalledAppItem>, onSelectCustomApp: (String, String) -> Unit, onRefreshInstalledApps: () -> Unit) {
    var showAppPicker by remember { mutableStateOf(false) }
    OneUiSectionCard {
        OneUiNavRow(
            icon = Icons.Default.Apps,
            iconTint = MaterialTheme.colorScheme.primary,
            title = "Custom Nav Bar App Shortcut",
            subtitle = "Choose an installed app to show alongside Torrent Search on the middle navigation button",
            summary = if (settings.customAppLabel.isNotBlank()) settings.customAppLabel else "Not set (tap to choose)",
            onClick = {
                onRefreshInstalledApps()
                showAppPicker = true
            },
            testTag = "settings_custom_app_shortcut"
        )
    }


    if (showAppPicker) {
        CustomAppPickerDialog(
            apps = installedApps,
            currentPackage = settings.customAppPackage,
            onDismiss = { showAppPicker = false },
            onSelectApp = { app ->
                onSelectCustomApp(app.packageName, app.label)
                showAppPicker = false
            },
            onClearApp = {
                onSelectCustomApp("", "")
                showAppPicker = false
            }
        )
    }
}


@Composable
private fun MediaSettingsContent(settings: DropletSettings, onSaveTmdbApiKey: (String) -> Unit, onTestTmdbCredential: suspend (String) -> Result<Unit>, onUpdateSetting: ((MutablePreferences) -> Unit) -> Unit) {
    var apiKeyDraft by remember(settings.tmdbApiKey) { mutableStateOf(settings.tmdbApiKey) }
    var showApiKey by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current


    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var testing by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    OneUiSectionCard {
        Column(modifier = Modifier.padding(vertical = 8.dp)) {
            Text(
                "Torrent Detail Page Mode",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            TorrentDetailMode.entries.forEach { mode ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onUpdateSetting { it[SettingsRepository.KEY_DETAIL_MODE] = mode.name }
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .testTag("settings_detail_mode_${mode.name.lowercase()}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = settings.detailMode == mode,
                        onClick = { onUpdateSetting { it[SettingsRepository.KEY_DETAIL_MODE] = mode.name } }
                    )
                    Column(modifier = Modifier.padding(start = 8.dp)) {
                        Text(mode.label, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            text = if (mode == TorrentDetailMode.MEDIA) {
                                "Movie/TV posters, synopsis, cast & series Episodes page via TMDB API"
                            } else {
                                "Technical BitTorrent swarm telemetry only — no TMDB API requests"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    OneUiSectionCard {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("TMDB API Key", style = MaterialTheme.typography.titleSmall)
            Text(
                text = "Enter a TMDB v3 API key or API Read Access Token for posters, More Info and episode stills.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = apiKeyDraft,
                onValueChange = { apiKeyDraft = it; status = null },
                label = { Text("TMDB API key") },
                placeholder = { Text("Paste a key or read token") },
                leadingIcon = { Icon(Icons.Default.Key, contentDescription = null) },
                trailingIcon = {
                    Row {
                        IconButton(onClick = { showApiKey = !showApiKey }) {
                            Icon(
                                imageVector = if (showApiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showApiKey) "Hide API key" else "Show API key"
                            )
                        }
                        IconButton(onClick = {
                            clipboard.getText()?.text?.let { apiKeyDraft = it.trim() }
                        }) {
                            Icon(Icons.Default.ContentPaste, contentDescription = "Paste TMDB API key")
                        }
                    }
                },
                visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_tmdb_api_key_input")
            )
            status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            TextButton(enabled = !testing && apiKeyDraft.isNotBlank(), onClick = {
                val submitted = apiKeyDraft
                testing = true
                scope.launch {
                    val result = onTestTmdbCredential(submitted)
                    if (apiKeyDraft == submitted) status = result.fold({ "TMDB connection works. Save to apply." }, { it.message ?: "Could not reach TMDB." })
                    testing = false
                }
            }) { Text(if (testing) "Testing…" else "Test connection") }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { onSaveTmdbApiKey(apiKeyDraft) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("settings_tmdb_api_key_save")
                ) {
                    Text("Save Key")
                }
                AnimatedVisibility(
                    visible = settings.tmdbApiKey.isNotBlank() || apiKeyDraft.isNotBlank(),
                    enter = fadeIn(tween(150)) + expandVertically(tween(170)),
                    exit = fadeOut(tween(120)) + shrinkVertically(tween(150))
                ) {
                    OutlinedButton(
                        onClick = {
                            apiKeyDraft = ""
                            onSaveTmdbApiKey("")
                        },
                        modifier = Modifier.testTag("settings_tmdb_api_key_clear")
                    ) {
                        Text("Clear")
                    }
                }
            }
        }
    }


    OnlineSubtitleSettings(settings, onUpdateSetting)
}

@Composable
private fun NetworkSettingsContent(
    settings: DropletSettings,
    onUpdateSetting: ((MutablePreferences) -> Unit) -> Unit,
    onOpenProxy: () -> Unit,
    onOpenIpFilter: () -> Unit,
    onOpenDiagnostics: () -> Unit
) {
    var portDraft by remember(settings.listenPort) { mutableStateOf(settings.listenPort.toString()) }
    var ifaceRefresh by remember { mutableStateOf(0) }
    val interfaces = remember(ifaceRefresh) { NetworkDiagnostics.listActiveInterfaces() }

    OneUiSectionCard {
        OneUiSwitchRow("DHT (Distributed Hash Table)", checked = settings.enableDht, onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_DHT] = v } })
        OneUiDivider()
        OneUiSwitchRow(
            title = "UDP PeX (Peer Exchange)",
            subtitle = "Exchange peer addresses directly over µTP/UDP swarms",
            checked = settings.enablePex,
            onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_PEX] = v } }
        )
        OneUiDivider()
        OneUiSwitchRow("LSD (Local Service Discovery)", checked = settings.enableLsd, onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_LSD] = v } })
        OneUiDivider()
        OneUiSwitchRow(
            title = "WebTorrent & Open UDP Introducers",
            subtitle = "Inject open UDP & WebTorrent WSS introducer trackers to discover peers faster",
            checked = settings.enableWebTorrentDiscovery,
            onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_WEBTORRENT_DISCOVERY] = v } }
        )
        OneUiDivider()
        OneUiSwitchRow("UPnP / NAT-PMP Port Mapping", checked = settings.enableUpnp, onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_UPNP] = v } })
        OneUiDivider()
        OneUiSwitchRow("µTP Transport Protocol", checked = settings.enableUtp, onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_UTP] = v } })
        OneUiDivider()
        OneUiSwitchRow(
            title = "Validate HTTPS tracker certificates",
            subtitle = "Verify TLS certificates for HTTPS BitTorrent trackers",
            checked = settings.validateHttpsTrackers,
            onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_VALIDATE_HTTPS] = v } }
        )
    }

    OneUiSectionCard {
        OneUiSwitchRow(
            title = "Random listening port on startup",
            checked = settings.randomPortOnStart,
            onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_RANDOM_PORT] = v } }
        )
        AnimatedVisibility(
            visible = !settings.randomPortOnStart,
            enter = fadeIn(tween(160)) + expandVertically(tween(190)),
            exit = fadeOut(tween(130)) + shrinkVertically(tween(160))
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = portDraft,
                    onValueChange = { portDraft = it.filter(Char::isDigit) },
                    label = { Text("Port (1024-65535)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(onClick = {
                    val p = portDraft.toIntOrNull()?.coerceIn(1024, 65535) ?: 6881
                    onUpdateSetting { it[SettingsRepository.KEY_LISTEN_PORT] = p }
                }) { Text("Apply") }
            }
        }
    }

    OneUiSectionCard {
        Column(modifier = Modifier.padding(vertical = 8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Network Interface Binding", style = MaterialTheme.typography.titleSmall)
                TextButton(onClick = { ifaceRefresh++ }) { Text("Refresh") }
            }
            val options = buildList {
                add("" to "Any interface (Default)")
                add("VPN_ONLY" to "Active VPN tunnel only")
                interfaces.forEach { iface ->
                    add(iface.name to "${iface.displayName}${if (iface.isVpn) " [VPN]" else ""}")
                }
            }
            options.forEach { (value, label) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onUpdateSetting { it[SettingsRepository.KEY_BIND_NETWORK_INTERFACE] = value } }
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = settings.bindNetworkInterface == value,
                        onClick = { onUpdateSetting { it[SettingsRepository.KEY_BIND_NETWORK_INTERFACE] = value } }
                    )
                    Text(label, modifier = Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium)
                }
            }
            OneUiDivider()
            OneUiSwitchRow(
                title = "VPN Kill Switch",
                subtitle = "Automatically pause all torrent transfers whenever no active VPN is detected",
                checked = settings.vpnKillSwitch,
                onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_VPN_KILL_SWITCH] = v } }
            )
        }
    }

    OneUiSectionCard {
        Column(modifier = Modifier.padding(vertical = 8.dp)) {
            Text("Protocol Encryption", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            EncryptionMode.entries.forEach { mode ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onUpdateSetting { it[SettingsRepository.KEY_ENCRYPTION] = mode.name } }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = settings.encryptionMode == mode,
                        onClick = { onUpdateSetting { it[SettingsRepository.KEY_ENCRYPTION] = mode.name } }
                    )
                    Text(mode.label, modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
        OneUiDivider()
        OneUiSwitchRow(
            title = "Anonymous mode",
            subtitle = "Hide client user-agent and avoid leaking local IP info",
            checked = settings.anonymousMode,
            onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_ANONYMOUS] = v } }
        )
    }

    OneUiSectionCard {
        OneUiNavRow(
            icon = Icons.Default.Lan,
            iconTint = MaterialTheme.colorScheme.primary,
            title = "Proxy Settings",
            subtitle = "Route peer, hostname, and tracker traffic via SOCKS5 or HTTP",
            summary = settings.proxyType.label,
            onClick = onOpenProxy
        )
        OneUiDivider()
        OneUiNavRow(
            icon = Icons.Default.Lan,
            iconTint = MaterialTheme.colorScheme.secondary,
            title = "IP Filtering & Banned Peers",
            subtitle = "Block peer ranges (.dat/.p2p) and manage banned peer IPs",
            summary = if (settings.ipFilterEnabled) "Active" else "Disabled",
            onClick = onOpenIpFilter
        )
        OneUiDivider()
        OneUiNavRow(
            icon = Icons.Default.NetworkCheck,
            iconTint = MaterialTheme.colorScheme.tertiary,
            title = "Run Network Diagnostics",
            subtitle = "Check external IP, VPN status, listen port, and proxy handshake",
            onClick = onOpenDiagnostics
        )
    }
}

@Composable
private fun ProxySettingsContent(
    settings: DropletSettings,
    proxyTestResult: String?,
    onUpdateSetting: ((MutablePreferences) -> Unit) -> Unit,
    onTestProxy: () -> Unit
) {
    var host by remember(settings.proxyHost) { mutableStateOf(settings.proxyHost) }
    var port by remember(settings.proxyPort) { mutableStateOf(settings.proxyPort.toString()) }
    var user by remember(settings.proxyUsername) { mutableStateOf(settings.proxyUsername) }
    var pass by remember(settings.proxyPassword) { mutableStateOf(settings.proxyPassword) }

    OneUiSectionCard {
        Column(modifier = Modifier.padding(vertical = 8.dp)) {
            Text("Proxy Type", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            ProxyTypeOption.entries.forEach { option ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onUpdateSetting { it[SettingsRepository.KEY_PROXY_TYPE] = option.name } }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = settings.proxyType == option,
                        onClick = { onUpdateSetting { it[SettingsRepository.KEY_PROXY_TYPE] = option.name } }
                    )
                    Text(option.label, modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
    }

    AnimatedVisibility(
        visible = settings.proxyType != ProxyTypeOption.NONE,
        enter = fadeIn(tween(170)) + expandVertically(tween(200)),
        exit = fadeOut(tween(130)) + shrinkVertically(tween(170))
    ) {
        OneUiSectionCard {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .animateContentSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(value = host, onValueChange = { host = it }, label = { Text("Proxy hostname / IP") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = port, onValueChange = { port = it.filter(Char::isDigit) }, label = { Text("Proxy port") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OneUiSwitchRow(
                    title = "Requires authentication",
                    checked = settings.proxyRequiresAuth,
                    onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_PROXY_AUTH] = v } }
                )
                AnimatedVisibility(
                    visible = settings.proxyRequiresAuth,
                    enter = fadeIn(tween(160)) + expandVertically(tween(180)),
                    exit = fadeOut(tween(120)) + shrinkVertically(tween(160))
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(value = user, onValueChange = { user = it }, label = { Text("Username") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = pass, onValueChange = { pass = it }, label = { Text("Password") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                }
                OneUiDivider()
                OneUiSwitchRow(
                    title = "Proxy hostname lookups",
                    checked = settings.proxyHostnames,
                    onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_PROXY_HOSTNAMES] = v } }
                )
                OneUiSwitchRow(
                    title = "Proxy peer connections",
                    checked = settings.proxyPeerConnections,
                    onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_PROXY_PEER_CONNS] = v } }
                )
                OneUiSwitchRow(
                    title = "Proxy tracker requests",
                    checked = settings.proxyTrackerConnections,
                    onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_PROXY_TRACKER_CONNS] = v } }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            onUpdateSetting {
                                it[SettingsRepository.KEY_PROXY_HOST] = host.trim()
                                it[SettingsRepository.KEY_PROXY_PORT] = port.toIntOrNull()?.coerceIn(1, 65535) ?: 1080
                                it[SettingsRepository.KEY_PROXY_USER] = user.trim()
                                it[SettingsRepository.KEY_PROXY_PASS] = pass
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Save Proxy") }
                    OutlinedButton(onClick = onTestProxy, modifier = Modifier.weight(1f)) {
                        Text("Test Proxy")
                    }
                }
                if (!proxyTestResult.isNullOrBlank()) {
                    Text(
                        text = proxyTestResult,
                        style = MonoTelemetryStyle,
                        color = if (proxyTestResult.startsWith("Connected")) DropletThemeTokens.semantic.seedingOnContainer else MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun IpFilterSettingsContent(
    settings: DropletSettings,
    bannedPeers: List<BannedPeerEntity>,
    onUpdateSetting: ((MutablePreferences) -> Unit) -> Unit,
    onImportIpFilter: (Uri) -> Unit,
    onUnbanPeer: (String) -> Unit,
    onClearBannedPeers: () -> Unit
) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onImportIpFilter(uri)
    }

    OneUiSectionCard {
        OneUiSwitchRow(
            title = "Enable IP filter",
            subtitle = if (settings.ipFilterFilePath.isBlank()) "Import a .dat or .p2p file below" else settings.ipFilterFilePath,
            checked = settings.ipFilterEnabled,
            onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_IP_FILTER_ENABLED] = v } }
        )
        OneUiDivider()
        Column(modifier = Modifier.padding(16.dp)) {
            Button(
                onClick = { picker.launch(arrayOf("*/*")) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Import IP Filter (.dat / .p2p)")
            }
        }
    }

    OneUiSectionCard {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Manually Banned Peer IPs (${bannedPeers.size})", style = MaterialTheme.typography.titleSmall)
                if (bannedPeers.isNotEmpty()) {
                    TextButton(onClick = onClearBannedPeers) { Text("Clear All") }
                }
            }
            if (bannedPeers.isEmpty()) {
                Text(
                    text = "No manually banned peer IPs yet. Ban any peer IP from a torrent's Peers tab.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                bannedPeers.forEach { banned ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(banned.ip, style = MonoTelemetryStyle, fontWeight = FontWeight.SemiBold)
                            Text(banned.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = { onUnbanPeer(banned.ip) }) { Text("Unban") }
                    }
                }
            }
        }
    }
}

@Composable
private fun BandwidthSettingsContent(
    settings: DropletSettings,
    onUpdateSetting: ((MutablePreferences) -> Unit) -> Unit
) {
    var downLimit by remember(settings.maxDownloadSpeedKiB) { mutableStateOf(settings.maxDownloadSpeedKiB.toString()) }
    var upLimit by remember(settings.maxUploadSpeedKiB) { mutableStateOf(settings.maxUploadSpeedKiB.toString()) }
    var activeDown by remember(settings.maxActiveDownloads) { mutableStateOf(settings.maxActiveDownloads.toString()) }
    var activeSeeds by remember(settings.maxActiveSeeds) { mutableStateOf(settings.maxActiveSeeds.toString()) }
    var activeTotal by remember(settings.maxActiveTorrents) { mutableStateOf(settings.maxActiveTorrents.toString()) }
    var maxConns by remember(settings.maxConnections) { mutableStateOf(settings.maxConnections.toString()) }
    var ratioLimit by remember(settings.seedRatioLimit) { mutableStateOf(if (settings.seedRatioLimit <= 0f) "0" else settings.seedRatioLimit.toString()) }
    var seedTimeMin by remember(settings.seedTimeLimitMinutes) { mutableStateOf(settings.seedTimeLimitMinutes.toString()) }

    OneUiSectionCard {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(value = downLimit, onValueChange = { downLimit = it.filter(Char::isDigit) }, label = { Text("Global Download Limit (KiB/s, 0 = unlimited)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = upLimit, onValueChange = { upLimit = it.filter(Char::isDigit) }, label = { Text("Global Upload Limit (KiB/s, 0 = unlimited)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = activeDown, onValueChange = { activeDown = it.filter(Char::isDigit) }, label = { Text("Max Active Downloads") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = activeSeeds, onValueChange = { activeSeeds = it.filter(Char::isDigit) }, label = { Text("Max Active Seeds") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = activeTotal, onValueChange = { activeTotal = it.filter(Char::isDigit) }, label = { Text("Max Active Torrents") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = maxConns, onValueChange = { maxConns = it.filter(Char::isDigit) }, label = { Text("Global Connections Limit") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                value = ratioLimit,
                onValueChange = { ratioLimit = it },
                label = { Text("Global Share Ratio Cap (0 = unlimited, e.g. 2.0)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = seedTimeMin,
                onValueChange = { seedTimeMin = it.filter(Char::isDigit) },
                label = { Text("Global Seed Time Cap (minutes, 0 = unlimited)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OneUiSwitchRow(
                title = "Remove torrent after seed cap",
                subtitle = "Remove completed torrent from queue (keeps downloaded files) instead of pausing",
                checked = settings.removeTorrentOnSeedLimit,
                onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_REMOVE_ON_SEED_LIMIT] = v } }
            )
            Button(
                onClick = {
                    onUpdateSetting {
                        it[SettingsRepository.KEY_MAX_DOWN_KIB] = downLimit.toIntOrNull() ?: 0
                        it[SettingsRepository.KEY_MAX_UP_KIB] = upLimit.toIntOrNull() ?: 0
                        it[SettingsRepository.KEY_MAX_ACTIVE_DOWN] = (activeDown.toIntOrNull() ?: 4).coerceAtLeast(1)
                        it[SettingsRepository.KEY_MAX_ACTIVE_SEEDS] = (activeSeeds.toIntOrNull() ?: 4).coerceAtLeast(1)
                        it[SettingsRepository.KEY_MAX_ACTIVE_TORRENTS] = (activeTotal.toIntOrNull() ?: 8).coerceAtLeast(1)
                        it[SettingsRepository.KEY_MAX_CONNECTIONS] = (maxConns.toIntOrNull() ?: 200).coerceIn(10, 2000)
                        it[SettingsRepository.KEY_SEED_RATIO_LIMIT] = ratioLimit.toFloatOrNull()?.coerceAtLeast(0f) ?: 0f
                        it[SettingsRepository.KEY_SEED_TIME_LIMIT_MIN] = seedTimeMin.toIntOrNull()?.coerceAtLeast(0) ?: 0
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Apply Limits")
            }
        }
    }
    SpeedScheduleSettings(settings, onUpdateSetting)
}

@Composable
private fun PowerSettingsContent(
    settings: DropletSettings,
    onUpdateSetting: ((MutablePreferences) -> Unit) -> Unit,
    onOpenSchedule: () -> Unit
) {
    var budget by remember(settings.meteredLimitMiB) { mutableStateOf(settings.meteredLimitMiB.toString()) }
    OneUiSectionCard {
        OneUiSwitchRow(
            title = "Wi-Fi / unmetered networks only",
            subtitle = "Automatically pause transfers on metered mobile data",
            checked = settings.wifiOnly,
            onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_WIFI_ONLY] = v } }
        )
        OneUiDivider()
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Daily metered data budget", style = MaterialTheme.typography.titleSmall)
            Text(
                "Counts uploads and downloads on metered networks. Usage resets at midnight. Set 0 for unlimited.",
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedTextField(
                value = budget,
                onValueChange = { budget = it.filter(Char::isDigit).take(6) },
                label = { Text("Budget in MiB") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            val limit = budget.toIntOrNull()?.takeIf { it in 0..100_000 }
            Button(
                onClick = { if (limit != null) onUpdateSetting { it[SettingsRepository.KEY_METERED_LIMIT_MIB] = limit } },
                enabled = limit != null && limit != settings.meteredLimitMiB
            ) { Text("Save budget") }
            if (settings.meteredLimitMiB > 0) {
                val overriding = settings.meteredOverrideUntilMillis > System.currentTimeMillis()
                TextButton(onClick = {
                    onUpdateSetting {
                        it[SettingsRepository.KEY_METERED_OVERRIDE_UNTIL] =
                            if (overriding) 0L else System.currentTimeMillis() + 60 * 60 * 1000L
                    }
                }) { Text(if (overriding) "End temporary override" else "Allow one extra hour") }
            }
        }
        OneUiDivider()
        OneUiSwitchRow(
            title = "Download only while charging",
            checked = settings.chargingOnly,
            onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_CHARGING_ONLY] = v } }
        )
        OneUiDivider()
        OneUiSwitchRow(
            title = "Pause on low battery",
            subtitle = "Auto-pause below ${settings.lowBatteryThreshold}% when unplugged",
            checked = settings.pauseOnLowBattery,
            onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_LOW_BATTERY_PAUSE] = v } }
        )
        AnimatedVisibility(
            visible = settings.pauseOnLowBattery,
            enter = fadeIn(tween(160)) + expandVertically(tween(190)),
            exit = fadeOut(tween(130)) + shrinkVertically(tween(160))
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text("Threshold: ${settings.lowBatteryThreshold}%", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = settings.lowBatteryThreshold.toFloat(),
                    onValueChange = { valPct ->
                        onUpdateSetting { it[SettingsRepository.KEY_LOW_BATTERY_THRESHOLD] = valPct.toInt() }
                    },
                    valueRange = 5f..40f,
                    steps = 6
                )
            }
        }
        OneUiDivider()
        OneUiSwitchRow(
            title = "Keep CPU awake while downloading",
            subtitle = "Acquire partial wake lock during active transfers",
            checked = settings.keepCpuAwakeWhileDownloading,
            onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_KEEP_CPU_AWAKE] = v } }
        )
        OneUiDivider()
        OneUiSwitchRow(
            title = "Keep Wi-Fi awake while downloading",
            subtitle = "Prevent Wi-Fi radio sleep during transfers",
            checked = settings.keepWifiAwakeWhileDownloading,
            onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_KEEP_WIFI_AWAKE] = v } }
        )
        OneUiDivider()
        OneUiSwitchRow(
            title = "Auto-stop service when idle",
            subtitle = "Stop foreground service after 2 minutes with no active downloads or seeds",
            checked = settings.autoStopServiceWhenIdle,
            onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_AUTO_STOP_IDLE] = v } }
        )
    }

    OneUiSectionCard {
        OneUiNavRow(
            icon = Icons.Default.BatteryChargingFull,
            iconTint = MaterialTheme.colorScheme.primary,
            title = "Scheduled Active Hours",
            subtitle = "Restrict downloads to a recurring daily time window",
            summary = if (settings.scheduleEnabled) {
                "${Formatters.formatMinutesOfDay(settings.scheduleStartMinute)} – ${Formatters.formatMinutesOfDay(settings.scheduleEndMinute)}"
            } else "Disabled",
            onClick = onOpenSchedule
        )
    }
}

@Composable
private fun ScheduleSettingsContent(
    settings: DropletSettings,
    onUpdateSetting: ((MutablePreferences) -> Unit) -> Unit
) {
    OneUiSectionCard {
        OneUiSwitchRow(
            title = "Enable daily schedule",
            checked = settings.scheduleEnabled,
            onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_SCHEDULE_ENABLED] = v } }
        )
        AnimatedVisibility(
            visible = settings.scheduleEnabled,
            enter = fadeIn(tween(170)) + expandVertically(tween(200)),
            exit = fadeOut(tween(130)) + shrinkVertically(tween(170))
        ) {
            Column {
                OneUiDivider()
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Start time: ${Formatters.formatMinutesOfDay(settings.scheduleStartMinute)}", style = MaterialTheme.typography.titleSmall)
                    Slider(
                        value = settings.scheduleStartMinute.toFloat(),
                        onValueChange = { m -> onUpdateSetting { it[SettingsRepository.KEY_SCHEDULE_START] = (m.toInt() / 15) * 15 } },
                        valueRange = 0f..1425f
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("End time: ${Formatters.formatMinutesOfDay(settings.scheduleEndMinute)}", style = MaterialTheme.typography.titleSmall)
                    Slider(
                        value = settings.scheduleEndMinute.toFloat(),
                        onValueChange = { m -> onUpdateSetting { it[SettingsRepository.KEY_SCHEDULE_END] = (m.toInt() / 15) * 15 } },
                        valueRange = 0f..1425f
                    )
                }
            }
        }
    }
}

@Composable
private fun NotificationSettingsContent(
    settings: DropletSettings,
    onUpdateSetting: ((MutablePreferences) -> Unit) -> Unit
) {
    OneUiSectionCard {
        OneUiSwitchRow(
            title = "Torrent finished alerts",
            checked = settings.notifyFinished,
            onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_NOTIFY_FINISHED] = v } }
        )
        OneUiDivider()
        OneUiSwitchRow(
            title = "Torrent error alerts",
            checked = settings.notifyErrors,
            onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_NOTIFY_ERRORS] = v } }
        )
        OneUiDivider()
        OneUiSwitchRow(
            title = "Show speed telemetry in service notification",
            checked = settings.showDetailedServiceNotification,
            onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_NOTIFY_SERVICE_DETAIL] = v } }
        )
    }
}

@Composable
private fun CategoriesSettingsContent(
    categories: List<CategoryEntity>,
    defaultSavePath: String,
    onSaveCategory: (String, String, String) -> Unit,
    onDeleteCategory: (String) -> Unit
) {
    var showAddDialog by remember { mutableStateOf(false) }

    OneUiSectionCard {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Download Categories (${categories.size})", style = MaterialTheme.typography.titleSmall)
                Button(onClick = { showAddDialog = true }) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Category")
                }
            }
            if (categories.isEmpty()) {
                Text(
                    text = "No categories yet. Create categories such as Movies, Linux ISOs, or Audio with optional auto-destination folders.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                categories.forEach { cat ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Label, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(cat.name, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = if (cat.savePath.isBlank()) "Uses default download folder" else cat.savePath,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { onDeleteCategory(cat.name) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete category", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var savePath by remember { mutableStateOf("") }
        var showFolderPicker by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("New Category") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Category name (e.g. Movies)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = savePath,
                        onValueChange = { savePath = it },
                        label = { Text("Auto-destination folder (optional)") },
                        trailingIcon = {
                            IconButton(onClick = { showFolderPicker = true }) {
                                Icon(Icons.Default.FolderOpen, contentDescription = "Browse folder")
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveCategory(name.trim(), "#0E7490", savePath.trim())
                        showAddDialog = false
                    },
                    enabled = name.isNotBlank()
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Cancel") }
            }
        )

        if (showFolderPicker) {
            FolderPickerDialog(
                initialPath = savePath.ifBlank { defaultSavePath },
                onSelectPosixPath = { chosen ->
                    savePath = chosen
                    showFolderPicker = false
                },
                onDismiss = { showFolderPicker = false }
            )
        }
    }
}

@Composable
private fun WatchFolderSettingsContent(
    settings: DropletSettings,
    onUpdateSetting: ((MutablePreferences) -> Unit) -> Unit,
    onScanWatchFolderNow: () -> Unit
) {
    val context = LocalContext.current
    val safPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            StorageUtils.takePersistableTreePermission(context, treeUri)
            onUpdateSetting { it[SettingsRepository.KEY_WATCH_FOLDER_TREE_URI] = treeUri.toString() }
        }
    }

    OneUiSectionCard {
        OneUiSwitchRow(
            title = "Enable Watch Folder",
            subtitle = "Automatically queue .torrent files dropped into the watched SAF directory",
            checked = settings.watchFolderEnabled,
            onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_WATCH_FOLDER_ENABLED] = v } }
        )
        OneUiDivider()
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = if (settings.watchFolderTreeUri.isBlank()) {
                    "No watch folder selected yet."
                } else {
                    "Watching: ${StorageUtils.getSafTreeDisplayName(context, settings.watchFolderTreeUri)}"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { safPicker.launch(null) }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Pick Folder")
                }
                OutlinedButton(
                    onClick = onScanWatchFolderNow,
                    enabled = settings.watchFolderTreeUri.isNotBlank(),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Scan Now")
                }
            }
        }
        OneUiDivider()
        OneUiSwitchRow(
            title = "Delete .torrent after import",
            subtitle = "Remove source .torrent file from the watch folder once queued",
            checked = settings.watchFolderDeleteAfterImport,
            onCheckedChange = { v -> onUpdateSetting { it[SettingsRepository.KEY_WATCH_FOLDER_DELETE] = v } }
        )
        OneUiDivider()
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Scan interval: ${settings.watchFolderIntervalMinutes} minutes", style = MaterialTheme.typography.labelMedium)
            Slider(
                value = settings.watchFolderIntervalMinutes.toFloat(),
                onValueChange = { m ->
                    onUpdateSetting { it[SettingsRepository.KEY_WATCH_FOLDER_INTERVAL_MIN] = m.toInt().coerceIn(5, 60) }
                },
                valueRange = 5f..60f
            )
        }
    }
}

@Composable
private fun DiagnosticsSettingsContent(
    report: NetworkDiagnosticsReport?,
    isRunning: Boolean,
    onRunDiagnostics: () -> Unit
) {
    OneUiSectionCard {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Live Connectivity & Port Inspection", style = MaterialTheme.typography.titleSmall)
            Button(
                onClick = onRunDiagnostics,
                enabled = !isRunning,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isRunning) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Running Diagnostics...")
                } else {
                    Text("Run Network Diagnostics")
                }
            }
            if (report != null) {
                HorizontalDivider()
                Text("External IP: ${report.externalIpAddress}", style = MonoTelemetryStyle)
                Text("VPN Connected: ${if (report.isVpnConnected) "Yes" else "No"}", style = MonoTelemetryStyle)
                Text("Listen Port: ${report.listenPort} (${if (report.isListening) "Listening" else "Stopped"})", style = MonoTelemetryStyle)
                Text("DHT Nodes: ${report.dhtNodes}", style = MonoTelemetryStyle)
                Text("Proxy Check: ${report.proxyStatus}", style = MonoTelemetryStyle)
                Text("Tested at: ${Formatters.formatDateTime(report.testedAtMillis)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                HorizontalDivider()
                Text("Active Interfaces (${report.activeInterfaces.size})", style = MaterialTheme.typography.labelLarge)
                if (report.activeInterfaces.isEmpty()) {
                    Text("No active non-loopback interfaces detected.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    report.activeInterfaces.forEach { iface ->
                        Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = CircleShape) {
                            Text(
                                text = "${iface.displayName}${if (iface.isVpn) " • VPN" else ""}",
                                style = MonoTelemetryStyle,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BackupSettingsContent(
    onExportBackup: (Uri) -> Unit,
    onImportBackup: (Uri, String?) -> Unit
) {
    var selectedBackup by remember { mutableStateOf<Uri?>(null) }
    var chooseRestoreFolder by remember { mutableStateOf(false) }
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) onExportBackup(uri)
    }
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) selectedBackup = uri
    }

    if (chooseRestoreFolder) {
        FolderPickerDialog(
            initialPath = "",
            title = "Choose a folder for restored torrents",
            onSelectPosixPath = { path ->
                selectedBackup?.let { onImportBackup(it, path) }
                selectedBackup = null
                chooseRestoreFolder = false
            },
            onDismiss = { chooseRestoreFolder = false }
        )
    } else if (selectedBackup != null) {
        AlertDialog(
            onDismissRequest = { selectedBackup = null },
            title = { Text("Restore torrent queue") },
            text = { Text("Use the saved storage paths or choose a new folder. Droplet can verify any existing files it finds there.") },
            confirmButton = {
                TextButton(onClick = { chooseRestoreFolder = true }) { Text("Choose folder") }
            },
            dismissButton = {
                TextButton(onClick = {
                    selectedBackup?.let { onImportBackup(it, null) }
                    selectedBackup = null
                }) { Text("Use saved paths") }
            }
        )
    }

    OneUiSectionCard {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Droplet JSON Backup", style = MaterialTheme.typography.titleSmall)
            Text(
                text = "Save your torrent queue, file priorities, settings, categories, and RSS rules as JSON. Downloaded files stay in their folders.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = { exportLauncher.launch("droplet-backup.json") },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Export Backup (.json)")
            }
            OutlinedButton(
                onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Restore Backup (.json)")
            }
        }
    }
}

@Composable
private fun SearchSourceSettings(settings: DropletSettings, onUpdateSetting: ((MutablePreferences) -> Unit) -> Unit) {
    var torznabUrlDraft by remember(settings.customTorznabUrl) { mutableStateOf(settings.customTorznabUrl) }
    var torznabKeyDraft by remember(settings.customTorznabApiKey) { mutableStateOf(settings.customTorznabApiKey) }
    OneUiSectionCard {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Custom Torznab Search Indexer", style = MaterialTheme.typography.titleSmall)
            Text(
                text = "Optional Jackett or Prowlarr Torznab endpoint used alongside Internet Archive in Torrent Search.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = torznabUrlDraft,
                onValueChange = { torznabUrlDraft = it },
                label = { Text("Torznab API URL") },
                placeholder = { Text("https://indexer.example.org/api") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = torznabKeyDraft,
                onValueChange = { torznabKeyDraft = it },
                label = { Text("Torznab API Key (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    onUpdateSetting {
                        it[SettingsRepository.KEY_CUSTOM_TORZNAB_URL] = torznabUrlDraft.trim()
                        it[SettingsRepository.KEY_CUSTOM_TORZNAB_API_KEY] = torznabKeyDraft.trim()
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Save Search Endpoint") }
        }
    }

}
