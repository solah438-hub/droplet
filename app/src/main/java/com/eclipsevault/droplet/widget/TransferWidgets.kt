package com.eclipsevault.droplet.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import com.eclipsevault.droplet.DropletApplication
import com.eclipsevault.droplet.MainActivity
import com.eclipsevault.droplet.R
import com.eclipsevault.droplet.core.Formatters
import com.eclipsevault.droplet.core.torrent.SessionStatsUi
import com.eclipsevault.droplet.core.torrent.TorrentItemUi
import com.eclipsevault.droplet.core.torrent.TorrentState
import com.eclipsevault.droplet.service.TorrentService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class WidgetSize(val layout: Int, val rows: Int) {
    COMPACT(R.layout.widget_compact, 0),
    PINNED(R.layout.widget_pinned, 1),
    QUEUE(R.layout.widget_queue, 3)
}

abstract class TransferWidgetProvider(private val size: WidgetSize) : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context, ids)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        refresh(context, intArrayOf(id))

    override fun onDeleted(context: Context, ids: IntArray) {
        TransferWidgets.delete(context, ids)
    }

    override fun onRestored(context: Context, oldIds: IntArray, newIds: IntArray) =
        TransferWidgets.restore(context, oldIds, newIds)

    private fun refresh(context: Context, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                TransferWidgets.refresh(context.applicationContext, ids, size)
            } finally {
                pending.finish()
            }
        }
    }
}

class CompactTransferWidget : TransferWidgetProvider(WidgetSize.COMPACT)
class PinnedTransferWidget : TransferWidgetProvider(WidgetSize.PINNED)
class QueueTransferWidget : TransferWidgetProvider(WidgetSize.QUEUE)

internal data class WidgetPreferences(val hideTitles: Boolean = false, val pinnedHash: String? = null)

internal data class WidgetSnapshot(val running: Boolean, val stats: SessionStatsUi, val items: List<TorrentItemUi>, val time: Long) {
    val activeCount: Int get() = if (running) stats.activeCount else 0
}

internal fun widgetRows(items: List<TorrentItemUi>, size: WidgetSize, pin: String?): List<TorrentItemUi> {
    if (size.rows == 0) return emptyList()
    if (size == WidgetSize.PINNED && pin != null) return listOfNotNull(items.firstOrNull { it.infoHash == pin })
    return items.sortedWith(compareBy<TorrentItemUi> {
        when (it.state) {
            TorrentState.DOWNLOADING, TorrentState.CHECKING, TorrentState.METADATA, TorrentState.ALLOCATING -> 0
            TorrentState.SEEDING -> 1
            TorrentState.PAUSED -> 2
            TorrentState.QUEUED -> 3
            else -> 4
        }
    }.thenBy { it.queuePosition.takeIf { pos -> pos >= 0 } ?: Int.MAX_VALUE }).take(size.rows)
}

internal fun widgetTitle(title: String, row: Int, hide: Boolean): String =
    if (hide) "Torrent " + (row + 1) else title.replace(Regex("\\s+"), " ").trim().take(120).ifBlank { "Torrent " + (row + 1) }

object TransferWidgets {
    private const val PREFS = "transfer_widget_settings"
    private const val MIN_PUSH_MS = 2_000L
    private const val EXTRA_RESUME = "resume"
    private const val EXTRA_HASH = "info_hash"
    private val providerClasses = mapOf(WidgetSize.COMPACT to CompactTransferWidget::class.java,
        WidgetSize.PINNED to PinnedTransferWidget::class.java, WidgetSize.QUEUE to QueueTransferWidget::class.java)

    @Volatile private var current: WidgetSnapshot? = null
    private var lastPushed: WidgetSnapshot? = null
    private var lastPush = 0L

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    internal fun settings(context: Context, id: Int) = WidgetPreferences(
        prefs(context).getBoolean("private_$id", false), prefs(context).getString("pin_$id", null))

    internal fun save(context: Context, id: Int, config: WidgetPreferences) {
        prefs(context).edit().putBoolean("private_$id", config.hideTitles).putString("pin_$id", config.pinnedHash).apply()
    }

    internal fun delete(context: Context, ids: IntArray) {
        val editor = prefs(context).edit()
        ids.forEach { editor.remove("private_$it").remove("pin_$it") }
        editor.apply()
    }

    internal fun restore(context: Context, old: IntArray, new: IntArray) {
        val configs = old.map { settings(context, it) }
        delete(context, old)
        new.zip(configs).forEach { (id, config) -> save(context, id, config) }
    }

    internal fun size(context: Context, id: Int): WidgetSize? {
        val provider = AppWidgetManager.getInstance(context).getAppWidgetInfo(id)?.provider ?: return null
        return providerClasses.entries.firstOrNull { (_, cls) -> provider == ComponentName(context, cls) }?.key
    }

    internal suspend fun snapshot(app: DropletApplication): WidgetSnapshot =
        current?.takeIf { it.running } ?: WidgetSnapshot(false, SessionStatsUi(),
            app.torrentRepository.getAllTorrents().map(app.torrentRepository::toFallbackUiItem), System.currentTimeMillis())

    internal suspend fun refresh(context: Context, ids: IntArray, size: WidgetSize) {
        val app = context.applicationContext as? DropletApplication ?: return
        val initial = snapshot(app)
        val manager = AppWidgetManager.getInstance(app)
        synchronized(this) { render(app, manager, ids, size, current?.takeIf { it.running } ?: initial) }
    }

    @Synchronized
    fun telemetry(context: Context, stats: SessionStatsUi, items: List<TorrentItemUi>) {
        val state = WidgetSnapshot(stats.isRunning, stats, items, System.currentTimeMillis())
        current = state
        val last = lastPushed
        if (!immediateChange(last, state)) {
            if (!state.running || state.activeCount == 0 || last?.stats == stats && last.items == items) return
            if (context.getSystemService(PowerManager::class.java)?.isInteractive == false) return
            if (SystemClock.elapsedRealtime() - lastPush < MIN_PUSH_MS) return
        }
        publish(context, state)
    }

    @Synchronized
    fun stopped(context: Context) {
        val previous = current ?: return
        if (!previous.running) return
        val state = previous.copy(running = false, stats = SessionStatsUi(), time = System.currentTimeMillis())
        current = state
        publish(context, state)
    }

    private fun publish(context: Context, state: WidgetSnapshot) {
        lastPush = SystemClock.elapsedRealtime()
        lastPushed = state
        val manager = AppWidgetManager.getInstance(context)
        providerClasses.forEach { (size, provider) ->
            val ids = manager.getAppWidgetIds(ComponentName(context, provider))
            if (ids.isNotEmpty()) render(context, manager, ids, size, state)
        }
    }

    private fun immediateChange(old: WidgetSnapshot?, fresh: WidgetSnapshot): Boolean {
        if (old == null || old.running != fresh.running || old.stats.pausedByRuleReason != fresh.stats.pausedByRuleReason) return true
        if (old.items.size != fresh.items.size) return true
        return old.items.indices.any { index ->
            val before = old.items[index]
            val after = fresh.items[index]
            before.infoHash != after.infoHash || before.state != after.state
        }
    }

    private fun render(context: Context, manager: AppWidgetManager, ids: IntArray, size: WidgetSize, state: WidgetSnapshot) {
        ids.forEach { id ->
            runCatching { manager.updateAppWidget(id, views(context, id, size, settings(context, id), state)) }
                .onFailure { android.util.Log.w("DropletWidget", "Could not refresh a transfer widget", it) }
        }
    }

    private fun views(context: Context, id: Int, size: WidgetSize, config: WidgetPreferences, state: WidgetSnapshot): RemoteViews {
        val rows = widgetRows(state.items, size, config.pinnedHash)
        return RemoteViews(context.packageName, size.layout).apply {
            setOnClickPendingIntent(R.id.widget_root, open(context, id, null))
            val configIntent = Intent(context, WidgetSettingsActivity::class.java)
                .setData(Uri.parse("droplet-widget://settings/$id")).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            setOnClickPendingIntent(R.id.widget_config, PendingIntent.getActivity(context, id, configIntent, PendingIntent.FLAG_IMMUTABLE))
            val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(state.time))
            val label = when {
                !state.running -> "Stopped"
                state.stats.pausedByRuleReason != null -> "Paused by rules"
                state.activeCount > 0 -> state.activeCount.toString() + " active"
                else -> "Idle"
            }
            setTextViewText(R.id.widget_updated, "$label · $time")
            setTextViewText(R.id.widget_rates, "↓ " + Formatters.formatSpeed(state.stats.downloadRateBytes) +
                (if (size == WidgetSize.COMPACT) "\n↑ " else "   ↑ ") + Formatters.formatSpeed(state.stats.uploadRateBytes))
            if (size != WidgetSize.PINNED) {
                val pause = state.running && state.items.any { it.state !in listOf(TorrentState.PAUSED, TorrentState.FINISHED, TorrentState.ERROR) }
                setTextViewText(R.id.widget_action, if (pause) "Pause all" else "Resume all")
                setViewVisibility(R.id.widget_action, if (state.items.isEmpty()) View.GONE else View.VISIBLE)
                setOnClickPendingIntent(R.id.widget_action, action(context, id, !pause, null))
            }
            if (size.rows > 0) {
                val message = if (config.pinnedHash != null) "Pinned torrent unavailable" else "No torrents in queue"
                setTextViewText(R.id.widget_empty, message)
                setViewVisibility(R.id.widget_empty, if (rows.isEmpty()) View.VISIBLE else View.GONE)
                rowIds.take(size.rows).forEachIndexed { index, fields ->
                    val item = rows.getOrNull(index)
                    setViewVisibility(fields.root, if (item == null) View.GONE else View.VISIBLE)
                    if (item != null) {
                        val resume = !state.running || item.state == TorrentState.PAUSED || item.state == TorrentState.FINISHED || item.state == TorrentState.ERROR
                        val pct = (Formatters.safeUnitFloat(item.progress) * 100).toInt()
                        val eta = if (state.running && item.etaSeconds > 0) " · " + Formatters.formatEta(item.etaSeconds) else ""
                        val status = if (state.running || item.state == TorrentState.FINISHED) item.state.label else "Stopped"
                        setTextViewText(fields.title, widgetTitle(item.name, index, config.hideTitles))
                        setTextViewText(fields.status, "$pct% · $status$eta")
                        setProgressBar(fields.progress, 100, pct, false)
                        setTextViewText(fields.action, if (resume) "Resume" else "Pause")
                        setContentDescription(fields.action, (if (resume) "Resume " else "Pause ") + widgetTitle(item.name, index, config.hideTitles))
                        setOnClickPendingIntent(fields.action, action(context, id, resume, item.infoHash))
                        setOnClickPendingIntent(fields.root, open(context, id, item.infoHash))
                    }
                }
            }
        }
    }

    private fun open(context: Context, id: Int, hash: String?): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setData(Uri.parse("droplet-widget://open/$id/" + hash.orEmpty()))
            .putExtra(TorrentService.EXTRA_TARGET_INFO_HASH, hash)
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
    }

    private fun action(context: Context, id: Int, resume: Boolean, hash: String?): PendingIntent {
        val intent = Intent(context, TransferWidgetActionReceiver::class.java)
            .setData(Uri.parse("droplet-widget://action/$id/$resume/" + hash.orEmpty()))
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).putExtra(EXTRA_RESUME, resume).putExtra(EXTRA_HASH, hash)
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
    }

    internal fun isResume(intent: Intent) = intent.getBooleanExtra(EXTRA_RESUME, false)
    internal fun target(intent: Intent): String? = intent.getStringExtra(EXTRA_HASH)

    private data class RowIds(val root: Int, val title: Int, val status: Int, val progress: Int, val action: Int)
    private val rowIds = listOf(
        RowIds(R.id.widget_row_1, R.id.widget_title_1, R.id.widget_status_1, R.id.widget_progress_1, R.id.widget_action_1),
        RowIds(R.id.widget_row_2, R.id.widget_title_2, R.id.widget_status_2, R.id.widget_progress_2, R.id.widget_action_2),
        RowIds(R.id.widget_row_3, R.id.widget_title_3, R.id.widget_status_3, R.id.widget_progress_3, R.id.widget_action_3)
    )
}

class TransferWidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? DropletApplication ?: return
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val size = TransferWidgets.size(app, id) ?: return
        val resume = TransferWidgets.isResume(intent)
        val target = TransferWidgets.target(intent)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val engine = app.torrentEngine
                if (target != null && app.torrentRepository.getTorrent(target) == null) return@launch
                engine.applyWidgetTransferAction(target, resume).join()
                if (resume && !engine.isSessionRunning()) TorrentService.start(app)
                TransferWidgets.refresh(app, intArrayOf(id), size)
            } finally {
                pending.finish()
            }
        }
    }
}
