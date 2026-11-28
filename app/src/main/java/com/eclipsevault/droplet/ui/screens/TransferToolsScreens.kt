package com.eclipsevault.droplet.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eclipsevault.droplet.DropletApplication
import com.eclipsevault.droplet.core.Formatters
import com.eclipsevault.droplet.core.storage.StorageCleanupFile
import com.eclipsevault.droplet.core.storage.StorageReport
import com.eclipsevault.droplet.core.torrent.TransferNetwork
import com.eclipsevault.droplet.core.torrent.analyticsDay
import com.eclipsevault.droplet.core.torrent.transferUsageCsv
import com.eclipsevault.droplet.ui.theme.livingScreenColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TransferTool(title: String, onBack: () -> Unit, content: LazyListScope.() -> Unit) {
    Scaffold(containerColor = livingScreenColor(), contentColor = MaterialTheme.colorScheme.onBackground, topBar = {
        TopAppBar(title = { Text(title, fontWeight = FontWeight.Bold) }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
        })
    }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(Modifier.widthIn(max = 760.dp).fillMaxSize(),
                contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
        }
    }
}

@Composable
internal fun StorageDashboardScreen(app: DropletApplication, onBack: () -> Unit) {
    var revision by remember { mutableIntStateOf(0) }
    var report by remember { mutableStateOf<StorageReport?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<List<StorageCleanupFile>?>(null) }
    var selectedPaths by remember { mutableStateOf(emptySet<String>()) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(revision) {
        busy = true
        try {
            report = app.torrentEngine.storageReport()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            message = "Could not scan Droplet storage."
        } finally {
            busy = false
        }
    }
    TransferTool("Storage dashboard", onBack) {
        item {
            OneUiSectionCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Torrent files", style = MaterialTheme.typography.titleLarge)
                    val transfers = report?.transfers.orEmpty()
                    Text("Completed ${Formatters.formatBytes(transfers.filter { it.completed }.sumOf { it.bytes })}")
                    Text("In progress or stopped ${Formatters.formatBytes(transfers.filterNot { it.completed }.sumOf { it.bytes })}")
                    Text("${transfers.count { it.missing }} unavailable · ${transfers.count { it.estimated }} estimated",
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Includes files at Droplet’s local save paths. Shared files may appear under more than one torrent.",
                        style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = { message = null; revision++ }, enabled = !busy) { Text("Refresh") }
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    message?.let { Text(it) }
                }
            }
        }
        item {
            OneUiSectionCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Clean up", style = MaterialTheme.typography.titleMedium)
                    val removable = report?.removable.orEmpty()
                    Text("${Formatters.formatBytes(removable.sumOf { it.bytes })} of cached Discover metadata and unused torrent state.")
                    Button(onClick = {
                        preview = removable
                        selectedPaths = removable.mapTo(mutableSetOf()) { it.path }
                    }, enabled = !busy && removable.isNotEmpty()) {
                        Text("Review ${removable.size} files")
                    }
                }
            }
        }
        items(report?.transfers.orEmpty().groupBy { it.folder }.entries.toList(), key = { it.key }) { (folder, transfers) ->
            OneUiSectionCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(folder.ifBlank { "No folder assigned" }, style = MaterialTheme.typography.titleMedium)
                    report?.freeByFolder?.get(folder)?.takeIf { it >= 0L }?.let {
                        Text("${Formatters.formatBytes(it)} free on this volume", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    transfers.forEach { transfer ->
                        val status = when {
                            transfer.missing -> "Unavailable"
                            transfer.estimated -> "Estimated ${Formatters.formatBytes(transfer.bytes)}"
                            else -> Formatters.formatBytes(transfer.bytes)
                        }
                        Text("${transfer.title} · $status" + if (transfer.exported) " · Exported copy" else "")
                    }
                }
            }
        }
    }
    preview?.let { selection ->
        AlertDialog(onDismissRequest = { preview = null }, title = { Text("Remove cached files?") },
            text = {
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    item { Text("Choose the cached files to remove.") }
                    items(selection, key = { it.path }) { file ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = file.path in selectedPaths, onCheckedChange = { checked ->
                                selectedPaths = if (checked) selectedPaths + file.path else selectedPaths - file.path
                            })
                            Text("${file.location} · ${Formatters.formatBytes(file.bytes)}\n${File(file.path).name}",
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }, confirmButton = {
                TextButton(enabled = selectedPaths.isNotEmpty(), onClick = {
                    val confirmed = selection.filter { it.path in selectedPaths }
                    preview = null
                    busy = true
                    scope.launch {
                        try {
                            val result = app.torrentEngine.cleanStorage(confirmed)
                            message = "Removed ${result.removed} files · ${Formatters.formatBytes(result.bytes)} freed" +
                                if (result.skipped > 0) " · ${result.skipped} skipped" else ""
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            message = "Could not finish cleanup. Refresh to see which files remain."
                        } finally {
                            busy = false
                            revision++
                        }
                    }
                }) { Text("Remove ${selectedPaths.size}") }
            }, dismissButton = { TextButton(onClick = { preview = null }) { Text("Cancel") } })
    }
}

@Composable
internal fun TransferAnalyticsScreen(app: DropletApplication, onBack: () -> Unit) {
    val usage by app.transferAnalytics.usage.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var month by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) scope.launch {
            val csv = transferUsageCsv(usage)
            message = withContext(Dispatchers.IO) {
                runCatching {
                    requireNotNull(context.contentResolver.openOutputStream(uri)) { "Destination unavailable" }
                        .bufferedWriter().use { it.write(csv) }
                    "Transfer history exported."
                }.getOrElse { "Could not export transfer history." }
            }
        }
    }
    val today = analyticsDay()
    val sevenDaysAgo = Calendar.getInstance().apply { add(Calendar.DATE, -6) }.timeInMillis.let(::analyticsDay)
    val range = usage.filter { if (month) it.day.startsWith(today.take(7)) else it.day in sevenDaysAgo..today }
    TransferTool("Transfer analytics", onBack) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !month, onClick = { month = false }, label = { Text("Last 7 days") })
                FilterChip(selected = month, onClick = { month = true }, label = { Text("This month") })
            }
        }
        item {
            AnimatedContent(month, label = "usage_period") { monthly ->
                val window = usage.filter { if (monthly) it.day.startsWith(today.take(7)) else it.day in sevenDaysAgo..today }
                OneUiSectionCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("BitTorrent traffic", style = MaterialTheme.typography.titleLarge)
                        Text("Downloaded ${Formatters.formatBytes(window.sumOf { it.downloaded })}")
                        Text("Uploaded ${Formatters.formatBytes(window.sumOf { it.uploaded })}")
                        TransferNetwork.entries.forEach { network ->
                            val matching = window.filter { it.network == network }
                            Text("${network.label} · ${Formatters.formatBytes(matching.sumOf { it.downloaded + it.uploaded })}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text("Totals start with this release. VPN traffic appears under Other / VPN.", style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(onClick = { export.launch("droplet-transfer-history.csv") }, enabled = usage.isNotEmpty()) {
                            Text("Export CSV")
                        }
                        message?.let { Text(it) }
                    }
                }
            }
        }
        val days = range.groupBy { it.day }.toSortedMap(compareByDescending { it }).entries.toList()
        val peak = days.maxOfOrNull { day -> day.value.sumOf { it.downloaded + it.uploaded } }?.coerceAtLeast(1) ?: 1
        items(days, key = { it.key }) { (day, entries) ->
            OneUiSectionCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(day, style = MaterialTheme.typography.titleMedium)
                    val down = entries.sumOf { it.downloaded }
                    val up = entries.sumOf { it.uploaded }
                    Text("↓ ${Formatters.formatBytes(down)}   ↑ ${Formatters.formatBytes(up)}")
                    LinearProgressIndicator(progress = { (down + up).toFloat() / peak }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}
