package com.eclipsevault.droplet.ui.components

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eclipsevault.droplet.core.torrent.TorrentFileItem

@Composable
internal fun MusicPlaylistDialog(
    tracks: List<TorrentFileItem>,
    active: Int?,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit
) {
    AlertDialog(
        title = { Text("Music playlist") },
        onDismissRequest = onDismiss,
        text = {
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                items(tracks, key = { it.index }) { track ->
                    TextButton(onClick = { onSelect(track.index) }, modifier = Modifier.fillMaxWidth()) {
                        val prefix = if (active == track.index) "Playing · " else ""
                        Text(prefix + track.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
