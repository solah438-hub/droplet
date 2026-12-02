package com.eclipsevault.droplet.ui.screens

import com.eclipsevault.droplet.ui.icons.DropletIcons
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import com.eclipsevault.droplet.ui.icons.DropletIcon as Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.eclipsevault.droplet.DropletApplication
import com.eclipsevault.droplet.core.AppIdentity
import com.eclipsevault.droplet.core.Formatters
import com.eclipsevault.droplet.data.settings.DropletSettings
import com.eclipsevault.droplet.ui.theme.DropletTheme
import com.eclipsevault.droplet.ui.theme.LivingThemeHost
import com.eclipsevault.droplet.ui.theme.livingScreenColor
import kotlinx.coroutines.launch

class UpdatesActivity : ComponentActivity() {
    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as DropletApplication
        val updates = app.appUpdates
        setContent {
            val settings by app.settingsRepository.settingsFlow.collectAsStateWithLifecycle(DropletSettings())
            val state by updates.ui.collectAsStateWithLifecycle()
            val reminders by updates.reminders.collectAsStateWithLifecycle()
            val previewUpdates by updates.previewUpdates.collectAsStateWithLifecycle()
            LaunchedEffect(updates) {
                if (updates.ui.value.release == null) lifecycleScope.launch { updates.check() }
            }
            DropletTheme(settings.themeMode, settings.dynamicColor, settings.livingAppearance) {
                LivingThemeHost(settings.livingAppearance, wallpaperVisible = true) {
                    Scaffold(containerColor = livingScreenColor(), topBar = {
                        TopAppBar(title = { Text("Updates") }, navigationIcon = {
                            IconButton(onClick = { finish() }) {
                                Icon(DropletIcons.ArrowBack, contentDescription = "Back")
                            }
                        })
                    }) { padding ->
                        Column(
                            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp)
                        ) {
                            Text("Droplet ${AppIdentity.VERSION_NAME}", style = MaterialTheme.typography.headlineMedium)
                            Text("Installed version", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            state.release?.let { release ->
                                OneUiSectionCard {
                                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Text("Version ${release.version} is available", style = MaterialTheme.typography.titleLarge)
                                        Text(Formatters.formatBytes(release.size), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        if (release.notes.isNotBlank()) Text(release.notes, style = MaterialTheme.typography.bodyMedium)
                                        if (state.availableApk != null) {
                                            Button(onClick = {
                                                runCatching { updates.installIntent()?.let(::startActivity) }.onFailure {
                                                    Toast.makeText(this@UpdatesActivity, "Android couldn't open the installer", Toast.LENGTH_SHORT).show()
                                                }
                                            }) { Text("Install update") }
                                            Text("If Android asks, allow installs from Droplet and then tap Install update again.")
                                        } else {
                                            Button(
                                                onClick = { lifecycleScope.launch { updates.download() } },
                                                enabled = !state.busy
                                            ) { Text("Download update") }
                                        }
                                    }
                                }
                            }
                            if (state.busy) {
                                val progress = state.progress
                                if (progress == null) {
                                    LinearProgressIndicator(Modifier.fillMaxWidth())
                                    Text("Checking GitHub Releases…")
                                } else {
                                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                                    Text("Downloading and verifying · ${(progress * 100).toInt()}%")
                                }
                            }
                            state.message?.let { Text(it) }
                            OutlinedButton(onClick = { lifecycleScope.launch { updates.check() } }, enabled = !state.busy) {
                                Text("Check for updates")
                            }
                            OneUiSectionCard {
                                Row(
                                    Modifier.fillMaxWidth().padding(18.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Preview updates", style = MaterialTheme.typography.titleMedium)
                                        Text("Include GitHub prereleases when checking for updates.", style = MaterialTheme.typography.bodySmall)
                                    }
                                    Switch(checked = previewUpdates, enabled = !state.busy, onCheckedChange = {
                                        updates.setPreviewUpdates(it)
                                        lifecycleScope.launch { updates.check() }
                                    })
                                }
                            }
                            OneUiSectionCard {
                                Row(
                                    Modifier.fillMaxWidth().padding(18.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Daily reminders", style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            "Check GitHub roughly every 24 hours and notify when an update is available.",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                    Switch(checked = reminders, onCheckedChange = updates::setReminders)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
