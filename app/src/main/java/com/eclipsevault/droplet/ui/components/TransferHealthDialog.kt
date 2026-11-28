package com.eclipsevault.droplet.ui.components

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.eclipsevault.droplet.core.Formatters
import com.eclipsevault.droplet.core.storage.StorageUtils
import com.eclipsevault.droplet.core.torrent.TorrentDetailsUi
import com.eclipsevault.droplet.core.torrent.TorrentState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun TransferHealthDialog(
    details: TorrentDetailsUi,
    pauseReason: String?,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onRelink: () -> Unit,
    onReannounce: () -> Unit
) {
    val context = LocalContext.current
    val torrent = details.summary
    val path = torrent.savePath
    val storage by produceState<Pair<Boolean, Long>?>(null, path) {
        value = withContext(Dispatchers.IO) {
            if (path.isBlank()) null
            else (File(path).isDirectory && File(path).canWrite()) to StorageUtils.getStorageFreeSpaceBytes(path)
        }
    }
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    val online = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    val working = details.trackers.count { it.isWorking }
    val finding = when {
        pauseReason != null && torrent.downloadSpeedBytes == 0L -> Triple(pauseReason, "Review the current transfer rule or wait for the condition to clear.", "Close")
        !online -> Triple("Device is offline", "Reconnect to a network and then retry the transfer.", "Retry")
        storage?.first == false -> Triple("Storage folder unavailable", "Reconnect its drive or relink the folder containing this torrent's files.", "Relink files")
        storage?.second == 0L -> Triple("Storage is full", "Free space in the current folder or choose another destination.", "Relink files")
        torrent.errorMessage != null -> Triple("Torrent reported an error", torrent.errorMessage, "Retry")
        torrent.state == TorrentState.PAUSED -> Triple("This torrent is paused", "Resume it when you're ready to transfer.", "Retry")
        torrent.state == TorrentState.QUEUED -> Triple("Waiting for a queue slot", "Other torrents are using the available transfer slots.", "Close")
        torrent.state == TorrentState.METADATA -> Triple(
            "Waiting for torrent metadata", "Droplet needs a peer that can provide the file list. Ask trackers for fresh peers or try a .torrent file for the same release.", "Reannounce"
        )
        details.trackers.isNotEmpty() && working == 0 && torrent.downloadSpeedBytes == 0L && torrent.progress < 1f ->
            Triple("No trackers are responding", "Check the Trackers tab for errors or ask the configured trackers again. Peer discovery can also find peers for public torrents.", "Reannounce")
        torrent.progress < 1f && torrent.downloadSpeedBytes == 0L && torrent.connectedSeeds == 0 && torrent.totalSeeds == 0 ->
            Triple("No seeders reported", "The swarm may be missing a complete copy. Ask for more peers or look for another release.", "Reannounce")
        torrent.connectedPeers == 0 && torrent.connectedSeeds == 0 && torrent.progress < 1f ->
            Triple("No connected peers", "Ask the trackers for peers again. The torrent may need an online seeder.", "Reannounce")
        torrent.progress < 1f && torrent.downloadSpeedBytes == 0L && details.availability < 1f ->
            Triple("Some pieces may be unavailable", "Keep the torrent queued until a peer with the missing pieces returns.", "Reannounce")
        else -> Triple("No immediate blocker found", "The connection and selected storage are available.", "Close")
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Transfer health") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                androidx.compose.animation.AnimatedContent(finding.first to finding.second, label = "transfer_health") { (title, description) ->
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(title, style = MaterialTheme.typography.titleMedium)
                        Text(description)
                    }
                }
                Text(
                    "Connected peers ${torrent.connectedPeers} · Seeds ${torrent.connectedSeeds}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text("Trackers responding $working of ${details.trackers.size}")
                if (details.totalPieces > 0) {
                    Text("Verified pieces ${details.completedPieces} of ${details.totalPieces}")
                }
                storage?.second?.takeIf { it >= 0L }?.let { Text("Free space ${Formatters.formatBytes(it)}") }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                when (finding.third) {
                    "Retry" -> onRetry()
                    "Relink files" -> onRelink()
                    "Reannounce" -> onReannounce()
                }
            }) { Text(finding.third) }
        },
        dismissButton = {
            if (finding.third != "Close") TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
