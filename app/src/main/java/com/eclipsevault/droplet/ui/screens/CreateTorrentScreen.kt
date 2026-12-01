package com.eclipsevault.droplet.ui.screens

import com.eclipsevault.droplet.ui.theme.livingScreenColor
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.eclipsevault.droplet.core.storage.StorageUtils
import com.eclipsevault.droplet.ui.components.DropletAnimatedProgressBar
import com.eclipsevault.droplet.ui.components.FloatingNavFooterSpacer
import com.eclipsevault.droplet.ui.components.PUBLIC_OPEN_TRACKERS_PRESET
import com.eclipsevault.droplet.ui.components.QrShareDialog
import com.eclipsevault.droplet.ui.theme.DropletThemeTokens
import java.io.File

private val PIECE_SIZES = listOf(
    0 to "Auto",
    16 * 1024 to "16 KiB",
    64 * 1024 to "64 KiB",
    256 * 1024 to "256 KiB",
    1024 * 1024 to "1 MiB",
    4 * 1024 * 1024 to "4 MiB",
    16 * 1024 * 1024 to "16 MiB"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateTorrentScreen(
    isCreating: Boolean,
    createdTorrentFile: File?,
    createdTorrentMagnet: String? = null,
    onCreateTorrent: (
        sourceUri: Uri,
        trackersText: String,
        webSeedsText: String,
        comment: String,
        pieceSizeBytes: Int,
        isPrivate: Boolean,
        seedAfterCreate: Boolean
    ) -> Unit,
    onCreateTorrentFromTree: (
        treeUri: Uri,
        trackersText: String,
        webSeedsText: String,
        comment: String,
        pieceSizeBytes: Int,
        isPrivate: Boolean,
        seedAfterCreate: Boolean
    ) -> Unit = { _, _, _, _, _, _, _ -> },
    onExportCreatedFile: (File, Uri) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var pickedFileUri by remember { mutableStateOf<Uri?>(null) }
    var pickedTreeUri by remember { mutableStateOf<Uri?>(null) }
    var trackersText by remember { mutableStateOf("") }
    var webSeedsText by remember { mutableStateOf("") }
    var comment by remember { mutableStateOf("") }
    var pieceSizeBytes by remember { mutableIntStateOf(0) }
    var isPrivate by remember { mutableStateOf(false) }
    var seedImmediately by remember { mutableStateOf(true) }
    var pieceDropdownOpen by remember { mutableStateOf(false) }
    var showQrShare by remember { mutableStateOf(false) }

    val sourcePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pickedFileUri = uri
            pickedTreeUri = null
        }
    }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            pickedTreeUri = uri
            pickedFileUri = null
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/x-bittorrent")
    ) { destUri ->
        val file = createdTorrentFile
        if (destUri != null && file != null) {
            onExportCreatedFile(file, destUri)
        }
    }

    val semantic = DropletThemeTokens.semantic

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = livingScreenColor(),
        topBar = {
            TopAppBar(
                title = { Text("Create Torrent", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = livingScreenColor(),
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("create_back_btn")) {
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
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                OneUiSectionCard {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("1. Source Payload", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { sourcePicker.launch(arrayOf("*/*")) },
                                modifier = Modifier.weight(1f).testTag("pick_source_file_btn")
                            ) {
                                Icon(Icons.Default.AttachFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Select File")
                            }
                            OutlinedButton(
                                onClick = { folderPicker.launch(null) },
                                modifier = Modifier.weight(1f).testTag("pick_source_folder_btn")
                            ) {
                                Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Select Folder")
                            }
                        }
                        val chosenLabel = when {
                            pickedTreeUri != null -> "Folder: ${StorageUtils.getSafTreeDisplayName(context, pickedTreeUri.toString())}"
                            pickedFileUri != null -> "File: ${pickedFileUri?.lastPathSegment ?: "Selected"}"
                            else -> "Choose a single file or an entire folder tree to package"
                        }
                        Text(
                            text = chosenLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (pickedFileUri != null || pickedTreeUri != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                OneUiSectionCard {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("2. Trackers & Web Seeds", style = MaterialTheme.typography.titleMedium)
                        AssistChip(
                            onClick = {
                                val existing = trackersText.lines().map { it.trim() }.filter { it.isNotEmpty() }.toMutableSet()
                                existing.addAll(PUBLIC_OPEN_TRACKERS_PRESET)
                                trackersText = existing.joinToString("\n")
                            },
                            label = { Text("Insert Open Public Trackers") },
                            modifier = Modifier.testTag("create_insert_open_trackers")
                        )
                        OutlinedTextField(
                            value = trackersText,
                            onValueChange = { trackersText = it },
                            label = { Text("Trackers (one URL per line)") },
                            placeholder = { Text("udp://tracker.opentrackr.org:1337/announce") },
                            minLines = 2,
                            maxLines = 5,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = webSeedsText,
                            onValueChange = { webSeedsText = it },
                            label = { Text("Web seeds (HTTP/HTTPS URLs, optional)") },
                            minLines = 1,
                            maxLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                OneUiSectionCard {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("3. Torrent Options", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(
                            value = comment,
                            onValueChange = { comment = it },
                            label = { Text("Comment (optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Piece size", style = MaterialTheme.typography.bodyMedium)
                            Box {
                                OutlinedButton(onClick = { pieceDropdownOpen = true }) {
                                    Text(PIECE_SIZES.firstOrNull { it.first == pieceSizeBytes }?.second ?: "Auto")
                                }
                                DropdownMenu(
                                    expanded = pieceDropdownOpen,
                                    onDismissRequest = { pieceDropdownOpen = false }
                                ) {
                                    PIECE_SIZES.forEach { (bytes, label) ->
                                        DropdownMenuItem(
                                            text = { Text(label) },
                                            onClick = {
                                                pieceSizeBytes = bytes
                                                pieceDropdownOpen = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Private torrent", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "Disable DHT, PeX, and LSD for private trackers",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(checked = isPrivate, onCheckedChange = { isPrivate = it })
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Start seeding immediately", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = seedImmediately, onCheckedChange = { seedImmediately = it })
                        }
                    }
                }

                AnimatedVisibility(
                    visible = isCreating,
                    enter = fadeIn(tween(150)) + expandVertically(tween(170)),
                    exit = fadeOut(tween(120)) + shrinkVertically(tween(150))
                ) {
                    DropletAnimatedProgressBar(
                        progress = 0f,
                        color = MaterialTheme.colorScheme.primary,
                        isActive = true,
                        indeterminate = true,
                        height = 7.dp
                    )
                }

                Button(
                    onClick = {
                        val fileUri = pickedFileUri
                        val treeUri = pickedTreeUri
                        if (treeUri != null) {
                            onCreateTorrentFromTree(
                                treeUri,
                                trackersText,
                                webSeedsText,
                                comment,
                                pieceSizeBytes,
                                isPrivate,
                                seedImmediately
                            )
                        } else if (fileUri != null) {
                            onCreateTorrent(
                                fileUri,
                                trackersText,
                                webSeedsText,
                                comment,
                                pieceSizeBytes,
                                isPrivate,
                                seedImmediately
                            )
                        }
                    },
                    enabled = (pickedFileUri != null || pickedTreeUri != null) && !isCreating,
                    modifier = Modifier.fillMaxWidth().height(52.dp).testTag("create_torrent_submit_btn")
                ) {
                    Icon(Icons.Default.Build, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isCreating) "Hashing pieces..." else "Generate .torrent")
                }

                AnimatedVisibility(
                    visible = createdTorrentFile != null,
                    enter = fadeIn(tween(180)) + expandVertically(tween(200)),
                    exit = fadeOut(tween(130)) + shrinkVertically(tween(160))
                ) {
                    createdTorrentFile?.let { readyFile ->
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = semantic.seeding.copy(alpha = 0.14f)
                            ),
                            border = BorderStroke(1.dp, semantic.seeding.copy(alpha = 0.35f)),
                            shape = MaterialTheme.shapes.large
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = semantic.seedingOnContainer)
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Ready: ${readyFile.name}", style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "Export a copy or share magnet URI",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    OutlinedButton(onClick = { exportLauncher.launch(readyFile.name) }) {
                                        Icon(Icons.Default.SaveAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Save")
                                    }
                                }
                                if (!createdTorrentMagnet.isNullOrBlank()) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = { clipboard.setText(AnnotatedString(createdTorrentMagnet)) },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Copy Magnet")
                                        }
                                        IconButton(onClick = { showQrShare = true }) {
                                            Icon(Icons.Default.QrCode2, contentDescription = "Show Magnet QR")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                FloatingNavFooterSpacer()
            }
        }
    }

    if (showQrShare && !createdTorrentMagnet.isNullOrBlank()) {
        QrShareDialog(
            title = createdTorrentFile?.name ?: "Share Torrent Magnet",
            payload = createdTorrentMagnet,
            onDismiss = { showQrShare = false }
        )
    }
}
