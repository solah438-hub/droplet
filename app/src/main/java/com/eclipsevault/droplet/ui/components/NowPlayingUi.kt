package com.eclipsevault.droplet.ui.components

import com.eclipsevault.droplet.ui.icons.DropletIcons
import android.content.Intent
import android.net.Uri
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import com.eclipsevault.droplet.ui.icons.DropletIcon as Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import com.eclipsevault.droplet.core.stream.DropletPlayback
import com.eclipsevault.droplet.core.stream.NowPlaying
import com.eclipsevault.droplet.core.torrent.TorrentFileItem
import kotlinx.coroutines.delay

@Composable
fun NowPlayingBar(now: NowPlaying, playback: DropletPlayback, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 5.dp,
        shadowElevation = 4.dp
    ) {
        Row(
            Modifier.clickable { playback.setExpanded(true) }.padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(now.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                Text(if (now.buffering) "Buffering…" else "Now playing", style = MaterialTheme.typography.labelMedium)
            }
            IconButton(onClick = playback::toggle) {
                Icon(
                    if (now.playing) DropletIcons.Pause else DropletIcons.PlayArrow,
                    contentDescription = if (now.playing) "Pause playback" else "Resume playback"
                )
            }
            IconButton(onClick = playback::close) {
                Icon(DropletIcons.Close, contentDescription = "Close player")
            }
        }
    }
}

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@OptIn(UnstableApi::class)
@Composable
fun NowPlayingSheet(
    now: NowPlaying,
    playback: DropletPlayback,
    nextEpisode: (() -> Unit)?,
    musicPlaylist: List<TorrentFileItem>,
    playTrack: (Int) -> Unit,
    onFindSubtitles: (() -> Unit)?
) {
    var showPlaylist by remember { mutableStateOf(false) }
    val context = LocalContext.current
    LaunchedEffect(now.key) {
        while (true) {
            playback.refresh()
            delay(750L)
        }
    }
    ModalBottomSheet(onDismissRequest = { playback.setExpanded(false) }) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(now.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            AndroidView(
                factory = { PlayerView(it).apply { setShowSubtitleButton(true); enableIconTapMotion() } },
                update = { it.player = playback.player },
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
            )
            LinearProgressIndicator(progress = { now.buffered / 100f }, modifier = Modifier.fillMaxWidth())
            Text(
                if (now.buffering) "Waiting for torrent pieces · ${now.buffered}% buffered"
                else "${now.buffered}% buffered",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            now.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = playback::retry) { Text("Retry playback") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = { playback.setExpanded(false) }) { Text("Minimize") }
                TextButton(onClick = {
                    playback.pauseAndSave()
                    runCatching {
                        context.startActivity(
                            Intent.createChooser(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(now.url), now.mime), "Open player")
                        )
                    }.onFailure { Toast.makeText(context, "No compatible player found", Toast.LENGTH_SHORT).show() }
                }) { Text("Open in another player") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (musicPlaylist.isNotEmpty()) TextButton(onClick = { showPlaylist = true }) { Text("Playlist") }
                nextEpisode?.let { go -> TextButton(onClick = go) { Text(if (musicPlaylist.isEmpty()) "Next episode" else "Next track") } }
                onFindSubtitles?.let { find -> TextButton(onClick = find) { Text("Find subtitles") } }
            }
        }
    }
    if (showPlaylist && musicPlaylist.isNotEmpty()) {
        MusicPlaylistDialog(musicPlaylist, now.key.substringAfterLast(':').toIntOrNull(), { showPlaylist = false }) { index ->
            showPlaylist = false
            playTrack(index)
        }
    }
}

private fun View.enableIconTapMotion() {
    if (this is ImageView && isClickable) setOnTouchListener { icon, event ->
        if (event.actionMasked == MotionEvent.ACTION_UP && icon.isEnabled) {
            icon.animate().cancel()
            icon.scaleX = 1f
            icon.scaleY = 1f
            icon.animate().scaleX(1.15f).scaleY(1.15f).setDuration(120).withEndAction {
                icon.animate().scaleX(1f).scaleY(1f).setDuration(180).start()
            }.start()
        }
        false
    }
    if (this is ViewGroup) for (index in 0 until childCount) getChildAt(index).enableIconTapMotion()
}
