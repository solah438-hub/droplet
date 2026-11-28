package com.eclipsevault.droplet.widget

import android.app.ActivityManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.SizeF
import android.widget.RemoteViews
import com.eclipsevault.droplet.DropletApplication
import com.eclipsevault.droplet.MainActivity
import com.eclipsevault.droplet.R
import com.eclipsevault.droplet.core.torrent.SessionStatsUi
import com.eclipsevault.droplet.core.torrent.TorrentItemUi
import com.eclipsevault.droplet.core.torrent.TorrentState
import com.eclipsevault.droplet.service.TorrentService
import com.eclipsevault.droplet.ui.theme.surfaceCanMove
import com.eclipsevault.droplet.ui.theme.wallpaperCanMove
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

enum class WidgetSize(val layout: Int, val rows: Int, val caption: String, val width: Float, val height: Float) {
    COMPACT(R.layout.widget_compact, 0, "Transfer speeds", 118f, 126f),
    PINNED(R.layout.widget_pinned, 1, "Pinned torrent", 205f, 126f),
    QUEUE(R.layout.widget_queue, 3, "Transfer queue", 205f, 240f)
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

internal data class WidgetSnapshot(
    val running: Boolean, val stats: SessionStatsUi, val items: List<TorrentItemUi>, val time: Long,
    val rates: List<WidgetRate> = emptyList()
) {
    val activeCount: Int get() = if (running) stats.activeCount else 0
}

internal fun widgetRows(items: List<TorrentItemUi>, size: WidgetSize, pin: String?, limit: Int = size.rows): List<TorrentItemUi> {
    if (limit == 0) return emptyList()
    if (size == WidgetSize.PINNED && pin != null) return listOfNotNull(items.firstOrNull { it.infoHash == pin })
    return items.sortedWith(compareBy<TorrentItemUi> {
        when (it.state) {
            TorrentState.DOWNLOADING, TorrentState.CHECKING, TorrentState.METADATA, TorrentState.ALLOCATING -> 0
            TorrentState.SEEDING -> 1
            TorrentState.PAUSED -> 2
            TorrentState.QUEUED -> 3
            else -> 4
        }
    }.thenBy { it.queuePosition.takeIf { pos -> pos >= 0 } ?: Int.MAX_VALUE }).take(limit)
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
    private var appearance = WidgetAppearance()
    private var resolvedPalette: WidgetPalette? = null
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

    internal suspend fun applyAppearance(app: DropletApplication, theme: WidgetAppearance) {
        val manager = AppWidgetManager.getInstance(app)
        val hasWidgets = providerClasses.values.any { manager.getAppWidgetIds(ComponentName(app, it)).isNotEmpty() }
        val initial = if (hasWidgets) snapshot(app) else null
        synchronized(this) {
            appearance = theme
            resolvedPalette = null
            if (initial != null) publish(app, current?.takeIf { it.running } ?: initial)
        }
    }

    @Synchronized
    fun telemetry(context: Context, stats: SessionStatsUi, items: List<TorrentItemUi>) {
        val state = WidgetSnapshot(stats.isRunning, stats, items, System.currentTimeMillis(), current?.rates.orEmpty())
        current = state
        val last = lastPushed
        if (!immediateChange(last, state)) {
            if (!state.running || state.activeCount == 0 || last?.stats == stats && last.items == items) return
            if (context.getSystemService(PowerManager::class.java)?.isInteractive == false) return
            if (SystemClock.elapsedRealtime() - lastPush < MIN_PUSH_MS) return
        }
        val withRates = if (state.activeCount == 0) state.copy(rates = emptyList()) else state.copy(
            rates = (state.rates.takeLast(15) + WidgetRate(stats.downloadRateBytes, stats.uploadRateBytes))
        )
        current = withRates
        publish(context, withRates)
    }

    @Synchronized
    fun stopped(context: Context) {
        val previous = current ?: return
        if (!previous.running) return
        val state = previous.copy(running = false, stats = SessionStatsUi(), time = System.currentTimeMillis(), rates = emptyList())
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
        val theme = appearance
        val palette = resolvedPalette ?: widgetPalette(context, theme).also { resolvedPalette = it }
        val scale = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        val power = context.getSystemService(PowerManager::class.java)
        val lowRam = context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true
        val thermal = Build.VERSION.SDK_INT >= 29 && (power?.currentThermalStatus ?: 0) >= PowerManager.THERMAL_STATUS_SEVERE
        val adaptiveBlock = theme.living.adaptive && (power?.isPowerSaveMode == true || lowRam)
        val motionAllowed = state.activeCount > 0 && scale.isFinite() && scale > 0f &&
            !theme.living.noMotion && !adaptiveBlock && !thermal && power?.isInteractive != false
        val animate = motionAllowed && (theme.living.wallpaperCanMove() || theme.living.surfaceCanMove())
        val elapsed = SystemClock.elapsedRealtime() / MIN_PUSH_MS
        val frame = if (animate) ((elapsed * theme.living.sceneMotion.speed / scale.coerceAtLeast(.25f)).toLong() % 12).toInt() else 0
        val fontScale = context.resources.configuration.fontScale
        ids.forEach { id ->
            runCatching {
                val options = manager.getAppWidgetOptions(id)
                val config = settings(context, id)
                val variants = mutableMapOf<WidgetLayout, RemoteViews>()
                fun at(width: Float, height: Float): RemoteViews {
                    val layout = widgetLayout(size, width, height, fontScale)
                    return variants.getOrPut(layout) {
                        renderTransferWidget(context, id, size, layout, config, state, theme, palette, frame, motionAllowed)
                    }
                }
                manager.updateAppWidget(id, responsiveWidgetViews(options, size, ::at))
            }.onFailure { android.util.Log.w("DropletWidget", "Could not refresh a transfer widget", it) }
        }
    }

    internal fun configure(context: Context, id: Int): PendingIntent {
        val intent = Intent(context, WidgetSettingsActivity::class.java)
            .setData(Uri.parse("droplet-widget://settings/$id"))
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        return PendingIntent.getActivity(context, id, intent, PendingIntent.FLAG_IMMUTABLE)
    }

    internal fun open(context: Context, id: Int, hash: String?): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setData(Uri.parse("droplet-widget://open/$id/" + hash.orEmpty()))
            .putExtra(TorrentService.EXTRA_TARGET_INFO_HASH, hash)
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
    }

    internal fun action(context: Context, id: Int, resume: Boolean, hash: String?): PendingIntent {
        val intent = Intent(context, TransferWidgetActionReceiver::class.java)
            .setData(Uri.parse("droplet-widget://action/$id/$resume/" + hash.orEmpty()))
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).putExtra(EXTRA_RESUME, resume).putExtra(EXTRA_HASH, hash)
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
    }

    internal fun isResume(intent: Intent) = intent.getBooleanExtra(EXTRA_RESUME, false)
    internal fun target(intent: Intent): String? = intent.getStringExtra(EXTRA_HASH)

}

internal fun responsiveWidgetViews(options: Bundle, size: WidgetSize, at: (Float, Float) -> RemoteViews): RemoteViews {
    if (Build.VERSION.SDK_INT >= 31) {
        @Suppress("DEPRECATION")
        val sizes = options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES).orEmpty()
            .filter { it.width.isFinite() && it.height.isFinite() && it.width > 0f && it.height > 0f }
            .distinct().take(4)
        if (sizes.isNotEmpty()) return RemoteViews(sizes.associateWith { at(it.width, it.height) })
    }
    fun bound(key: String, default: Float) = options.getInt(key).takeIf { it > 0 }?.toFloat() ?: default
    val minWidth = bound(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, size.width)
    val maxWidth = bound(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, minWidth)
    val minHeight = bound(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, size.height)
    val maxHeight = bound(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, minHeight)
    val portrait = at(minWidth, maxHeight)
    val landscape = at(maxWidth, minHeight)
    return if (portrait === landscape) portrait else RemoteViews(landscape, portrait)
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
