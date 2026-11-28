package com.eclipsevault.droplet

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.pm.PackageManager
import android.widget.FrameLayout
import android.widget.RemoteViews
import org.xmlpull.v1.XmlPullParser
import android.content.Context
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.eclipsevault.droplet.widget.*
import com.eclipsevault.droplet.core.torrent.TorrentItemUi
import com.eclipsevault.droplet.core.torrent.TorrentState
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
                assertEquals(size.layout, xml.getAttributeResourceValue(android, "initialLayout", 0))
            }
            val layout = RemoteViews(context.packageName, size.layout).apply(context, FrameLayout(context))
            assertNotNull(layout.findViewById<TextView>(R.id.widget_config))
            assertNotNull(layout.findViewById<TextView>(R.id.widget_rates))
        }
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
