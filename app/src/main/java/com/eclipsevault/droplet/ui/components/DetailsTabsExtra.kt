package com.eclipsevault.droplet.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.KeyboardDoubleArrowDown
import androidx.compose.material.icons.filled.KeyboardDoubleArrowUp
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eclipsevault.droplet.core.Formatters
import com.eclipsevault.droplet.core.torrent.FilePriorityLevel
import com.eclipsevault.droplet.core.torrent.TorrentFileItem
import com.eclipsevault.droplet.data.db.CategoryEntity

val PUBLIC_OPEN_TRACKERS_PRESET = listOf(
    "udp://tracker.opentrackr.org:1337/announce",
    "udp://open.stealth.si:80/announce",
    "udp://tracker.torrent.eu.org:451/announce",
    "udp://exodus.desync.com:6969/announce",
    "https://tracker.tamersunion.org:443/announce"
)

@Composable
fun TorrentAdvancedControlsCard(
    queuePosition: Int,
    forceStart: Boolean,
    superSeeding: Boolean,
    category: String,
    hasMagnetUri: Boolean,
    onToggleForceStart: (Boolean) -> Unit,
    onToggleSuperSeeding: (Boolean) -> Unit,
    onOpenCategoryPicker: () -> Unit,
    onOpenMoveStorage: () -> Unit,
    onOpenSeedLimits: () -> Unit,
    onOpenQrShare: () -> Unit,
    onQueueTop: () -> Unit,
    onQueueUp: () -> Unit,
    onQueueDown: () -> Unit,
    onQueueBottom: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Queue & Controls", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                if (queuePosition >= 0) {
                    Text(
                        text = "Queue #${queuePosition + 1}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = forceStart,
                    onClick = { onToggleForceStart(!forceStart) },
                    label = { Text("Force Start") },
                    leadingIcon = { Icon(Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("detail_force_start_chip")
                )
                FilterChip(
                    selected = superSeeding,
                    onClick = { onToggleSuperSeeding(!superSeeding) },
                    label = { Text("Super-Seed") },
                    leadingIcon = { Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("detail_super_seed_chip")
                )
                AssistChip(
                    onClick = onOpenCategoryPicker,
                    label = { Text(if (category.isBlank()) "Set Category" else category) },
                    leadingIcon = { Icon(Icons.Default.Label, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("detail_category_chip")
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(onClick = onOpenMoveStorage, modifier = Modifier.testTag("detail_move_storage_btn")) {
                    Icon(Icons.Default.DriveFileMove, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Move Folder")
                }
                OutlinedButton(onClick = onOpenSeedLimits, modifier = Modifier.testTag("detail_seed_limits_btn")) {
                    Icon(Icons.Default.Speed, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Seed Caps")
                }
                if (hasMagnetUri) {
                    OutlinedButton(onClick = onOpenQrShare, modifier = Modifier.testTag("detail_show_qr_btn")) {
                        Icon(Icons.Default.QrCode2, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("QR")
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Queue order",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(onClick = onQueueTop, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Icon(Icons.Default.KeyboardDoubleArrowUp, contentDescription = "Move to top")
                    }
                    IconButton(onClick = onQueueUp, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Move up")
                    }
                    IconButton(onClick = onQueueDown, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Move down")
                    }
                    IconButton(onClick = onQueueBottom, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Icon(Icons.Default.KeyboardDoubleArrowDown, contentDescription = "Move to bottom")
                    }
                }
            }
        }
    }
}

@Composable
fun TorrentFilesToolbar(
    query: String,
    treeMode: Boolean,
    onQueryChange: (String) -> Unit,
    onToggleTreeMode: (Boolean) -> Unit,
    onSelectAllHigh: () -> Unit,
    onSkipAll: () -> Unit,
    onSelectVideosOnly: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = { Text("Filter files by name or path...") },
            singleLine = true,
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear filter")
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().testTag("detail_files_search_field")
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = treeMode,
                onClick = { onToggleTreeMode(!treeMode) },
                label = { Text(if (treeMode) "Folder Tree" else "Flat List") },
                leadingIcon = {
                    Icon(
                        if (treeMode) Icons.Default.AccountTree else Icons.AutoMirrored.Filled.FormatListBulleted,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                modifier = Modifier.testTag("detail_files_tree_toggle")
            )
            AssistChip(onClick = onSelectAllHigh, label = { Text("All Normal") })
            AssistChip(onClick = onSkipAll, label = { Text("Skip All") })
            AssistChip(onClick = onSelectVideosOnly, label = { Text("Videos Only") })
        }
    }
}

@Composable
fun FolderGroupHeader(
    folderPath: String,
    fileCount: Int,
    totalBytes: Long,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onSetFolderPriority: (FilePriorityLevel) -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggleExpand)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Folder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = folderPath.ifBlank { "Root" },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$fileCount files • ${Formatters.formatBytes(totalBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = { onSetFolderPriority(FilePriorityLevel.IGNORE) }) {
                Text("Skip")
            }
            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = if (expanded) "Collapse folder" else "Expand folder"
            )
        }
    }
}

@Composable
fun FileExtraActionsRow(
    canStream: Boolean,
    onStream: () -> Unit,
    onRename: () -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (canStream) {
            IconButton(
                onClick = onStream,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("stream_file_btn")
            ) {
                Icon(
                    Icons.Default.PlayCircle,
                    contentDescription = "Stream file",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
        IconButton(
            onClick = onRename,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("rename_file_btn")
        ) {
            Icon(Icons.Default.Edit, contentDescription = "Rename file")
        }
    }
}

@Composable
fun RenameTorrentFileDialog(
    file: TorrentFileItem,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var pathValue by remember(file) { mutableStateOf(file.path.ifBlank { file.name }) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename File") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Relative path inside torrent folder:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = pathValue,
                    onValueChange = { pathValue = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(pathValue.trim()) },
                enabled = pathValue.isNotBlank()
            ) { Text("Rename") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun MoveStorageDialog(
    currentPath: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    relink: Boolean = false
) {
    var path by remember(currentPath) { mutableStateOf(currentPath) }
    var showFolderPicker by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (relink) "Relink existing files" else "Move torrent storage") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (relink) "Select the parent folder of your existing torrent files. Droplet will verify the pieces there."
                    else "Droplet will move downloaded files to the selected folder.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = path,
                    onValueChange = { path = it },
                    label = { Text("Destination folder path") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = { showFolderPicker = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Browse Folders")
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(path.trim()) }, enabled = path.isNotBlank()) {
                Text(if (relink) "Relink and verify" else "Move")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )

    if (showFolderPicker) {
        FolderPickerDialog(
            initialPath = path,
            onSelectPosixPath = { chosen ->
                path = chosen
                showFolderPicker = false
            },
            onDismiss = { showFolderPicker = false }
        )
    }
}

@Composable
fun CategoryPickerDialog(
    categories: List<CategoryEntity>,
    currentCategory: String,
    onSelectCategory: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var customInput by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select Category") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(
                    onClick = { onSelectCategory("") },
                    label = { Text(if (currentCategory.isBlank()) "None (selected)" else "None") },
                    modifier = Modifier.fillMaxWidth()
                )
                categories.forEach { cat ->
                    val selected = cat.name.equals(currentCategory, ignoreCase = true)
                    Surface(
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectCategory(cat.name) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Label, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = cat.name,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                            if (cat.savePath.isNotBlank()) {
                                Text(
                                    text = cat.savePath.substringAfterLast('/'),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                if (categories.isEmpty()) {
                    Text(
                        text = "Tip: Create reusable categories with custom download folders in Settings -> Categories.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedTextField(
                    value = customInput,
                    onValueChange = { customInput = it },
                    label = { Text("Or enter category tag") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            if (customInput.isNotBlank()) {
                Button(onClick = { onSelectCategory(customInput.trim()) }) { Text("Apply Tag") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun PerTorrentSeedLimitsDialog(
    onApply: (Float, Int) -> Unit,
    onDismiss: () -> Unit
) {
    var ratioText by remember { mutableStateOf("") }
    var timeText by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Per-Torrent Seed Caps") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Leave blank to follow the global defaults configured in Settings -> Bandwidth.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = ratioText,
                    onValueChange = { ratioText = it },
                    label = { Text("Share ratio cap (e.g. 2.0)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = timeText,
                    onValueChange = { timeText = it },
                    label = { Text("Seed duration cap in minutes (e.g. 120)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val ratio = ratioText.toFloatOrNull()?.coerceAtLeast(0f) ?: -1f
                    val mins = timeText.toIntOrNull()?.coerceAtLeast(0) ?: -1
                    onApply(ratio, mins)
                }
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    onApply(-1f, -1)
                }
            ) { Text("Use Global") }
        }
    )
}

@Composable
fun ConnectPeerDialog(
    onConnect: (ip: String, port: Int) -> Unit,
    onDismiss: () -> Unit
) {
    var ip by remember { mutableStateOf("") }
    var portText by remember { mutableStateOf("6881") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Connect to Peer") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = ip,
                    onValueChange = { ip = it },
                    label = { Text("Peer IPv4 / IPv6 address") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = portText,
                    onValueChange = { portText = it },
                    label = { Text("Port (1-65535)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConnect(ip.trim(), portText.toIntOrNull()?.coerceIn(1, 65535) ?: 6881)
                },
                enabled = ip.isNotBlank()
            ) { Text("Connect") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
