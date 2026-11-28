package com.eclipsevault.droplet.core.torrent

internal class StalledRecovery {
    private data class Stall(val since: Long, val bytes: Long, val attempts: Int = 0, val next: Long = since + 90_000)
    private val candidates = mutableMapOf<String, Stall>()
    private var lastRequest: Long? = null

    fun next(items: List<TorrentItemUi>, allowed: Boolean, now: Long): String? {
        if (!allowed) {
            candidates.clear()
            return null
        }
        val stalled = items.filter {
            it.state in listOf(TorrentState.DOWNLOADING, TorrentState.METADATA) &&
                it.downloadSpeedBytes <= 0 && it.errorMessage == null
        }
        candidates.keys.retainAll(stalled.mapTo(mutableSetOf()) { it.infoHash })
        stalled.forEach {
            val previous = candidates[it.infoHash]
            if (previous == null || previous.bytes != it.downloadedBytes) {
                candidates[it.infoHash] = Stall(now, it.downloadedBytes)
            }
        }
        if (lastRequest?.let { now - it < 30_000 } == true) return null
        val (id, stall) = candidates.entries.filter { it.value.attempts < 3 && now >= it.value.next }
            .minByOrNull { it.value.next } ?: return null
        candidates[id] = stall.copy(attempts = stall.attempts + 1, next = now + (180_000L shl stall.attempts))
        lastRequest = now
        return id
    }
}
