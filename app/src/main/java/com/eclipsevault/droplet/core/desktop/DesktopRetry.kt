package com.eclipsevault.droplet.core.desktop

import android.os.SystemClock
import android.content.SharedPreferences
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

// Absolute slots keep slow requests from extending an outage or queuing catch-up bursts.
internal object RetryPlan {
    const val END = 152 * 60_000L
    fun nextAfter(elapsed: Long): Long? {
        val step = when {
            elapsed < 0 -> return 0
            elapsed < 120_000 -> 5_000L
            elapsed < 1_920_000 -> 300_000L
            elapsed < END -> 1_800_000L
            else -> return null
        }
        val origin = when (step) {
            5_000L -> 0L
            300_000L -> 120_000L
            else -> 1_920_000L
        }
        return origin + ((elapsed - origin) / step + 1) * step
    }
}

internal class DesktopRetry(private val prefs: SharedPreferences) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val key = "pc_outage_since"
    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()
    private var task: Job? = null

    @Synchronized fun active() = task != null

    @Synchronized fun clear() {
        task?.cancel()
        task = null
        _message.value = null
        if (prefs.contains(key)) prefs.edit().remove(key).apply()
    }

    @Synchronized fun start(probe: suspend () -> Unit) {
        if (task != null) return
        val now = System.currentTimeMillis()
        val restored = prefs.contains(key)
        val age = (now - prefs.getLong(key, now)).coerceAtLeast(0L)
        if (!restored) prefs.edit().putLong(key, now).apply()
        val start = SystemClock.elapsedRealtime() - age
        task = scope.launch {
            var slot = RetryPlan.nextAfter(if (restored) age else -1L)
            while (slot != null) {
                val due = start + slot
                val wait = due - SystemClock.elapsedRealtime()
                if (wait > 0) {
                    val interval = when {
                        slot <= 120_000 -> "5 seconds"
                        slot <= 1_920_000 -> "5 minutes"
                        else -> "30 minutes"
                    }
                    report("PC offline • Retrying every $interval")
                    delay(wait)
                }
                ensureActive()
                if (SystemClock.elapsedRealtime() > start + RetryPlan.END + 1_000) break
                report("Reconnecting to Droplet PC…")
                try {
                    probe()
                    return@launch
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    slot = RetryPlan.nextAfter(SystemClock.elapsedRealtime() - start)
                }
            }
            report("Automatic retries finished. Tap Retry to reconnect.")
        }
    }

    private suspend fun report(value: String) {
        val context = currentCoroutineContext()
        synchronized(this) { if (context.isActive) _message.value = value }
    }
}
