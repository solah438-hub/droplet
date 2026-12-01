package com.eclipsevault.droplet.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eclipsevault.droplet.DropletApplication
import com.eclipsevault.droplet.data.settings.DropletSettings
import com.eclipsevault.droplet.ui.theme.DropletTheme
import com.eclipsevault.droplet.ui.theme.LivingThemeHost
import com.eclipsevault.droplet.ui.theme.livingScreenColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class WidgetSettingsActivity : ComponentActivity() {
    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val size = TransferWidgets.size(this, id)
        if (size == null) {
            finish()
            return
        }
        val app = application as DropletApplication
        val initial = TransferWidgets.settings(this, id)
        setContent {
            val settings by app.settingsRepository.settingsFlow.collectAsStateWithLifecycle(DropletSettings())
            DropletTheme(settings.themeMode, settings.dynamicColor, settings.livingAppearance) {
                val queue by app.torrentRepository.observeTorrents().collectAsStateWithLifecycle(emptyList())
                var hideTitles by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(initial.hideTitles) }
                var pin by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(initial.pinnedHash) }
                var applying by remember { mutableStateOf(false) }
                val scope = rememberCoroutineScope()
                LivingThemeHost(settings.livingAppearance, wallpaperVisible = true) {
                    Scaffold(containerColor = livingScreenColor(), topBar = {
                        TopAppBar(title = { Text(size.caption) }, actions = {
                            TextButton(enabled = !applying, onClick = {
                                applying = true
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        TransferWidgets.save(app, id, WidgetPreferences(hideTitles, pin))
                                        TransferWidgets.refresh(app, intArrayOf(id), size)
                                    }
                                    setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
                                    finish()
                                }
                            }) { Text("Apply") }
                        })
                    }) { insets ->
                        LazyColumn(Modifier.fillMaxSize().padding(insets), contentPadding = PaddingValues(16.dp)) {
                            item {
                                Text("Matches Droplet’s appearance, including Living Theme. Resize it on your home screen to reveal more detail.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(bottom = 14.dp))
                            }
                            if (size.rows > 0) {
                                item {
                                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text("Hide torrent titles", style = MaterialTheme.typography.titleMedium)
                                            Text("Use numbered torrent labels on the home screen.", style = MaterialTheme.typography.bodySmall)
                                        }
                                        Switch(checked = hideTitles, onCheckedChange = { hideTitles = it })
                                    }
                                }
                            } else {
                                item { Text("Shows aggregate transfer speeds and active counts.") }
                            }
                            if (size == WidgetSize.PINNED) {
                                item {
                                    Text("Torrent to display", Modifier.padding(top = 14.dp), style = MaterialTheme.typography.titleMedium)
                                    PinChoice("Follow the active torrent", pin == null) { pin = null }
                                }
                                items(queue, key = { it.infoHash }) { item ->
                                    PinChoice(item.name, pin == item.infoHash) { pin = item.infoHash }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PinChoice(title: String, selected: Boolean, choose: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = choose).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, null, modifier = Modifier.padding(horizontal = 10.dp))
        Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
