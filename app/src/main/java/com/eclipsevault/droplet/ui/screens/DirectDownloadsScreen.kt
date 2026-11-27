package com.eclipsevault.droplet.ui.screens

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.webkit.URLUtil
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import com.eclipsevault.droplet.core.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private data class DirectDownload(
    val id: Long,
    val title: String,
    val source: String,
    val status: Int,
    val bytes: Long,
    val total: Long
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DirectDownloadsScreen(allowed: Boolean, wifiOnly: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    val manager = context.getSystemService<DownloadManager>() ?: return
    val scope = rememberCoroutineScope()
    var link by rememberSaveable { mutableStateOf("") }
    var rows by remember { mutableStateOf(emptyList<DirectDownload>()) }
    var message by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var remove by remember { mutableStateOf<DirectDownload?>(null) }
    var adding by remember { mutableStateOf(false) }

    LaunchedEffect(manager, refresh) {
        while (true) {
            val queried = withContext(Dispatchers.IO) { runCatching { manager.readQueue() } }
            queried.onSuccess { rows = it }.onFailure { message = "Could not read Android’s download queue." }
            delay(1_000)
        }
    }

    fun enqueue(source: String) {
        if (!allowed || adding) return
        adding = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { manager.enqueueLink(context, source, wifiOnly) } }
            result.onSuccess { link = ""; message = null; refresh++ }
                .onFailure { message = it.message ?: "Android could not queue the download." }
            adding = false
        }
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Direct downloads") }, navigationIcon = {
            TextButton(onClick = onBack) { Text("Back") }
        })
    }) { insets ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(insets).imePadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!allowed) Text("New direct downloads are unavailable with app-specific VPN binding or proxy rules enabled.")
                    OutlinedTextField(link, { link = it }, modifier = Modifier.fillMaxWidth(),
                        label = { Text("HTTP or HTTPS link") }, singleLine = true, enabled = allowed)
                    Button(enabled = allowed && !adding && link.isNotBlank(), onClick = { enqueue(link) }) { Text("Add download") }
                    message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (rows.isEmpty()) Text("No direct downloads yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(rows, key = { it.id }) { row ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(row.title, style = MaterialTheme.typography.titleMedium)
                        val statusLabel = when (row.status) {
                            DownloadManager.STATUS_RUNNING -> "Downloading"
                            DownloadManager.STATUS_PAUSED -> "Waiting for network or retry"
                            DownloadManager.STATUS_SUCCESSFUL -> "Complete"
                            DownloadManager.STATUS_FAILED -> "Failed"
                            else -> "Queued"
                        }
                        Text(statusLabel + " · " + Formatters.formatBytes(row.bytes), style = MaterialTheme.typography.bodySmall)
                        if (row.total > 0 && row.status == DownloadManager.STATUS_RUNNING) {
                            LinearProgressIndicator(progress = { (row.bytes.toDouble() / row.total).toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                        }
                        Row {
                            if (row.status == DownloadManager.STATUS_SUCCESSFUL) TextButton(onClick = {
                                val uri = manager.getUriForDownloadedFile(row.id)
                                val mime = manager.getMimeTypeForDownloadedFile(row.id)
                                if (uri != null) runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)
                                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                                }.onFailure { message = "No app can open this file." }
                                else message = "Android could not locate this file."
                            }) { Text("Open") }
                            if (row.status == DownloadManager.STATUS_FAILED) {
                                TextButton(enabled = allowed && !adding, onClick = { enqueue(row.source) }) { Text("Retry") }
                            }
                            TextButton(onClick = { remove = row }) { Text(if (row.status == DownloadManager.STATUS_SUCCESSFUL) "Delete" else "Remove") }
                        }
                    }
                }
            }
        }
    }

    remove?.let { row ->
        AlertDialog(
            onDismissRequest = { remove = null },
            title = { Text("Remove download?") },
            text = { Text("This cancels the transfer and deletes any file Android saved for it.") },
            dismissButton = { TextButton(onClick = { remove = null }) { Text("Keep") } },
            confirmButton = {
                TextButton(onClick = {
                    remove = null
                    scope.launch {
                        withContext(Dispatchers.IO) { runCatching { manager.remove(row.id) } }.onFailure {
                            message = "Android could not remove the download."
                        }
                        refresh++
                    }
                }) { Text("Remove") }
            }
        )
    }
}

private fun DownloadManager.enqueueLink(context: Context, source: String, wifiOnly: Boolean): Long {
    val url = source.trim().toHttpUrlOrNull() ?: error("Enter a valid HTTP or HTTPS link.")
    require(url.username.isEmpty() && url.password.isEmpty()) { "Links containing a username or password are unsupported." }
    val name = URLUtil.guessFileName(url.toString(), null, null)
        .replace(Regex("[^a-zA-Z0-9._() -]"), "_").trim('.').take(140).ifBlank { "download" }
    val destination = "Droplet/" + System.currentTimeMillis() + "-" + name
    val request = DownloadManager.Request(Uri.parse(url.toString()))
        .setTitle(name)
        .setAllowedOverMetered(!wifiOnly)
        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
    if (Build.VERSION.SDK_INT >= 29) request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, destination)
    else request.setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, destination)
    return enqueue(request)
}

private fun DownloadManager.readQueue(): List<DirectDownload> =
    query(DownloadManager.Query())?.use { cursor ->
        val id = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)
        val title = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE)
        val source = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_URI)
        val status = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
        val bytes = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
        val total = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
        buildList {
            while (cursor.moveToNext()) add(DirectDownload(cursor.getLong(id), cursor.getString(title).orEmpty(),
                cursor.getString(source).orEmpty(), cursor.getInt(status), cursor.getLong(bytes), cursor.getLong(total)))
        }
    }.orEmpty()
