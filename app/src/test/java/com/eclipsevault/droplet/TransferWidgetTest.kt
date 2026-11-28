package com.eclipsevault.droplet

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.pm.PackageManager
import android.widget.FrameLayout
import android.widget.RemoteViews
import org.xmlpull.v1.XmlPullParser
import android.content.Context
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.eclipsevault.droplet.widget.*
import com.eclipsevault.droplet.core.torrent.TorrentItemUi
import com.eclipsevault.droplet.core.torrent.TorrentState
import com.eclipsevault.droplet.core.torrent.SessionStatsUi
import com.eclipsevault.droplet.ui.theme.AppThemeMode
import com.eclipsevault.droplet.ui.theme.LivingAppearance
import com.eclipsevault.droplet.ui.theme.LivingArtwork
import com.eclipsevault.droplet.ui.theme.livingArtworkPosition
import androidx.compose.ui.graphics.Color
import com.eclipsevault.droplet.ui.theme.contrast
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TransferWidgetTest {
    @Test fun registersThreeSizesWithScheduledRefreshDisabled() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sizes = listOf(CompactTransferWidget::class.java to WidgetSize.COMPACT,
            PinnedTransferWidget::class.java to WidgetSize.PINNED, QueueTransferWidget::class.java to WidgetSize.QUEUE)
        sizes.forEach { (provider, size) ->
            val info = context.packageManager.getReceiverInfo(ComponentName(context, provider), PackageManager.GET_META_DATA)
            assertFalse(info.exported)
            val android = "http://schemas.android.com/apk/res/android"
            requireNotNull(info.loadXmlMetaData(context.packageManager, AppWidgetManager.META_DATA_APPWIDGET_PROVIDER)).use { xml ->
                while (xml.next() != XmlPullParser.START_TAG && xml.eventType != XmlPullParser.END_DOCUMENT) Unit
                assertEquals("appwidget-provider", xml.name)
                assertEquals(0, xml.getAttributeIntValue(android, "updatePeriodMillis", -1))
                assertEquals(3, xml.getAttributeIntValue(android, "resizeMode", 0))
                assertEquals(size.layout, xml.getAttributeResourceValue(android, "initialLayout", 0))
            }
            val layout = RemoteViews(context.packageName, size.layout).apply(context, FrameLayout(context))
            assertNotNull(layout.findViewById<ImageButton>(R.id.widget_config))
            assertNotNull(layout.findViewById<LinearLayout>(R.id.widget_rates))
        }
    }

    @Test fun launcherSizesChooseDifferentLayoutsAndQueueCapacity() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val options = Bundle().apply {
            putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, arrayListOf(SizeF(145f, 146f), SizeF(300f, 420f)))
        }
        val rows = mutableListOf<Int>()
        responsiveWidgetViews(options, WidgetSize.QUEUE) { width, height ->
            rows += widgetLayout(WidgetSize.QUEUE, width, height, 1f).rows
            RemoteViews(context.packageName, R.layout.widget_queue)
        }
        assertEquals(listOf(1, 5), rows)
        assertFalse(widgetLayout(WidgetSize.COMPACT, 118f, 126f, 1f).graph)
        assertTrue(widgetLayout(WidgetSize.COMPACT, 240f, 240f, 1f).graph)
        assertTrue(widgetLayout(WidgetSize.PINNED, 205f, 126f, 1f).ring)
    }

    @Test fun fullRemoteViewsRenderLiveToolsAndProtectPrivateTitles() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val theme = WidgetAppearance(AppThemeMode.DARK, living = LivingAppearance(enabled = true, sceneId = "ember", paletteId = "ember"))
        val palette = widgetPalette(context, theme)
        val items = List(5) { torrent(it.toString(), TorrentState.DOWNLOADING) }
        val snapshot = WidgetSnapshot(true, SessionStatsUi(isRunning = true, activeCount = 5, downloadRateBytes = 4500),
            items, 0L, listOf(WidgetRate(4200, 100), WidgetRate(4500, 200)))
        fun view(size: WidgetSize, width: Float, height: Float) = renderTransferWidget(
            context, 59, size, widgetLayout(size, width, height, 1f), WidgetPreferences(hideTitles = true),
            snapshot, theme, palette, 3, motionAllowed = true
        ).apply(context, FrameLayout(context))
        val compact = view(WidgetSize.COMPACT, 245f, 245f)
        assertEquals(View.VISIBLE, compact.findViewById<ImageView>(R.id.widget_graph).visibility)
        assertEquals("4.39 KiB/s", compact.findViewById<TextView>(R.id.widget_download).text.toString())
        assertEquals("Pause all", compact.findViewById<TextView>(R.id.widget_action_label).text.toString())
        val pinned = view(WidgetSize.PINNED, 235f, 126f)
        assertEquals(View.VISIBLE, pinned.findViewById<FrameLayout>(R.id.widget_ring_group).visibility)
        assertEquals("Torrent 1", pinned.findViewById<TextView>(R.id.widget_row_title).text.toString())
        assertEquals("Pause Torrent 1", pinned.findViewById<ImageButton>(R.id.widget_row_action).contentDescription.toString())
        val queue = view(WidgetSize.QUEUE, 235f, 365f)
        assertEquals(4, queue.findViewById<LinearLayout>(R.id.widget_rows).childCount)
        assertTrue(queue.findViewById<TextView>(R.id.widget_footer).text.startsWith("+1 more"))
    }

    @Test fun widgetPalettesFollowTheAppAndArtworkRespectsReducedMotion() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val lagoon = LivingAppearance(enabled = true, cards = LivingArtwork.LIVE)
        val ember = lagoon.copy(sceneId = "ember", paletteId = "ember")
        val modes = listOf(AppThemeMode.LIGHT, AppThemeMode.DARK, AppThemeMode.BLACK)
        modes.forEach { mode ->
            val first = widgetPalette(context, WidgetAppearance(mode, living = lagoon))
            val second = widgetPalette(context, WidgetAppearance(mode, living = ember))
            assertNotEquals(first.accent, second.accent)
            for (palette in listOf(first, second)) {
                assertTrue(contrast(Color(palette.text), Color(palette.tile)) >= 4.5f)
                assertTrue(contrast(Color(palette.onControl), Color(palette.control)) >= 4.5f)
            }
        }
        assertNotEquals(livingArtworkPosition(lagoon, 0f), livingArtworkPosition(lagoon, 1f))
        val still = lagoon.copy(noMotion = true)
        assertEquals(livingArtworkPosition(still, 0f), livingArtworkPosition(still, 1f))
    }

    @Test fun pinnedWidgetKeepsItsChoiceAndPrivacyIsPerInstance() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val waiting = torrent("a", TorrentState.PAUSED)
        val active = torrent("b", TorrentState.DOWNLOADING)
        val all = listOf(waiting, active)
        assertEquals(listOf(active), widgetRows(all, WidgetSize.PINNED, null))
        assertEquals(listOf(waiting), widgetRows(all, WidgetSize.PINNED, waiting.infoHash))
        assertTrue(widgetRows(all, WidgetSize.PINNED, "missing").isEmpty())
        assertEquals(listOf(active, waiting), widgetRows(all, WidgetSize.QUEUE, null))
        TransferWidgets.save(context, 5, WidgetPreferences(true, waiting.infoHash))
        TransferWidgets.save(context, 6, WidgetPreferences(false, active.infoHash))
        assertEquals("Torrent 1", widgetTitle(waiting.name, 0, TransferWidgets.settings(context, 5).hideTitles))
        assertEquals(active.name, widgetTitle(active.name, 0, TransferWidgets.settings(context, 6).hideTitles))
        TransferWidgets.delete(context, intArrayOf(5))
        assertFalse(TransferWidgets.settings(context, 5).hideTitles)
    }

    private fun torrent(hash: String, state: TorrentState) = TorrentItemUi(hash, "Title " + hash, state, .5f,
        10, 5, 0, 0, 0, 0, 0, 0, 0, 0, 0f, 0, "", false, false)
}
