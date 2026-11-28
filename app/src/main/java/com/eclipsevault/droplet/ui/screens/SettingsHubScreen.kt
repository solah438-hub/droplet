package com.eclipsevault.droplet.ui.screens

import com.eclipsevault.droplet.ui.theme.livingScreenColor
import com.eclipsevault.droplet.ui.theme.LivingRole
import com.eclipsevault.droplet.ui.theme.livingSurfaceArt
import com.eclipsevault.droplet.ui.components.motionClick
import com.eclipsevault.droplet.ui.components.fieldMotion
import com.eclipsevault.droplet.ui.theme.livingSurfaceColor
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eclipsevault.droplet.core.AppIdentity
import com.eclipsevault.droplet.core.ReleaseCategory
import com.eclipsevault.droplet.core.ReleaseCategoryType
import com.eclipsevault.droplet.core.ReleaseEntry
import com.eclipsevault.droplet.data.settings.DropletSettings
import com.eclipsevault.droplet.ui.components.AnimatedDropletEmblemVector
import com.eclipsevault.droplet.ui.components.FloatingNavFooterSpacer
import com.eclipsevault.droplet.ui.navigation.SettingsCategories
import com.eclipsevault.droplet.ui.theme.DropletThemeTokens
import com.eclipsevault.droplet.ui.theme.MonoTelemetryStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsHubScreen(
    onOpenCategory: (String) -> Unit,
    onOpenChangelog: () -> Unit,
    onOpenUpdates: () -> Unit,
    onOpenDesktop: () -> Unit,
    onOpenStorageDashboard: () -> Unit = {},
    onOpenTransferAnalytics: () -> Unit = {},
    scrollState: LazyListState = rememberLazyListState(),
    modifier: Modifier = Modifier
) {
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = livingScreenColor(),
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            TopAppBar(
                title = { Text("Settings", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                ),
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                state = scrollState,
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    androidx.compose.material3.OutlinedTextField(
                        query, { query = it }, placeholder = { Text("Search settings") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth().fieldMotion()
                    )
                }
                val groups = listOf(
                    "Transfers" to listOf(
                        HubSetting("Storage", "Folders, free space, completed files", Icons.Default.FolderOpen) { onOpenCategory(SettingsCategories.GENERAL) },
                        HubSetting("Storage dashboard", "Download footprint, unavailable folders, and cleanup", Icons.Default.FolderOpen, onOpenStorageDashboard),
                        HubSetting("Transfer analytics", "Daily and monthly network usage and CSV export", Icons.Default.Speed, onOpenTransferAnalytics),
                        HubSetting("Torrent defaults", "Sequential downloads, seeding, and keep torrent files", Icons.Default.Speed) { onOpenCategory(SettingsCategories.TRANSFER_DEFAULTS) },
                        HubSetting("Bandwidth & queue", "Speed caps, scheduled limits, priorities, seeding", Icons.Default.Speed) { onOpenCategory(SettingsCategories.BANDWIDTH) },
                        HubSetting("Power & active hours", "Wi-Fi, data, charging, wake locks", Icons.Default.Speed) { onOpenCategory(SettingsCategories.POWER) },
                        HubSetting("Transfer profiles", "Battery saver, travel, overnight seeding", Icons.Default.Speed) { onOpenCategory(SettingsCategories.PROFILES) },
                        HubSetting("Direct downloads", "Optional HTTP and HTTPS download queue", Icons.Default.FolderOpen) { onOpenCategory(SettingsCategories.DIRECT) }
                    ),
                    "Connections" to listOf(
                        HubSetting("Network & privacy", "VPN kill switch, interfaces, DHT, peer discovery", Icons.Default.Security) { onOpenCategory(SettingsCategories.NETWORK) },
                        HubSetting("Default trackers", "Open trackers and automatic tracker injection", Icons.Default.Security) { onOpenCategory(SettingsCategories.TRACKER_DEFAULTS) },
                        HubSetting("Proxy", "SOCKS, HTTP, authentication", Icons.Default.Security) { onOpenCategory(SettingsCategories.PROXY) },
                        HubSetting("Peer filtering", "IP filter and banned peers", Icons.Default.Security) { onOpenCategory(SettingsCategories.IP_FILTER) },
                        HubSetting("Diagnostics", "Port, external IP, VPN, proxy testing", Icons.Default.Build) { onOpenCategory(SettingsCategories.DIAGNOSTICS) },
                        HubSetting("Desktop handoff", "Pair a desktop or NAS and follow transfers", Icons.Default.Build) { onOpenDesktop() }
                    ),
                    "Personalization" to listOf(
                        HubSetting("Living Theme", "Scene, palette, wallpaper, motion and card artwork", Icons.Default.Palette) { onOpenCategory(SettingsCategories.LIVING_THEME) },
                        HubSetting("Appearance", "Theme, dynamic color, compact torrent cards", Icons.Default.Palette) { onOpenCategory(SettingsCategories.APPEARANCE) },
                        HubSetting("Media & playback", "TMDB API key, posters, More Info, episodes, OpenSubtitles, SubDL, online subtitles", Icons.Default.Palette) { onOpenCategory(SettingsCategories.MEDIA) },
                        HubSetting("Navigation shortcut", "Show or hide Discover and choose an app shortcut", Icons.Default.Palette) { onOpenCategory(SettingsCategories.SHORTCUT) },
                        HubSetting("Notifications", "Completion, errors, service information", Icons.Default.Notifications) { onOpenCategory(SettingsCategories.NOTIFICATIONS) }
                    ),
                    "Organization" to listOf(
                        HubSetting("Categories", "Tags, badges, per-category folders", Icons.Default.Label) { onOpenCategory(SettingsCategories.CATEGORIES) },
                        HubSetting("Watch folder", "Automatically import torrent files", Icons.Default.FolderOpen) { onOpenCategory(SettingsCategories.WATCH_FOLDER) }
                    ),
                    "Support" to listOf(
                        HubSetting("Updates", "GitHub releases and daily reminders", Icons.Default.NewReleases) { onOpenUpdates() },
                        HubSetting("Backup & restore", "Export or import settings and queue data", Icons.Default.Build) { onOpenCategory(SettingsCategories.BACKUP) },
                        HubSetting("Release history", "Changes in each version", Icons.Default.NewReleases) { onOpenChangelog() },
                        HubSetting("App behavior", "Clipboard, boot, exit, engine start stop, reset preferences", Icons.Default.Build) { onOpenCategory(SettingsCategories.APP_BEHAVIOR) },
                        HubSetting("About Droplet", "Version and acknowledgements", Icons.Default.Info) { onOpenCategory(SettingsCategories.ABOUT) }
                    )
                )
                val terms = query.trim().split(Regex("\\s+"))
                var matches = 0
                groups.forEach { (group, entries) ->
                    val visible = entries.filter { entry -> terms.all { (group + " " + entry.title + " " + entry.description).contains(it, ignoreCase = true) } }
                    matches += visible.size
                    if (visible.isNotEmpty()) item(key = group) {
                        Column(Modifier.animateItem(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(group, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 16.dp))
                            OneUiSectionCard { visible.forEachIndexed { index, entry ->
                                if (index > 0) OneUiDivider()
                                OneUiNavRow(entry.icon, MaterialTheme.colorScheme.primary, entry.title, entry.description, onClick = entry.open)
                            } }
                        }
                    }
                }
                if (matches == 0) item { Text("No settings found", modifier = Modifier.padding(16.dp)) }
                item {
                    FloatingNavFooterSpacer()
                }
            }
        }
    }
}

@Composable
fun OneUiSectionCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val base = MaterialTheme.colorScheme.surfaceContainerLowest
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = livingSurfaceColor(base),
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(Modifier.fillMaxWidth().livingSurfaceArt(LivingRole.PANEL, base, windowArtwork = true), content = content)
    }
}

@Composable
fun OneUiDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 66.dp, end = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    )
}

@Composable
fun OneUiNavRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    summary: String? = null,
    onClick: () -> Unit,
    testTag: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .motionClick(onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            color = iconTint.copy(alpha = 0.14f),
            shape = CircleShape,
            modifier = Modifier.size(36.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
            }
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!summary.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = summary,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun OneUiSwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChangelogScreen(onBack: () -> Unit) {
    val releases = AppIdentity.releaseHistory
    val current = releases.filter { it.isCurrent }
    val older = releases.filter { !it.isCurrent }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Release History", fontWeight = FontWeight.SemiBold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("changelog_back_btn")) {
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
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                current.forEachIndexed { idx, entry ->
                    TimelineReleaseRow(
                        entry = entry,
                        isLast = older.isEmpty() && idx == current.lastIndex,
                        initiallyExpanded = true
                    )
                }
                if (older.isNotEmpty()) {
                    Text(
                        text = "Earlier releases",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 36.dp, top = 12.dp, bottom = 8.dp)
                    )
                    older.forEachIndexed { idx, entry ->
                        TimelineReleaseRow(
                            entry = entry,
                            isLast = idx == older.lastIndex,
                            initiallyExpanded = false
                        )
                    }
                }
                FloatingNavFooterSpacer()
            }
        }
    }
}

@Composable
private fun TimelineReleaseRow(
    entry: ReleaseEntry,
    isLast: Boolean,
    initiallyExpanded: Boolean
) {
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    val lineColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    val nodeColor = if (entry.isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
    ) {
        // Left continuous timeline rail + node
        Box(
            modifier = Modifier
                .width(28.dp)
                .fillMaxHeight(),
            contentAlignment = Alignment.TopCenter
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val centerX = size.width / 2f
                val nodeCenterY = 24.dp.toPx()
                if (!isLast) {
                    drawLine(
                        color = lineColor,
                        start = Offset(centerX, nodeCenterY),
                        end = Offset(centerX, size.height),
                        strokeWidth = 2.dp.toPx()
                    )
                }
                drawCircle(
                    color = nodeColor,
                    radius = if (entry.isCurrent) 8.dp.toPx() else 5.dp.toPx(),
                    center = Offset(centerX, nodeCenterY)
                )
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        Card(
            modifier = Modifier
                .weight(1f)
                .padding(bottom = 14.dp),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expanded = !expanded },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "v${entry.versionName} — ${entry.codename}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            if (entry.isCurrent) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = CircleShape
                                ) {
                                    Text(
                                        text = "Installed",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        val totalItems = entry.categories.sumOf { it.items.size }
                        Text(
                            text = "${entry.releaseDate} • $totalItems changes",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (expanded) "Collapse" else "Expand"
                    )
                }

                AnimatedVisibility(
                    visible = expanded,
                    enter = fadeIn(tween(160)) + expandVertically(tween(200)),
                    exit = fadeOut(tween(130)) + shrinkVertically(tween(170))
                ) {
                    Column(
                        modifier = Modifier.padding(top = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        entry.categories.forEach { category ->
                            ReleaseCategoryPanel(category)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReleaseCategoryPanel(category: ReleaseCategory) {
    var showAll by remember { mutableStateOf(false) }
    val semantic = DropletThemeTokens.semantic
    val (accentText, accentBg, icon) = when (category.type) {
        ReleaseCategoryType.NEW -> Triple(semantic.downloadingOnContainer, semantic.downloading, Icons.Default.Star)
        ReleaseCategoryType.IMPROVED -> Triple(semantic.seedingOnContainer, semantic.seeding, Icons.Default.Speed)
        ReleaseCategoryType.FIXED -> Triple(semantic.checkingOnContainer, semantic.checking, Icons.Default.Build)
        ReleaseCategoryType.SECURITY -> Triple(MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.tertiary, Icons.Default.Security)
    }
    val visibleItems = if (showAll || category.items.size <= 5) {
        category.items
    } else {
        category.items.take(5)
    }

    Surface(
        color = accentBg.copy(alpha = 0.10f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = accentText, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "${category.type.title} (${category.items.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = accentText
                )
            }
            visibleItems.forEach { line ->
                Row(verticalAlignment = Alignment.Top) {
                    Surface(
                        color = accentText,
                        shape = CircleShape,
                        modifier = Modifier
                            .padding(top = 6.dp, end = 8.dp)
                            .size(6.dp)
                    ) {}
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            if (category.items.size > 5 && !showAll) {
                TextButton(
                    onClick = { showAll = true },
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                ) {
                    Text("Show all (${category.items.size})")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutDropletScreen(
    onBack: () -> Unit,
    onOpenChangelog: () -> Unit
) {
    val semantic = DropletThemeTokens.semantic
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("About Droplet", fontWeight = FontWeight.SemiBold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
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
                    .widthIn(max = 680.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OneUiSectionCard {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Verified, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(AppIdentity.APP_NAME, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        }
                        Text("Version ${AppIdentity.VERSION_NAME} (${AppIdentity.VERSION_CODE}) — ${AppIdentity.VERSION_CODENAME}")
                        Text("Created by ${AppIdentity.CREATOR_NAME}", fontWeight = FontWeight.Medium)
                        Text("Initial Release: ${AppIdentity.CREATION_DATE}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Package ID: ${AppIdentity.PACKAGE_NAME}", style = MonoTelemetryStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                OneUiSectionCard {
                    OneUiNavRow(
                        icon = Icons.Default.NewReleases,
                        iconTint = semantic.downloadingOnContainer,
                        title = "Complete Release History",
                        subtitle = "Inspect chronological changelog from v1.0.0",
                        onClick = onOpenChangelog
                    )
                }

                OneUiSectionCard {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Open-Source Acknowledgements", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "• LibreTorrent (Yaroslav Pronin) — GPL-3.0 architecture & feature inspiration",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "• libtorrent4j (Alden Torres) — MIT-licensed Java/Android wrapper for Rasterbar libtorrent (BSD-3-Clause)",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "• This product uses the TMDB API but is not endorsed or certified by TMDB.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "• Android Jetpack (Compose, Room, DataStore, Navigation), Coil & OkHttp — Apache License 2.0",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "• Plus Jakarta Sans & JetBrains Mono — SIL Open Font License",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                FloatingNavFooterSpacer()
            }
        }
    }
}

private data class HubSetting(val title: String, val description: String, val icon: ImageVector, val open: () -> Unit)
