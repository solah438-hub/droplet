package com.eclipsevault.droplet.core.desktop

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.io.IOException
import java.net.*
import javax.net.SocketFactory

/** Private bridge to an app-owned tsnet node. Only pinned handoff sockets use this factory. */
class EmbeddedTailnet(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("embedded_tailnet", Context.MODE_PRIVATE)
    private val manager = app.getSystemService(ConnectivityManager::class.java)
    private val worker = java.util.concurrent.Executors.newSingleThreadScheduledExecutor()
    private var child: Process? = null
    private var generation = 0
    val status = MutableStateFlow("Off")
    val login = MutableStateFlow("")
    val enabled = MutableStateFlow(prefs.getBoolean("enabled", false))
    private data class Bridge(val port: Int, val key: ByteArray)
    @Volatile private var bridge: Bridge? = null
    private val watcher = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { worker.execute { restart() } }
        override fun onLost(network: Network) { worker.execute { restart() } }
    }
    init { if (enabled.value) enable(true) }

    fun enable(value: Boolean) {
        enabled.value = value
        prefs.edit().putBoolean("enabled", value).apply()
        worker.execute {
            runCatching { manager?.unregisterNetworkCallback(watcher) }
            if (enabled.value) runCatching { manager?.registerDefaultNetworkCallback(watcher) }
            restart()
        }
    }

    private fun restart() {
        val epoch = ++generation
        bridge = null
        login.value = ""
        child?.destroy()
        child = null
        status.value = if (enabled.value) "Connecting…" else "Off"
        if (!enabled.value) return
        worker.schedule({ if (epoch == generation && enabled.value) launchNode(epoch) },
            650, java.util.concurrent.TimeUnit.MILLISECONDS)
    }

    private fun launchNode(epoch: Int) {
        val binary = File(app.applicationInfo.nativeLibraryDir, "libdropletnode.so")
        if (!binary.canExecute()) { status.value = "Requires a 64-bit ARM phone"; return }
        val network = manager?.activeNetwork
        val link = network?.let { manager?.getLinkProperties(it) }
        if (link == null) { retry(epoch, "Waiting for network"); return }
        try {
            val dir = File(app.noBackupFilesDir, "tailnet").apply { mkdirs() }
            val builder = ProcessBuilder(binary.path, dir.path, link.dnsServers.firstOrNull()?.hostAddress.orEmpty())
            builder.environment()["DROPLET_INTERFACE"] = link.interfaceName.orEmpty()
            builder.environment()["DROPLET_IPS"] = link.linkAddresses.joinToString(",") { it.toString() }
            builder.environment()["HOME"] = dir.path
            builder.environment()["TMPDIR"] = app.cacheDir.path
            val process = builder.start()
            child = process
            kotlin.concurrent.thread(isDaemon = true) { runCatching { process.errorStream.use { stream ->
                val block = ByteArray(4096)
                while (stream.read(block) >= 0) Unit
            } } }
            kotlin.concurrent.thread(isDaemon = true) {
                try {
                    process.inputStream.bufferedReader().useLines { lines ->
                        lines.forEach { line -> worker.execute { if (epoch == generation) report(line) } }
                    }
                } catch (_: IOException) {
                } finally {
                    worker.execute { if (epoch == generation) retry(epoch, "Disconnected • retrying") }
                }
            }
        } catch (_: IOException) { retry(epoch, "Could not start • retrying") }
    }

    private fun retry(epoch: Int, message: String) {
        bridge = null
        login.value = ""
        status.value = message
        worker.schedule({ if (epoch == generation && enabled.value) restart() }, 15, java.util.concurrent.TimeUnit.SECONDS)
    }

    private fun report(line: String) {
        val fields = line.split(' ')
        if (fields.first() == "Bridge") {
            val port = fields.getOrNull(1)?.toIntOrNull() ?: return
            val key = fields.getOrNull(2)?.takeIf { it.matches(Regex("[a-f0-9]{64}")) } ?: return
            bridge = Bridge(port, key.chunked(2).map { it.toInt(16).toByte() }.toByteArray())
            return
        }
        login.value = fields.getOrNull(1)?.takeIf { fields.first() == "Login" && it.startsWith("https://login.tailscale.com/") }.orEmpty()
        status.value = when (fields.first()) {
            "Running" -> "Online • " + fields.getOrNull(1).orEmpty()
            "Login", "NeedsLogin" -> "Sign in to continue"
            "NeedsMachineAuth" -> "Waiting for administrator approval"
            else -> "Connecting…"
        }
    }

    val sockets = object : SocketFactory() {
        override fun createSocket(): Socket = object : Socket(Proxy.NO_PROXY) {
            override fun connect(endpoint: SocketAddress, timeout: Int) {
                val ip = (endpoint as? InetSocketAddress)?.address ?: throw IOException("Missing PC address")
                if (endpoint.port != 46328 || !isTailnetDesktopIpv4(ip.hostAddress.orEmpty())) throw IOException("Invalid PC endpoint")
                val local = bridge?.takeIf { enabled.value } ?: throw SocketException("Enable built-in Tailscale and sign in")
                super.connect(InetSocketAddress("127.0.0.1", local.port), timeout)
                getOutputStream().write(local.key + ip.address)
            }
        }
        override fun createSocket(h: String, p: Int) = createSocket().apply { connect(InetSocketAddress(h,p),5000) }
        override fun createSocket(h: InetAddress, p: Int) = createSocket().apply { connect(InetSocketAddress(h,p),5000) }
        override fun createSocket(h: String, p: Int, l: InetAddress, lp: Int): Socket = throw IOException("Unsupported binding")
        override fun createSocket(h: InetAddress, p: Int, l: InetAddress, lp: Int): Socket = throw IOException("Unsupported binding")
    }
}
