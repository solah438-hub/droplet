package com.eclipsevault.droplet.core.torrent

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal enum class TransferNetwork(val label: String) { WIFI("Wi-Fi"), MOBILE("Mobile"), OTHER("Other / VPN") }

internal data class TransferUsage(
    val day: String, val network: TransferNetwork, val downloaded: Long = 0, val uploaded: Long = 0
)

internal class TransferAnalytics(context: Context) {
    private val prefs = context.getSharedPreferences("transfer_analytics_v1", Context.MODE_PRIVATE)
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val _usage = MutableStateFlow(prefs.all.mapNotNull { (key, value) ->
        val (date, network) = key.split('#', limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
        val type = TransferNetwork.entries.firstOrNull { it.name == network } ?: return@mapNotNull null
        val counts = (value as? String)?.split(',') ?: return@mapNotNull null
        TransferUsage(date, type, counts.firstOrNull()?.toLongOrNull() ?: 0L, counts.getOrNull(1)?.toLongOrNull() ?: 0L)
    })
    val usage = _usage.asStateFlow()
    private var previous = SessionStatsUi()

    @Synchronized
    fun sample(stats: SessionStatsUi, timeMillis: Long = System.currentTimeMillis()) {
        if (!stats.isRunning) return
        val sameSession = stats.sessionGeneration == previous.sessionGeneration && previous.isRunning
        val down = counterDelta(stats.sessionDownloadedBytes, if (sameSession) previous.sessionDownloadedBytes else 0)
        val up = counterDelta(stats.sessionUploadedBytes, if (sameSession) previous.sessionUploadedBytes else 0)
        previous = if (sameSession) stats.copy(
            sessionDownloadedBytes = maxOf(previous.sessionDownloadedBytes, stats.sessionDownloadedBytes),
            sessionUploadedBytes = maxOf(previous.sessionUploadedBytes, stats.sessionUploadedBytes)
        ) else stats
        if (down == 0L && up == 0L) return
        val caps = connectivity?.activeNetwork?.let { connectivity.getNetworkCapabilities(it) }
        val network = when {
            caps == null || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> TransferNetwork.OTHER
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> TransferNetwork.MOBILE
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> TransferNetwork.WIFI
            else -> TransferNetwork.OTHER
        }
        val day = analyticsDay(timeMillis)
        val entries = _usage.value
        val current = entries.firstOrNull { it.day == day && it.network == network } ?: TransferUsage(day, network)
        val updated = current.copy(downloaded = current.downloaded + down, uploaded = current.uploaded + up)
        val all = entries.filterNot { it.day == day && it.network == network } + updated
        val days = all.map { it.day }.distinct().sortedDescending().take(366).toSet()
        val edit = prefs.edit().putString(usageKey(updated), "${updated.downloaded},${updated.uploaded}")
        all.filterNot { it.day in days }.forEach { edit.remove(usageKey(it)) }
        edit.apply()
        _usage.value = all.filter { it.day in days }
    }

    private fun usageKey(usage: TransferUsage) = "${usage.day}#${usage.network.name}"
}

internal fun analyticsDay(timeMillis: Long = System.currentTimeMillis()): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(timeMillis))

internal fun counterDelta(current: Long, previous: Long): Long =
    (current - previous).coerceAtLeast(0)

internal fun transferUsageCsv(records: List<TransferUsage>): String = buildString {
    appendLine("date,network,download_bytes,upload_bytes")
    records.sortedWith(compareBy(TransferUsage::day, TransferUsage::network)).forEach {
        appendLine("${it.day},${it.network.name},${it.downloaded},${it.uploaded}")
    }
}
