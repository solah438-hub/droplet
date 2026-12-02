package com.eclipsevault.droplet.core.desktop

import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.Socket
import java.net.ProtocolException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

internal data class RelayHttpReply(val status: Int, val body: ByteArray)

internal interface RelayHttpTransport {
    fun request(
        endpoint: HttpUrl, token: String, method: String, maxBytes: Int, timeoutMillis: Long,
        payload: ByteArray? = null, size: Int = payload?.size ?: 0
    ): RelayHttpReply
}

internal class OkHttpRelayTransport(private val client: OkHttpClient) : RelayHttpTransport {
    private val streamClient = client.newBuilder().retryOnConnectionFailure(false).build()

    override fun request(
        endpoint: HttpUrl, token: String, method: String, maxBytes: Int, timeoutMillis: Long,
        payload: ByteArray?, size: Int
    ): RelayHttpReply {
        val body = payload?.toRequestBody("application/octet-stream".toMediaType(), 0, size)
        val request = Request.Builder().url(endpoint).header("Authorization", "Bearer $token").method(method, body).build()
        val network = if (method == "POST" && payload?.isEmpty() == true) client else streamClient
        val call = network.newCall(request)
        call.timeout().timeout(timeoutMillis, TimeUnit.MILLISECONDS)
        return call.execute().use { response ->
            val bytes = if (maxBytes > 0 && response.isSuccessful) {
                val source = response.body?.source() ?: throw ProtocolException("Missing relay data")
                if (source.request(maxBytes + 1L)) throw ProtocolException("Unexpected relay response size")
                source.readByteArray()
            } else ByteArray(0)
            RelayHttpReply(response.code, bytes)
        }
    }
}

/** Carries the PC's pinned TLS bytes over ordinary HTTPS without WebSocket upgrades. */
internal class RelayHttpStream private constructor(
    private val client: RelayHttpTransport,
    private val endpoint: HttpUrl,
    private val token: String,
    private val pipe: Socket
) {
    private val closed = AtomicBoolean()

    private fun start() {
        transfer("receive") {
            val output = pipe.getOutputStream()
            while (!closed.get()) {
                val reply = client.request(endpoint, token, "GET", CHUNK, 15_000)
                when (reply.status) {
                    200 -> output.write(reply.body)
                    204 -> Unit
                    else -> throw IOException("Relay stream ended")
                }
            }
        }
        transfer("send") {
            val input = pipe.getInputStream()
            val bytes = ByteArray(CHUNK)
            while (!closed.get()) {
                val count = input.read(bytes)
                if (count < 0) break
                val reply = client.request(endpoint, token, "POST", 0, 15_000, bytes, count)
                if (reply.status != 204) throw IOException("Relay stream ended")
            }
        }
    }

    private fun transfer(direction: String, run: () -> Unit) {
        thread(isDaemon = true, name = "droplet-relay-https-$direction") {
            try {
                run()
            } catch (_: IOException) {
                // Ending the pipe wakes the other half and prevents replaying an uncertain request.
            } finally {
                if (closed.compareAndSet(false, true)) {
                    runCatching { pipe.close() }
                    runCatching { client.request(endpoint, token, "DELETE", 0, 3_000) }
                }
            }
        }
    }

    companion object {
        private const val CHUNK = 32_768
        fun open(client: RelayHttpTransport, route: RelayRoute, pipe: Socket, timeoutMillis: Long) {
            val path = route.phoneUrl("http")
            val reply = client.request(path, route.phone, "POST", 1024, timeoutMillis, ByteArray(0))
            if (reply.status != 201) throw relayFailure(reply.status)
            val id = try {
                JSONObject(reply.body.toString(Charsets.UTF_8)).optString("stream")
            } catch (invalid: JSONException) {
                throw ProtocolException("Invalid relay response").apply { initCause(invalid) }
            }
            if (!id.matches(Regex("[a-f0-9]{32}"))) throw ProtocolException("Invalid relay stream identifier")
            RelayHttpStream(client, path.newBuilder().addPathSegment(id).build(), route.phone, pipe).start()
        }
    }
}
