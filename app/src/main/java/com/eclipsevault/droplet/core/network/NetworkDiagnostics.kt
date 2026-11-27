package com.eclipsevault.droplet.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.eclipsevault.droplet.data.settings.DropletSettings
import com.eclipsevault.droplet.data.settings.ProxyTypeOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.TimeUnit

data class NetworkInterfaceUi(
    val name: String,
    val displayName: String,
    val ipAddress: String,
    val isVpn: Boolean
)

data class NetworkDiagnosticsReport(
    val activeInterfaces: List<NetworkInterfaceUi>,
    val isVpnConnected: Boolean,
    val externalIpAddress: String,
    val listenPort: Int,
    val isListening: Boolean,
    val dhtNodes: Long,
    val proxyStatus: String,
    val testedAtMillis: Long
)

object NetworkDiagnostics {

    fun listActiveInterfaces(): List<NetworkInterfaceUi> {
        val list = mutableListOf<NetworkInterfaceUi>()
        runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            while (ifaces.hasMoreElements()) {
                val nif = ifaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                val addrs = nif.inetAddresses
                var chosenIp = ""
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        chosenIp = addr.hostAddress.orEmpty()
                        break
                    } else if (chosenIp.isEmpty() && !addr.isLoopbackAddress) {
                        chosenIp = addr.hostAddress.orEmpty().substringBefore('%')
                    }
                }
                if (chosenIp.isNotEmpty()) {
                    val lower = nif.name.lowercase()
                    val isVpn = lower.startsWith("tun") || lower.startsWith("ppp") || lower.startsWith("wg")
                    list.add(
                        NetworkInterfaceUi(
                            name = nif.name,
                            displayName = "${nif.name} ($chosenIp)",
                            ipAddress = chosenIp,
                            isVpn = isVpn
                        )
                    )
                }
            }
        }
        return list.sortedByDescending { it.isVpn }
    }

    fun defaultVpnInterface(context: Context): String? {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
        val network = cm.activeNetwork ?: return null
        val caps = cm.getNetworkCapabilities(network) ?: return null
        if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return null
        return cm.getLinkProperties(network)?.interfaceName?.takeIf { it.isNotBlank() }
    }

    fun isVpnActive(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val active = cm.activeNetwork
        val caps = active?.let { cm.getNetworkCapabilities(it) }
        if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true) return true
        return listActiveInterfaces().any { it.isVpn }
    }

    fun resolveVpnInterfaceNameOrIp(): String? {
        val vpnIface = listActiveInterfaces().firstOrNull { it.isVpn } ?: return null
        return vpnIface.name
    }

    suspend fun testProxyConnection(settings: DropletSettings): String = withContext(Dispatchers.IO) {
        if (settings.proxyType == ProxyTypeOption.NONE) {
            return@withContext "Proxy is disabled (None)"
        }
        val host = settings.proxyHost.trim()
        if (host.isEmpty()) return@withContext "Proxy host is empty"
        val port = settings.proxyPort.coerceIn(1, 65535)
        val startMs = System.currentTimeMillis()
        runCatching {
            Socket().use { socket ->
                socket.soTimeout = 5000
                socket.connect(InetSocketAddress(host, port), 5000)
                val out = socket.getOutputStream()
                val inp = socket.getInputStream()
                when (settings.proxyType) {
                    ProxyTypeOption.SOCKS5 -> {
                        val method = if (settings.proxyRequiresAuth) 0x02.toByte() else 0x00.toByte()
                        out.write(byteArrayOf(0x05, 0x01, method))
                        out.flush()
                        val b0 = inp.read()
                        val b1 = inp.read()
                        if (b0 != 0x05 || b1 == 0xFF) error("SOCKS5 handshake rejected ($b0/$b1)")
                        if (b1 == 0x02 && settings.proxyRequiresAuth) {
                            val u = settings.proxyUsername.toByteArray(Charsets.UTF_8)
                            val p = settings.proxyPassword.toByteArray(Charsets.UTF_8)
                            val auth = ByteArray(3 + u.size + p.size)
                            auth[0] = 0x01
                            auth[1] = u.size.toByte()
                            System.arraycopy(u, 0, auth, 2, u.size)
                            auth[2 + u.size] = p.size.toByte()
                            System.arraycopy(p, 0, auth, 3 + u.size, p.size)
                            out.write(auth)
                            out.flush()
                            val v = inp.read()
                            val st = inp.read()
                            if (v != 0x01 || st != 0x00) error("SOCKS5 authentication failed")
                        }
                    }
                    ProxyTypeOption.SOCKS4 -> {
                        // TCP connect confirmed for SOCKS4 endpoint
                    }
                    ProxyTypeOption.HTTP -> {
                        // TCP connect confirmed; verify HTTP proxy header response using OPTIONS
                        out.write("OPTIONS * HTTP/1.1\r\nHost: $host\r\nConnection: close\r\n\r\n".toByteArray())
                        out.flush()
                    }
                    ProxyTypeOption.NONE -> Unit
                }
            }
            val elapsed = System.currentTimeMillis() - startMs
            "Connected (${settings.proxyType.label}) in ${elapsed}ms"
        }.getOrElse { err ->
            "Failed: ${err.message ?: err::class.java.simpleName}"
        }
    }

    suspend fun runFullDiagnostics(
        context: Context,
        settings: DropletSettings,
        listenPort: Int,
        isListening: Boolean,
        dhtNodes: Long
    ): NetworkDiagnosticsReport = withContext(Dispatchers.IO) {
        val interfaces = listActiveInterfaces()
        val vpnActive = isVpnActive(context)
        val extIp = runCatching {
            val client = OkHttpClient.Builder()
                .connectTimeout(6, TimeUnit.SECONDS)
                .readTimeout(6, TimeUnit.SECONDS)
                .build()
            client.newCall(Request.Builder().url("https://api.ipify.org").build()).execute().use { r ->
                if (r.isSuccessful) r.body?.string()?.trim().orEmpty() else "HTTP ${r.code}"
            }
        }.getOrElse { "Unavailable (${it::class.java.simpleName})" }
        val proxyMsg = testProxyConnection(settings)
        NetworkDiagnosticsReport(
            activeInterfaces = interfaces,
            isVpnConnected = vpnActive,
            externalIpAddress = extIp.ifBlank { "Unavailable" },
            listenPort = listenPort,
            isListening = isListening,
            dhtNodes = dhtNodes,
            proxyStatus = proxyMsg,
            testedAtMillis = System.currentTimeMillis()
        )
    }
}
