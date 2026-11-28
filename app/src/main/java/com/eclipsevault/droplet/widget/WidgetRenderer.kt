package com.eclipsevault.droplet.widget

import android.content.Context
import android.content.res.ColorStateList
import android.os.Build
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.eclipsevault.droplet.R
import com.eclipsevault.droplet.core.Formatters
import com.eclipsevault.droplet.core.torrent.TorrentItemUi
import com.eclipsevault.droplet.core.torrent.TorrentState
import java.text.DateFormat
import java.util.Date

internal data class WidgetLayout(
    val wide: Boolean, val tall: Boolean, val rates: Boolean, val graph: Boolean,
    val ring: Boolean, val footer: Boolean, val rows: Int
)

internal fun widgetLayout(size: WidgetSize, width: Float, height: Float, fontScale: Float): WidgetLayout {
    val wide = width >= 192 * fontScale.coerceAtLeast(1f)
    val tall = height >= 196f
    val rates = size == WidgetSize.COMPACT || wide && height >= 158f
    val footer = height >= if (size == WidgetSize.COMPACT) 166f else 176f
    val available = height - 56 - (if (size == WidgetSize.QUEUE) 29 else 0) -
        (if (rates) 24 else 0) - (if (footer) 20 else 0)
    val rows = when (size) {
        WidgetSize.COMPACT -> 0
        WidgetSize.PINNED -> 1
        WidgetSize.QUEUE -> (available / 56f).toInt().coerceIn(1, 6)
    }
    return WidgetLayout(wide, tall, rates, size == WidgetSize.COMPACT && wide && tall,
        size == WidgetSize.PINNED && wide, footer, rows)
}

internal fun renderTransferWidget(
    context: Context,
    widgetId: Int,
    size: WidgetSize,
    layout: WidgetLayout,
    preferences: WidgetPreferences,
    snapshot: WidgetSnapshot,
    appearance: WidgetAppearance,
    palette: WidgetPalette,
    frame: Int,
    motionAllowed: Boolean
): RemoteViews {
    val rows = widgetRows(snapshot.items, size, preferences.pinnedHash, layout.rows)
    return RemoteViews(context.packageName, size.layout).apply {
        setImageViewBitmap(R.id.widget_art, WidgetArt.backdrop(palette, appearance.living, layout.tall, frame))
        setOnClickPendingIntent(R.id.widget_root, TransferWidgets.open(context, widgetId, null))
        setOnClickPendingIntent(R.id.widget_config, TransferWidgets.configure(context, widgetId))
        tint(R.id.widget_mark, palette.accent)
        tint(R.id.widget_config, palette.accent)
        val live = layout.wide && snapshot.activeCount > 0 && snapshot.stats.pausedByRuleReason == null && motionAllowed
        setViewVisibility(R.id.widget_mark, if (layout.wide && !live) View.VISIBLE else View.GONE)
        setViewVisibility(R.id.widget_live, if (live) View.VISIBLE else View.GONE)
        if (live && Build.VERSION.SDK_INT >= 31) {
            setColorStateList(R.id.widget_live, "setIndeterminateTintList", ColorStateList.valueOf(palette.down))
        }
        label(R.id.widget_name, if (layout.wide) size.caption else "Droplet", palette.text)
        val activity = when {
            !snapshot.running -> "Stopped"
            snapshot.stats.pausedByRuleReason != null -> "Paused by rules"
            snapshot.activeCount > 0 -> "${snapshot.activeCount} active"
            else -> "Idle"
        }
        label(R.id.widget_updated, activity, if (snapshot.activeCount > 0) palette.down else palette.muted)

        removeAllViews(R.id.widget_rates)
        setViewVisibility(R.id.widget_rates, if (layout.rates) View.VISIBLE else View.GONE)
        if (layout.rates) {
            addView(R.id.widget_rates, rateViews(context, snapshot, layout, palette))
        }
        removeAllViews(R.id.widget_rows)
        rows.forEachIndexed { index, item ->
            addView(R.id.widget_rows, rowViews(context, widgetId, item, index, layout, preferences, snapshot, palette))
        }
        val empty = size != WidgetSize.COMPACT && rows.isEmpty()
        setViewVisibility(R.id.widget_empty, if (empty) View.VISIBLE else View.GONE)
        if (empty) {
            label(R.id.widget_empty, if (preferences.pinnedHash != null && size == WidgetSize.PINNED)
                "Pinned torrent unavailable" else "Your queue is empty", palette.muted)
            setOnClickPendingIntent(R.id.widget_empty, if (preferences.pinnedHash != null && size == WidgetSize.PINNED)
                TransferWidgets.configure(context, widgetId) else TransferWidgets.open(context, widgetId, null))
        }
        val showGraph = layout.graph && snapshot.rates.size >= 2
        setViewVisibility(R.id.widget_graph, if (showGraph) View.VISIBLE else View.GONE)
        if (showGraph) {
            setImageViewBitmap(R.id.widget_graph, WidgetArt.graph(palette, snapshot.rates))
        }

        setViewVisibility(R.id.widget_footer, if (layout.footer) View.VISIBLE else View.GONE)
        if (layout.footer) {
            val hidden = (snapshot.items.size - rows.size).coerceAtLeast(0)
            val stamp = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(snapshot.time))
            val footer = when {
                size == WidgetSize.QUEUE && hidden > 0 -> "+$hidden more in queue  ›"
                size == WidgetSize.QUEUE -> "${snapshot.items.size} in queue"
                showGraph -> "Recent speeds · $stamp"
                else -> "Updated $stamp"
            }
            label(R.id.widget_footer, footer, palette.muted)
            setOnClickPendingIntent(R.id.widget_footer, TransferWidgets.open(context, widgetId, null))
        }

        setViewVisibility(R.id.widget_action, if (size == WidgetSize.PINNED) View.GONE else View.VISIBLE)
        if (size != WidgetSize.PINNED) {
            val pause = snapshot.running && snapshot.items.any {
                it.state !in listOf(TorrentState.PAUSED, TorrentState.FINISHED, TorrentState.ERROR)
            }
            val actionLabel = when {
                snapshot.items.isEmpty() -> "Open Droplet"
                pause -> "Pause all"
                else -> "Resume all"
            }
            tint(R.id.widget_action_fill, palette.control)
            label(R.id.widget_action_label, actionLabel, palette.onControl)
            setContentDescription(R.id.widget_action, actionLabel)
            setOnClickPendingIntent(R.id.widget_action, if (snapshot.items.isEmpty())
                TransferWidgets.open(context, widgetId, null) else TransferWidgets.action(context, widgetId, !pause, null))
        }
    }
}

private fun rateViews(context: Context, snapshot: WidgetSnapshot, layout: WidgetLayout, palette: WidgetPalette): RemoteViews =
    RemoteViews(context.packageName, if (layout.wide) R.layout.widget_rates_wide else R.layout.widget_rates_stacked).apply {
        val down = Formatters.formatSpeed(snapshot.stats.downloadRateBytes)
        val up = Formatters.formatSpeed(snapshot.stats.uploadRateBytes)
        tint(R.id.widget_download_icon, palette.down)
        tint(R.id.widget_upload_icon, palette.up)
        label(R.id.widget_download, down, palette.text)
        label(R.id.widget_upload, up, palette.text)
        setContentDescription(R.id.widget_download, "Download speed $down")
        setContentDescription(R.id.widget_upload, "Upload speed $up")
        if (layout.graph) {
            setTextViewTextSize(R.id.widget_download, TypedValue.COMPLEX_UNIT_SP, 17f)
            setTextViewTextSize(R.id.widget_upload, TypedValue.COMPLEX_UNIT_SP, 17f)
        }
    }

private fun rowViews(
    context: Context, widgetId: Int, item: TorrentItemUi, index: Int, layout: WidgetLayout,
    preferences: WidgetPreferences, snapshot: WidgetSnapshot, palette: WidgetPalette
): RemoteViews = RemoteViews(context.packageName, R.layout.widget_transfer_row).apply {
    val resume = !snapshot.running || item.state in listOf(TorrentState.PAUSED, TorrentState.FINISHED, TorrentState.ERROR)
    val percent = (Formatters.safeUnitFloat(item.progress) * 100).toInt()
    val status = if (snapshot.running || item.state == TorrentState.FINISHED) item.state.label else "Stopped"
    val eta = if (snapshot.running && item.state == TorrentState.DOWNLOADING && item.etaSeconds > 0)
        " · ${Formatters.formatEta(item.etaSeconds)}" else ""
    val title = widgetTitle(item.name, index, preferences.hideTitles)
    val accent = when {
        resume -> palette.paused
        item.state == TorrentState.SEEDING -> palette.up
        else -> palette.down
    }
    tint(R.id.widget_row_fill, palette.tile)
    label(R.id.widget_row_title, title, palette.text)
    label(R.id.widget_row_status, "$percent% · $status$eta", palette.muted)
    setImageViewBitmap(R.id.widget_row_progress, WidgetArt.track(palette, accent, percent, ring = false))
    setViewVisibility(R.id.widget_ring_group, if (layout.ring) View.VISIBLE else View.GONE)
    if (layout.ring) {
        setImageViewBitmap(R.id.widget_ring, WidgetArt.track(palette, accent, percent, ring = true))
        label(R.id.widget_ring_text, "$percent%", palette.text)
    }
    tint(R.id.widget_row_action, palette.accent)
    setImageViewResource(R.id.widget_row_action, if (resume) R.drawable.widget_play_icon else R.drawable.widget_pause_icon)
    setContentDescription(R.id.widget_row_action, (if (resume) "Resume " else "Pause ") + title)
    setOnClickPendingIntent(R.id.widget_row_action, TransferWidgets.action(context, widgetId, resume, item.infoHash))
    setOnClickPendingIntent(R.id.widget_transfer, TransferWidgets.open(context, widgetId, item.infoHash))
}

private fun RemoteViews.tint(id: Int, argb: Int) = setInt(id, "setColorFilter", argb)

private fun RemoteViews.label(id: Int, text: String, color: Int) {
    setTextViewText(id, text)
    setTextColor(id, color)
}
