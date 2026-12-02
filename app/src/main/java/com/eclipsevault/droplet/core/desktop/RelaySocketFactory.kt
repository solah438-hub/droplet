package com.eclipsevault.droplet.core.desktop

import kotlinx.serialization.Serializable
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketAddress
import java.net.ProtocolException
import java.net.UnknownHostException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.SocketFactory
import javax.net.ssl.SSLException
import kotlin.concurrent.thread

internal class RelayConnectionException(
    message: String,
    cause: Throwable? = null,
    val status: Int? = null
) : IOException(message, cause)

internal fun relayFailure(status: Int?, cause: Throwable? = null): RelayConnectionException {
    val message = when (status) {
        401, 404 -> "The relay rejected the saved connection. Open Desktop handoff on the PC’s Wi-Fi to sync it again."
        429 -> "The PC has too many remote connections. Wait a moment and retry."
        503 -> "The relay is reachable, but Droplet PC is offline. Check Mobile pairing on Windows for relay status."
        else -> "The phone could not reach the Droplet relay. Check its internet connection and retry."
    }
    return RelayConnectionException(message, cause, status)
}

@Serializable
internal data class RelayRoute(val origin: String, val route: String, val phone: String) {
    fun phoneUrl(transport: String = "phone"): HttpUrl {
        val hostedOrigin = if (origin.trimEnd('/') == "https://droplet-relay-562aed74.roplet.workers.dev")
            "https://droplet-pc-relay-562aed74.pages.dev" else origin
        val url = requireNotNull(hostedOrigin.toHttpUrlOrNull())
        require(url.isHttps && url.username.isEmpty() && url.password.isEmpty() &&
            url.encodedPath == "/" && url.query == null && url.fragment == null &&
            route.matches(Regex("[a-f0-9]{32}")) && phone.matches(Regex("[A-Za-z0-9_-]{43}")))
        return url.newBuilder().addPathSegments("v1/rooms").addPathSegment(route).addPathSegment(transport).build()
    }
}

/** Feeds an ordinary, independently pinned OkHttp TLS session through an outer relay WebSocket. */
internal class RelaySocketFactory(
    private val outer: OkHttpClient,
    private val route: RelayRoute,
    private val preferHttps: Boolean,
    private val androidHttps: RelayHttpTransport?,
    private val browserHttps: RelayHttpTransport?
) : SocketFactory() {
    private val standardHttps = OkHttpRelayTransport(outer)
    override fun createSocket(): Socket = object : Socket() {
        override fun connect(endpoint: SocketAddress, timeout: Int) {
            if (endpoint !is InetSocketAddress || !endpoint.address.isLoopbackAddress) {
                throw IOException("Unexpected relay destination")
            }
            val loopback = InetAddress.getByName("127.0.0.1")
            val pipe = ServerSocket()
            try {
                pipe.bind(InetSocketAddress(loopback, 0), 1)
                pipe.soTimeout = 2000
                super.connect(InetSocketAddress(loopback, pipe.localPort), timeout)
                val peer = pipe.accept()
                if (!peer.inetAddress.isLoopbackAddress || peer.port != localPort) {
                    peer.close()
                    throw IOException("Unexpected local relay connection")
                }
                if (preferHttps) {
                    try {
                        openHttps(peer)
                        return
                    } catch (failed: IOException) {
                        // A relay which predates the HTTPS transport can still serve WebSockets.
                        if (failed !is RelayConnectionException || failed.status != 404) {
                            peer.close()
                            throw failed
                        }
                    }
                }
                val request = Request.Builder().url(route.phoneUrl())
                    .header("Authorization", "Bearer ${route.phone}").build()
                val stream = Stream(peer)
                val webSocket = try { outer.newWebSocket(request, stream) }
                catch (failure: Exception) { peer.close(); throw failure }
                try {
                    stream.ready.get(if (timeout > 0) timeout.toLong().coerceAtMost(8_000) else 8_000, TimeUnit.MILLISECONDS)
                } catch (failed: Exception) {
                    webSocket.cancel()
                    peer.close()
                    throw when (failed) {
                        is ExecutionException -> failed.cause as? IOException
                            ?: RelayConnectionException("Could not open the Droplet relay connection.", failed)
                        is TimeoutException -> RelayConnectionException("The phone timed out reaching the Droplet relay. Check its internet connection.", failed)
                        is InterruptedException -> {
                            Thread.currentThread().interrupt()
                            IOException("The relay connection was interrupted.", failed)
                        }
                        else -> failed
                    }
                }
            } catch (failure: Exception) {
                close()
                throw failure
            } finally {
                pipe.close()
            }
        }
    }

    override fun createSocket(host: String, port: Int): Socket = error("Use an unconnected relay socket")
    override fun createSocket(host: InetAddress, port: Int): Socket = error("Use an unconnected relay socket")
    override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket =
        error("Use an unconnected relay socket")
    override fun createSocket(address: InetAddress, port: Int, local: InetAddress, localPort: Int): Socket =
        error("Use an unconnected relay socket")

    private fun openHttps(peer: Socket) {
        val attempts = listOfNotNull(
            browserHttps?.let { Triple("Browser HTTPS", it, 7_000L) },
            androidHttps?.let { Triple("Android HTTPS", it, 5_000L) },
            Triple("Standard HTTPS", standardHttps, 8_000L)
        )
        val problems = mutableListOf<String>()
        var lastFailure: IOException? = null
        for ((name, client, timeout) in attempts) {
            try {
                RelayHttpStream.open(client, route, peer, timeout)
                return
            } catch (failure: IOException) {
                if (failure is RelayConnectionException || Thread.currentThread().isInterrupted) throw failure
                problems.add("$name: ${failureKind(failure)}")
                lastFailure = failure
            }
        }
        throw RelayConnectionException("Couldn’t open the Droplet relay. ${problems.joinToString(". ")}.", lastFailure)
    }

    private fun failureKind(failure: IOException): String {
        val chain = generateSequence<Throwable>(failure) { it.cause }.take(8).toList()
        return when {
            chain.any { it is UnknownHostException } -> "DNS lookup failed"
            chain.any { it is SSLException } -> "TLS handshake failed"
            chain.any { it is InterruptedIOException } -> "connection timed out"
            chain.any { it is ConnectException } -> "couldn’t connect"
            chain.any { it is ProtocolException } -> "unexpected HTTPS response"
            else -> "network connection failed"
        }
    }

    private class Stream(private val pipe: Socket) : WebSocketListener() {
        private val closed = AtomicBoolean()
        val ready = CompletableFuture<Unit>()

        override fun onOpen(webSocket: WebSocket, response: Response) {
            ready.complete(Unit)
            thread(isDaemon = true, name = "droplet-relay-stream") {
                try {
                    val input = pipe.getInputStream()
                    val buffer = ByteArray(CHUNK)
                    while (!closed.get()) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (webSocket.queueSize() > 512 * 1024 || !webSocket.send(buffer.toByteString(0, count))) {
                            webSocket.cancel()
                            return@thread
                        }
                    }
                    webSocket.close(1000, "Stream finished")
                } catch (_: IOException) {
                    webSocket.cancel()
                } finally {
                    finish()
                }
            }
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            if (bytes.size !in 1..CHUNK) {
                finish()
                webSocket.cancel()
                return
            }
            try { pipe.getOutputStream().write(bytes.toByteArray()) }
            catch (_: IOException) { finish(); webSocket.cancel() }
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            finish()
            webSocket.cancel()
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            finish()
            webSocket.close(code, null)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = finish()
        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            ready.completeExceptionally(relayFailure(response?.code, t))
            finish()
        }

        private fun finish() {
            if (closed.compareAndSet(false, true)) runCatching { pipe.close() }
        }
    }

    private companion object { const val CHUNK = 32_768 }
}
