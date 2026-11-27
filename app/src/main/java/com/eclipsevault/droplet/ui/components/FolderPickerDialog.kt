package com.eclipsevault.droplet.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eclipsevault.droplet.core.Formatters
import com.eclipsevault.droplet.core.storage.StorageUtils
import java.io.File

@Composable
fun FolderPickerDialog(
    initialPath: String,
    title: String = "Choose Destination Folder",
    onSelectPosixPath: (String) -> Unit,
    onLaunchSystemSafPicker: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val roots = remember { StorageUtils.listQuickStorageRoots(context) }

    val startingDir = remember(initialPath) {
        val candidate = if (initialPath.isNotBlank() && !initialPath.startsWith("content://")) {
            File(initialPath)
        } else {
            roots.firstOrNull()?.let { File(it.path) } ?: context.filesDir
        }
        if (candidate.exists() && candidate.isDirectory) candidate
        else roots.firstOrNull()?.let { File(it.path) } ?: context.filesDir
    }

    var currentDir by remember { mutableStateOf(startingDir) }
    var refreshTrigger by remember { mutableStateOf(0) }
    var showNewFolderPrompt by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }

    val subdirs = remember(currentDir, refreshTrigger) {
        StorageUtils.listSubdirectories(currentDir)
    }
    val freeBytes = remember(currentDir, refreshTrigger) {
        StorageUtils.getStorageFreeSpaceBytes(currentDir.absolutePath)
    }
    val isWritable = remember(currentDir, refreshTrigger) {
        StorageUtils.isDirectoryPosixWritable(currentDir)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (roots.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        roots.forEach { root ->
                            AssistChip(
                                onClick = { currentDir = File(root.path) },
                                label = { Text(root.label, maxLines = 1) },
                                leadingIcon = {
                                    Icon(Icons.Default.Storage, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                            )
                        }
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val parent = currentDir.parentFile
                            if (parent != null && parent.canRead()) {
                                IconButton(
                                    onClick = { currentDir = parent },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Parent folder")
                                }
                            }
                            Text(
                                text = currentDir.absolutePath,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = {
                                    newFolderName = ""
                                    showNewFolderPrompt = true
                                },
                                modifier = Modifier.size(36.dp).testTag("folder_picker_new_dir_btn")
                            ) {
                                Icon(Icons.Default.CreateNewFolder, contentDescription = "Create subfolder")
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        val spaceText = if (freeBytes >= 0L) {
                            "${Formatters.formatBytes(freeBytes)} free"
                        } else "Space unknown"
                        Text(
                            text = if (isWritable) "$spaceText • Writable" else "$spaceText • Read-only (use SAF or another root)",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isWritable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                        )
                    }
                }

                HorizontalDivider()

                if (subdirs.isEmpty()) {
                    Text(
                        text = "No subfolders in this directory.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                    ) {
                        items(subdirs, key = { it.absolutePath }) { sub ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .clickable { currentDir = sub }
                                    .padding(horizontal = 6.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = sub.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                if (onLaunchSystemSafPicker != null) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onLaunchSystemSafPicker()
                        },
                        modifier = Modifier.fillMaxWidth().testTag("folder_picker_saf_btn")
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Use Android System Picker (SAF / SD Card)")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSelectPosixPath(currentDir.absolutePath) },
                enabled = isWritable,
                modifier = Modifier.testTag("folder_picker_confirm_btn")
            ) {
                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Use This Folder")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )

    if (showNewFolderPrompt) {
        AlertDialog(
            onDismissRequest = { showNewFolderPrompt = false },
            title = { Text("New Folder") },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = { Text("Folder name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val clean = newFolderName.trim().replace('/', '_')
                        if (clean.isNotEmpty()) {
                            val target = File(currentDir, clean)
                            if (target.exists() || target.mkdirs()) {
                                currentDir = target
                                refreshTrigger++
                            }
                        }
                        showNewFolderPrompt = false
                    },
                    enabled = newFolderName.isNotBlank()
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolderPrompt = false }) { Text("Cancel") }
            }
        )
    }
}
