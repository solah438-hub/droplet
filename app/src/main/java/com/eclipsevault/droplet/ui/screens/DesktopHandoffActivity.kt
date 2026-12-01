package com.eclipsevault.droplet.ui.screens

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import com.eclipsevault.droplet.core.Formatters
import com.eclipsevault.droplet.data.settings.DropletSettings
import com.eclipsevault.droplet.ui.theme.DropletTheme
import com.eclipsevault.droplet.ui.components.QrScannerDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class DesktopHandoffActivity : ComponentActivity() {
    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as DropletApplication
        val desktop = app.desktopHandoff
        setContent {
            val settings by app.settingsRepository.settingsFlow.collectAsStateWithLifecycle(DropletSettings())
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
                        error = failure.message
                    }
                    delay(if (error == null) 3_000 else 10_000)
                }
            }
            DropletTheme(settings.themeMode, settings.dynamicColor, settings.livingAppearance) {
                Scaffold(topBar = {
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
                            if (jobs.isEmpty()) Text("No desktop transfers yet.")
                            jobs.forEach { job ->
                                OneUiSectionCard {
                                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(job.name, style = MaterialTheme.typography.titleSmall)
                                        Text(job.state, style = MaterialTheme.typography.bodySmall)
                                        LinearProgressIndicator(
                                            progress = { job.progress.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        val down = job.downloadBytesPerSecond
                                        val up = job.uploadBytesPerSecond
                                        if (down != null && up != null) {
                                            Text("↓ ${Formatters.formatSpeed(down)}    ↑ ${Formatters.formatSpeed(up)}",
                                                style = MaterialTheme.typography.bodySmall)
                                        }
                                        job.message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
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
                        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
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
