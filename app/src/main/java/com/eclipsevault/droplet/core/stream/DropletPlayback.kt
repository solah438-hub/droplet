package com.eclipsevault.droplet.core.stream

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class NowPlaying(
    val key: String,
    val title: String,
    val url: String,
    val mime: String,
    val playing: Boolean = false,
    val expanded: Boolean = true,
    val buffered: Int = 0,
    val buffering: Boolean = true,
    val error: String? = null
)

class DropletPlayback(private val context: Context) {
    private val positions = context.getSharedPreferences("playback_positions", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow<NowPlaying?>(null)
    val state = _state.asStateFlow()
    var player: ExoPlayer? = null
        private set

    fun open(key: String, title: String, url: String, mime: String, onEnded: (() -> Unit)? = null) {
        if (_state.value?.key == key && player != null) {
            setExpanded(true)
            return
        }
        close()
        val media = MediaItem.fromUri(Uri.parse(url))
        val engine = ExoPlayer.Builder(context).build()
        player = engine
        _state.value = NowPlaying(key, title, url, mime)
        engine.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) = refresh()
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED && player === engine) onEnded?.invoke()
            }
            override fun onPlayerError(error: PlaybackException) {
                _state.value = _state.value?.copy(error = error.localizedMessage ?: "Playback could not continue")
            }
        })
        engine.setMediaItem(media, positions.getLong(key, 0L).coerceAtLeast(0L))
        engine.prepare()
        engine.play()
    }

    fun attachSubtitle(key: String, subtitle: LocalSubtitle): Boolean {
        if (_state.value?.key != key) return false
        val engine = player ?: return false
        val item = engine.currentMediaItem ?: return false
        val text = MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(subtitle.file))
            .setMimeType(subtitle.mime)
            .setLanguage(subtitle.language)
            .setLabel(subtitle.label)
            .setSelectionFlags(androidx.media3.common.C.SELECTION_FLAG_DEFAULT)
            .build()
        val position = engine.currentPosition
        val shouldPlay = engine.playWhenReady
        engine.setMediaItem(item.buildUpon().setSubtitleConfigurations(listOf(text)).build(), position)
        engine.prepare()
        engine.playWhenReady = shouldPlay
        return true
    }

    fun refresh() {
        val now = _state.value ?: return
        val currentPlayer = player ?: return
        _state.value = now.copy(
            playing = currentPlayer.isPlaying,
            buffering = currentPlayer.playbackState == Player.STATE_BUFFERING,
            buffered = currentPlayer.bufferedPercentage.coerceIn(0, 100)
        )
    }

    fun setExpanded(expanded: Boolean) {
        _state.value = _state.value?.copy(expanded = expanded)
    }

    fun toggle() {
        player?.let { if (it.isPlaying) it.pause() else it.play() }
    }

    fun retry() {
        _state.value = _state.value?.copy(error = null)
        player?.prepare()
        player?.play()
    }

    fun pauseAndSave() {
        player?.pause()
        savePosition()
    }

    private fun savePosition() {
        val key = _state.value?.key ?: return
        val currentPlayer = player ?: return
        val position = if (currentPlayer.playbackState == Player.STATE_ENDED) 0L else currentPlayer.currentPosition
        positions.edit().putLong(key, position.coerceAtLeast(0L)).apply()
    }

    fun close() {
        savePosition()
        val previous = player
        player = null
        _state.value = null
        previous?.release()
    }
}
