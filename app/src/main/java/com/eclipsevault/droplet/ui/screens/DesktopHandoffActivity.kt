package com.eclipsevault.droplet.ui.screens

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.eclipsevault.droplet.DropletApplication
import com.eclipsevault.droplet.core.desktop.DesktopJob
import com.eclipsevault.droplet.core.desktop.DesktopJobAction
import com.eclipsevault.droplet.core.Formatters
import com.eclipsevault.droplet.data.settings.DropletSettings
import com.eclipsevault.droplet.ui.theme.DropletTheme
import com.eclipsevault.droplet.ui.theme.LivingThemeHost
import com.eclipsevault.droplet.ui.theme.livingScreenColor
import com.eclipsevault.droplet.ui.components.QrScannerDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class DesktopHandoffActivity : ComponentActivity() {
    @OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as DropletApplication
        val desktop = app.desktopHandoff
        setContent {
            val settings by app.settingsRepository.settingsFlow.collectAsStateWithLifecycle(DropletSettings())
            val scope by desktop.queueScope.collectAsStateWithLifecycle()
            val connected by desktop.connected.collectAsStateWithLifecycle()
            var paired by remember { mutableStateOf(desktop.isPaired) }
            var address by remember { mutableStateOf(desktop.address) }
            var token by remember { mutableStateOf("") }
            var jobs by remember { mutableStateOf<List<DesktopJob>>(emptyList()) }
            var error by remember { mutableStateOf<String?>(null) }
            var busy by remember { mutableStateOf(false) }
            var scanPairingCode by remember { mutableStateOf(false) }
            var editConnection by remember { mutableStateOf(false) }
            var pastePairingLink by remember { mutableStateOf(false) }
            var pairingLink by remember { mutableStateOf("") }
            var stopTarget by remember { mutableStateOf<DesktopJob?>(null) }
            var actionError by remember { mutableStateOf<String?>(null) }
            val control: (DesktopJob, DesktopJobAction) -> Unit = { job, action ->
                busy = true
                actionError = null
                lifecycleScope.launch {
                    try {
                        desktop.control(job.id, action)
                        jobs = desktop.jobs()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        jobs = try {
                            desktop.jobs()
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            emptyList()
                        }
                        actionError = failure.message
                    } finally {
                        busy = false
                    }
                }
            }
            val connect: (String?) -> Unit = { qr ->
                busy = true
                error = null
                lifecycleScope.launch {
                    try {
                        jobs = when {
                            qr != null -> desktop.pairFromQr(qr)
                            paired -> desktop.reconnectAt(address)
                            else -> desktop.pair(address, token)
                        }
                        address = desktop.address
                        token = ""
                        paired = true
                        editConnection = false
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        jobs = emptyList()
                        error = failure.message
                    } finally {
                        busy = false
                    }
                }
            }
            LaunchedEffect(paired, busy, editConnection) {
                if (!paired || busy || editConnection) return@LaunchedEffect
                while (true) {
                    try {
                        jobs = desktop.jobs()
                        error = null
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        jobs = emptyList()
                        error = failure.message
                    }
                    delay(if (error == null) 3_000 else 10_000)
                }
            }
            DropletTheme(settings.themeMode, settings.dynamicColor, settings.livingAppearance) {
                LivingThemeHost(settings.livingAppearance, wallpaperVisible = true) {
                    Scaffold(containerColor = livingScreenColor(), topBar = {
                        TopAppBar(title = { Text("Desktop handoff") }, navigationIcon = {
                            IconButton(onClick = { finish() }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                            }
                        })
                    }) { padding ->
                        Column(
                            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            if (paired) {
                                Text("Paired desktop", style = MaterialTheme.typography.titleLarge)
                                Text(desktop.address, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (editConnection) {
                                    OutlinedTextField(
                                        address, { address = it }, label = { Text("Updated desktop HTTPS address") },
                                        singleLine = true, modifier = Modifier.fillMaxWidth()
                                    )
                                    Button(onClick = { connect(null) }, enabled = !busy && address.isNotBlank()) {
                                        Text(if (busy) "Connecting…" else "Reconnect")
                                    }
                                } else if (desktop.canUpdateAddress) {
                                    OutlinedButton(onClick = { editConnection = true }, enabled = !busy) {
                                        Text("Update PC address")
                                    }
                                }
                                OutlinedButton(onClick = {
                                    desktop.unpair()
                                    paired = false
                                    editConnection = false
                                    jobs = emptyList()
                                    error = null
                                }, enabled = !busy) { Text("Disconnect") }
                                Text("Desktop transfers", style = MaterialTheme.typography.titleMedium)
                                if (connected && scope == null) {
                                    Text("Update Droplet PC to view and control transfers here.")
                                } else if (scope != null && jobs.isEmpty()) {
                                    Text(if (scope == "all") "No desktop transfers yet." else "Torrents you send to this PC will appear here.")
                                }
                                if (scope == "all") Text("This device has access to the full PC queue.")
                                jobs.takeIf { scope != null }.orEmpty().forEach { job ->
                                    OneUiSectionCard {
                                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(job.name, style = MaterialTheme.typography.titleSmall)
                                            val progress = job.progress.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f
                                            Text("${job.state} · ${(progress * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                                            LinearProgressIndicator(
                                                progress = { progress },
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            val down = job.downloadBytesPerSecond
                                            val up = job.uploadBytesPerSecond
                                            if (down != null && up != null) {
                                                Text("↓ ${Formatters.formatSpeed(down)}    ↑ ${Formatters.formatSpeed(up)}",
                                                    style = MaterialTheme.typography.bodySmall)
                                            }
                                            job.message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                val paused = job.state == "Paused"
                                                OutlinedButton(
                                                    onClick = { control(job, if (paused) DesktopJobAction.Resume else DesktopJobAction.Pause) },
                                                    enabled = !busy && connected
                                                ) { Text(if (paused) "Resume" else "Pause") }
                                                TextButton(onClick = { stopTarget = job }, enabled = !busy && connected) {
                                                    Text("Stop", color = MaterialTheme.colorScheme.error)
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                Text("Connect a desktop or NAS", style = MaterialTheme.typography.headlineSmall)
                                Text("Open Mobile pairing in Droplet for Windows and allow local network access there. Keep both devices on the same network.")
                                Button(onClick = { scanPairingCode = true }, enabled = !busy) { Text("Scan desktop QR") }
                                TextButton(onClick = { pastePairingLink = true }, enabled = !busy) { Text("Paste pairing link") }
                                Text("For manual pairing, copy the desktop HTTPS address and the full access token from the PC.")
                                OutlinedTextField(
                                    address, { address = it }, label = { Text("Desktop HTTPS address") },
                                    singleLine = true, modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    token, { token = it }, label = { Text("Access token") },
                                    singleLine = true, visualTransformation = PasswordVisualTransformation(),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    onClick = { connect(null) },
                                    enabled = !busy && address.isNotBlank() && token.isNotBlank()
                                ) { Text(if (busy) "Connecting…" else "Connect desktop") }
                            }
                            (actionError ?: error)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
                if (scanPairingCode) {
                    QrScannerDialog(
                        onQrDecoded = { payload -> scanPairingCode = false; connect(payload) },
                        onDismiss = { scanPairingCode = false },
                        title = "Scan desktop pairing code",
                        instruction = "Center the full QR code in the frame. Tap the code to focus or use 2× zoom.",
                        accepts = { it.startsWith("droplet://desktop?", ignoreCase = false) }
                    )
                }
                stopTarget?.let { job ->
                    AlertDialog(
                        onDismissRequest = { stopTarget = null },
                        title = { Text("Stop desktop transfer?") },
                        text = { Text("${job.name} will be removed from the PC queue. Downloaded files will be kept.") },
                        confirmButton = {
                            Button(onClick = {
                                stopTarget = null
                                control(job, DesktopJobAction.Stop)
                            }, enabled = connected && !busy) { Text("Stop transfer") }
                        },
                        dismissButton = { TextButton(onClick = { stopTarget = null }) { Text("Cancel") } }
                    )
                }
                if (pastePairingLink) {
                    AlertDialog(
                        onDismissRequest = { pastePairingLink = false; pairingLink = "" },
                        title = { Text("Paste pairing link") },
                        text = {
                            OutlinedTextField(
                                pairingLink, { pairingLink = it }, label = { Text("Pairing link from Windows") },
                                singleLine = true, modifier = Modifier.fillMaxWidth()
                            )
                        },
                        confirmButton = {
                            Button(onClick = {
                                val link = pairingLink.trim()
                                pastePairingLink = false
                                pairingLink = ""
                                connect(link)
                            }, enabled = pairingLink.trim().startsWith("droplet://desktop?")) { Text("Connect") }
                        },
                        dismissButton = {
                            TextButton(onClick = { pastePairingLink = false; pairingLink = "" }) { Text("Cancel") }
                        }
                    )
                }
            }
        }
    }
}
