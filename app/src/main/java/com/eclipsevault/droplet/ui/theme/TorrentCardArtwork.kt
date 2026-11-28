package com.eclipsevault.droplet.ui.theme

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.eclipsevault.droplet.core.torrent.TorrentState
import kotlin.math.exp
import kotlin.math.ln1p
import kotlin.math.sin

internal enum class TorrentArtwork(val moves: Boolean, val strength: Float) {
    STOPPED(false, .39f),
    PAUSED(false, .67f),
    WAITING(false, .46f),
    DOWNLOADING(true, 1f),
    PREPARING(true, .70f),
    COMPLETED(false, .85f),
    SEEDING(true, .95f),
    ERROR(false, .68f)
}

internal fun torrentArtwork(state: TorrentState, sessionRunning: Boolean): TorrentArtwork = when {
    state == TorrentState.PAUSED -> TorrentArtwork.PAUSED
    state == TorrentState.FINISHED -> TorrentArtwork.COMPLETED
    state == TorrentState.ERROR -> TorrentArtwork.ERROR
    !sessionRunning -> TorrentArtwork.STOPPED
    else -> when (state) {
        TorrentState.DOWNLOADING -> TorrentArtwork.DOWNLOADING
        TorrentState.SEEDING -> TorrentArtwork.SEEDING
        TorrentState.CHECKING, TorrentState.METADATA, TorrentState.ALLOCATING -> TorrentArtwork.PREPARING
        else -> TorrentArtwork.WAITING
    }
}

internal fun TorrentArtwork.pigment(palette: LivingScene, semantic: DropletSemanticColors, neutral: Color): Color = when (this) {
    TorrentArtwork.STOPPED -> lerp(neutral, palette.secondary, .25f)
    TorrentArtwork.PAUSED -> lerp(palette.tertiary, semantic.paused, .30f)
    TorrentArtwork.WAITING -> lerp(palette.secondary, neutral, .26f)
    TorrentArtwork.DOWNLOADING -> lerp(palette.primary, semantic.downloading, .29f)
    TorrentArtwork.PREPARING -> palette.secondary
    TorrentArtwork.COMPLETED -> lerp(palette.tertiary, semantic.seeding, .43f)
    TorrentArtwork.SEEDING -> lerp(palette.secondary, semantic.seeding, .49f)
    TorrentArtwork.ERROR -> semantic.error
}

internal fun TorrentArtwork.rate(download: Long, upload: Long): Float {
    val bytesPerSecond = when (this) {
        TorrentArtwork.DOWNLOADING -> maxOf(download, upload)
        TorrentArtwork.SEEDING -> upload
        TorrentArtwork.PREPARING -> return .44f
        else -> return 0f
    }.coerceAtLeast(0)
    // A logarithmic response makes KiB/s changes visible and caps very fast transfers.
    val energy = (ln1p(bytesPerSecond.toDouble() / 32_768) / ln1p(1_024.0)).coerceIn(0.0, 1.0)
    return .24f + 2.36f * energy.toFloat()
}

internal class TorrentArtworkPhase {
    private var lastSeconds: Float? = null
    private var velocity = 0f
    private var phase = 0f

    fun advance(seconds: Float, targetRate: Float): Float {
        val previous = lastSeconds
        lastSeconds = seconds
        if (previous == null) {
            velocity = targetRate
            return phase
        }
        // Integrate the rate instead of multiplying absolute time to avoid jumps when a rate changes.
        val step = (seconds - previous).coerceIn(0f, .12f)
        velocity += (targetRate - velocity) * (1f - exp(-step * 4f))
        phase += velocity * step
        return phase
    }
}

internal data class TorrentArtworkFrame(val center: Offset, val radius: Float, val linear: Boolean = false)

internal fun TorrentArtwork.frame(phase: Float, travel: Float): TorrentArtworkFrame = when (this) {
    TorrentArtwork.STOPPED -> TorrentArtworkFrame(Offset(.10f, 1.11f), .61f)
    TorrentArtwork.PAUSED -> TorrentArtworkFrame(Offset(.50f, 1.14f), .74f)
    TorrentArtwork.WAITING -> TorrentArtworkFrame(Offset(.21f, .90f), .36f)
    TorrentArtwork.DOWNLOADING -> TorrentArtworkFrame(
        Offset(.68f - sin(phase) * .38f * travel, .73f + sin(phase * .67f) * .16f * travel), .39f, linear = true
    )
    TorrentArtwork.PREPARING -> TorrentArtworkFrame(Offset(.54f + sin(phase) * .35f * travel, .83f), .23f, linear = true)
    TorrentArtwork.COMPLETED -> TorrentArtworkFrame(Offset(.88f, .46f), .46f)
    TorrentArtwork.SEEDING -> TorrentArtworkFrame(
        Offset(.72f + sin(phase * .75f) * .22f * travel, .39f - sin(phase) * .35f * travel),
        .42f + sin(phase) * .07f * travel
    )
    TorrentArtwork.ERROR -> TorrentArtworkFrame(Offset(.98f, .91f), .38f)
}
