package com.eclipsevault.droplet.ui.screens

import com.eclipsevault.droplet.ui.icons.DropletIcons
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.ui.Alignment
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import com.eclipsevault.droplet.ui.icons.DropletIcon as Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.eclipsevault.droplet.DropletApplication
import com.eclipsevault.droplet.core.desktop.readTailnetPairingQr
import com.eclipsevault.droplet.core.desktop.parseTailnetDesktopAddress
import com.eclipsevault.droplet.data.settings.DropletSettings
import com.eclipsevault.droplet.ui.theme.DropletTheme
import com.eclipsevault.droplet.ui.theme.LivingThemeHost
import com.eclipsevault.droplet.ui.theme.livingScreenColor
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
            val connected by desktop.connected.collectAsStateWithLifecycle()
            val retryStatus by desktop.retryMessage.collectAsStateWithLifecycle()
            var paired by remember { mutableStateOf(desktop.isPaired) }
            var address by remember { mutableStateOf(desktop.address) }
            var internetAddress by remember { mutableStateOf(desktop.directAddress) }
            var tailnetAddress by remember { mutableStateOf(desktop.tailnetAddress) }
            var token by remember { mutableStateOf("") }
            var error by remember { mutableStateOf<String?>(null) }
            var busy by remember { mutableStateOf(false) }
            var testingDirect by remember { mutableStateOf(false) }
            var directTestResult by remember { mutableStateOf<String?>(null) }
            var directTestPassed by remember { mutableStateOf(false) }
            var testingTailnet by remember { mutableStateOf(false) }
            var tailnetResult by remember { mutableStateOf<String?>(null) }
            var tailnetTestPassed by remember { mutableStateOf(false) }
            var scanPairingCode by remember { mutableStateOf(false) }
            var scanTailnetCode by remember { mutableStateOf(false) }
            var reviewTailnet by remember { mutableStateOf(false) }
            var scannedAddress by remember { mutableStateOf("") }
            var scannedToken by remember { mutableStateOf("") }
            var editConnection by remember { mutableStateOf(false) }
            var pastePairingLink by remember { mutableStateOf(false) }
            var pairingLink by remember { mutableStateOf("") }
            val connect: (String?) -> Unit = { qr ->
                busy = true
                error = null
                lifecycleScope.launch {
                    try {
                        when {
                            qr != null -> desktop.pairFromQr(qr)
                            reviewTailnet -> desktop.pair(parseTailnetDesktopAddress(scannedAddress).toString(), scannedToken)
                            paired -> desktop.reconnectAt(address)
                            else -> desktop.pair(address, token)
                        }
                        address = desktop.address
                        internetAddress = desktop.directAddress
                        tailnetAddress = desktop.tailnetAddress
                        token = ""
                        scannedToken = ""
                        reviewTailnet = false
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
            LaunchedEffect(paired, busy, editConnection, testingDirect, testingTailnet, reviewTailnet) {
                if (!paired || busy || editConnection || testingDirect || testingTailnet || reviewTailnet) return@LaunchedEffect
                lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                    while (true) {
                        try {
                            desktop.poll()
                            error = null
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            error = failure.message
                        }
                        delay(5_000)
                    }
                }
            }
            DropletTheme(settings.themeMode, settings.dynamicColor, settings.livingAppearance) {
                LivingThemeHost(settings.livingAppearance, wallpaperVisible = true) {
                    Scaffold(containerColor = livingScreenColor(), topBar = {
                        TopAppBar(title = { Text("Desktop handoff") }, navigationIcon = {
                            IconButton(onClick = { finish() }) {
                                Icon(DropletIcons.ArrowBack, contentDescription = "Back")
                            }
                        })
                    }) { padding ->
                        Column(
                            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            val node = desktop.embedded
                            val enabled by node.enabled.collectAsStateWithLifecycle()
                            val status by node.status.collectAsStateWithLifecycle()
                            val login by node.login.collectAsStateWithLifecycle()
                            Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                                Column(Modifier.fillMaxWidth().animateContentSize().padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("Built-in Tailscale", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                                        Switch(checked = enabled, onCheckedChange = node::enable)
                                    }
                                    Text("Control Droplet PC from anywhere. Sign in on both devices, choose the same tailnet and scan the PC’s QR once.",
                                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (enabled) {
                                        androidx.compose.animation.Crossfade(status, label = "tailnet_state") {
                                            Text(it, color = MaterialTheme.colorScheme.primary)
                                        }
                                        if (login.isNotEmpty()) Button(onClick = {
                                            runCatching { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(login))) }
                                                .onFailure { error = "Open a browser to sign in to Tailscale." }
                                        }) { Text("Sign in to Tailscale") }
                                    }
                                }
                            }
                            if (enabled) OutlinedButton(onClick = { scanTailnetCode = true }, enabled = !busy && !testingTailnet && !testingDirect) {
                                Text("Scan Tailscale QR")
                            }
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
                                    error = null
                                    directTestResult = null
                                    internetAddress = ""
                                    tailnetResult = null
                                    tailnetAddress = ""
                                }, enabled = !busy && !testingDirect && !testingTailnet) { Text("Disconnect") }
                                Text(if (connected) "Connected. View and control PC transfers on the Torrents home screen." else retryStatus ?: "Checking Droplet PC…")
                                if (!connected) TextButton(onClick = {
                                    lifecycleScope.launch {
                                        try { desktop.retryNow(); error = null }
                                        catch (cancelled: CancellationException) { throw cancelled }
                                        catch (failure: Exception) { error = failure.message }
                                    }
                                }) { Text("Retry now") }
                                if (desktop.canUpdateAddress) {
                                    if (enabled) {
                                    Text("Paired tailnet address", style = MaterialTheme.typography.titleMedium)
                                    Text("Use the same Tailscale network on both devices. In Droplet PC, open Mobile pairing, enable built-in Tailscale, and copy its address here.")
                                    OutlinedTextField(
                                        tailnetAddress, { tailnetAddress = it }, label = { Text("PC Tailscale HTTPS address") },
                                        singleLine = true, enabled = !testingTailnet, modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedButton(onClick = {
                                        testingTailnet = true
                                        tailnetResult = null
                                        lifecycleScope.launch {
                                            try {
                                                desktop.setTailnetAddress(tailnetAddress)
                                                tailnetAddress = desktop.tailnetAddress
                                                desktop.testTailnetAccess()
                                                tailnetTestPassed = true
                                                tailnetResult = "Connected to your paired PC over Tailscale."
                                            } catch (cancelled: CancellationException) {
                                                throw cancelled
                                            } catch (failure: Exception) {
                                                tailnetTestPassed = false
                                                tailnetResult = failure.message ?: "Could not reach the PC over Tailscale."
                                            } finally {
                                                testingTailnet = false
                                            }
                                        }
                                    }, enabled = !busy && !testingTailnet && !testingDirect && !editConnection && tailnetAddress.isNotBlank()) {
                                        Text(if (testingTailnet) "Testing Tailscale…" else "Save and test Tailscale address")
                                    }
                                    if (desktop.tailnetAddress.isNotBlank()) {
                                        TextButton(onClick = {
                                            desktop.setTailnetAddress("")
                                            tailnetAddress = ""
                                            tailnetResult = null
                                        }, enabled = !testingTailnet) { Text("Remove Tailscale address") }
                                    }
                                    tailnetResult?.let {
                                        Text(it, color = if (tailnetTestPassed) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error)
                                    }
                                    }
                                    Text("Internet access", style = MaterialTheme.typography.titleMedium)
                                    Text("Enable Internet access in Droplet PC and enter its public HTTPS address here. Test with Wi-Fi off to verify it from outside your PC’s network.")
                                    OutlinedTextField(
                                        internetAddress, { internetAddress = it }, label = { Text("PC internet HTTPS address") },
                                        singleLine = true, enabled = !testingDirect, modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedButton(onClick = {
                                        testingDirect = true
                                        directTestResult = null
                                        lifecycleScope.launch {
                                            try {
                                                desktop.setDirectAddress(internetAddress)
                                                internetAddress = desktop.directAddress
                                                desktop.testDirectAccess()
                                                directTestPassed = true
                                                directTestResult = "Connected to the PC through its internet address."
                                            } catch (cancelled: CancellationException) {
                                                throw cancelled
                                            } catch (failure: Exception) {
                                                directTestPassed = false
                                                directTestResult = failure.message ?: "Could not reach the PC over the internet."
                                            } finally {
                                                testingDirect = false
                                            }
                                        }
                                    }, enabled = !busy && !testingDirect && !testingTailnet && !editConnection && internetAddress.isNotBlank()) {
                                        Text(if (testingDirect) "Testing internet access…" else "Save and test internet address")
                                    }
                                    if (desktop.directAddress.isNotBlank()) {
                                        TextButton(onClick = {
                                            desktop.setDirectAddress("")
                                            internetAddress = ""
                                            directTestResult = null
                                        }, enabled = !testingDirect) { Text("Remove internet address") }
                                    }
                                    directTestResult?.let {
                                        Text(it, color = if (directTestPassed) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error)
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
                }
                if (scanTailnetCode) {
                    QrScannerDialog(
                        onQrDecoded = { payload ->
                            scanTailnetCode = false
                            try {
                                val credentials = readTailnetPairingQr(payload)
                                scannedAddress = credentials.first
                                scannedToken = credentials.second
                                error = null
                                reviewTailnet = true
                            } catch (failure: IllegalArgumentException) {
                                error = failure.message
                            }
                        },
                        onDismiss = { scanTailnetCode = false },
                        title = "Scan Tailscale QR",
                        instruction = "On Droplet PC, open Mobile pairing, enable built-in Tailscale, then Show Tailscale QR.",
                        accepts = { it.startsWith("droplet://desktop?v=4&") }
                    )
                }
                if (reviewTailnet) {
                    val cancelReview = {
                        reviewTailnet = false
                        scannedToken = ""
                        scannedAddress = ""
                        error = null
                    }
                    AlertDialog(
                        onDismissRequest = { if (!busy) cancelReview() },
                        title = { Text("Connect over Tailscale") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Review the address and token from your PC. Both devices need to be on the same tailnet.")
                                OutlinedTextField(scannedAddress, { scannedAddress = it },
                                    label = { Text("PC Tailscale HTTPS address") }, singleLine = true, enabled = !busy)
                                OutlinedTextField(scannedToken, { scannedToken = it },
                                    label = { Text("Access token") }, singleLine = true, enabled = !busy,
                                    visualTransformation = PasswordVisualTransformation())
                                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                            }
                        },
                        confirmButton = {
                            Button(onClick = { connect(null) },
                                enabled = !busy && scannedAddress.isNotBlank() && scannedToken.isNotBlank()) {
                                Text(if (busy) "Connecting…" else "Connect desktop")
                            }
                        },
                        dismissButton = { TextButton(onClick = cancelReview, enabled = !busy) { Text("Cancel") } }
                    )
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
