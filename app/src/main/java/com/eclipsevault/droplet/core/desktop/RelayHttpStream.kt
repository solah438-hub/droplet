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
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/** Carries the PC's pinned TLS bytes over ordinary HTTPS without WebSocket upgrades. */
internal class RelayHttpStream private constructor(
    private val client: OkHttpClient,
    private val endpoint: HttpUrl,
    private val token: String,
    private val pipe: Socket
) {
    private val closed = AtomicBoolean()

    private fun request(): Request.Builder = Request.Builder().url(endpoint)
        .header("Authorization", "Bearer $token")

    private fun start() {
        transfer("receive") {
            val output = pipe.getOutputStream()
            while (!closed.get()) {
                client.newCall(request().get().build()).execute().use { response ->
                    when (response.code) {
                        200 -> {
                            val source = response.body?.source() ?: throw IOException("Missing relay data")
                            if (source.request(CHUNK + 1L)) throw IOException("Relay frame is too large")
                            output.write(source.readByteArray())
                        }
                        204 -> Unit
                        else -> throw IOException("Relay stream ended")
                    }
                }
            }
        }
        transfer("send") {
            val input = pipe.getInputStream()
            val bytes = ByteArray(CHUNK)
            while (!closed.get()) {
                val count = input.read(bytes)
                if (count < 0) break
                val request = request().post(bytes.toRequestBody(BINARY, 0, count)).build()
                client.newCall(request).execute().use { response ->
                    if (response.code != 204) throw IOException("Relay stream ended")
                }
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
                    runCatching {
                        val call = client.newCall(request().delete().build())
                        call.timeout().timeout(3, TimeUnit.SECONDS)
                        call.execute().close()
                    }
                }
            }
        }
    }

    companion object {
        private const val CHUNK = 32_768
        private val BINARY = "application/octet-stream".toMediaType()

        fun open(client: OkHttpClient, route: RelayRoute, pipe: Socket, timeoutMillis: Long) {
            val path = route.phoneUrl("http")
            val request = Request.Builder().url(path)
                .header("Authorization", "Bearer ${route.phone}")
                .post(ByteArray(0).toRequestBody()).build()
            val call = client.newCall(request)
            call.timeout().timeout(timeoutMillis, TimeUnit.MILLISECONDS)
            val id = call.execute().use { response ->
                if (response.code != 201) throw relayFailure(response.code)
                val source = response.body?.source() ?: throw IOException("Missing relay stream identifier")
                if (source.request(1025)) throw IOException("Unexpected relay response")
                try {
                    JSONObject(source.readUtf8()).optString("stream")
                } catch (invalid: JSONException) {
                    throw IOException("Invalid relay response", invalid)
                }
            }
            if (!id.matches(Regex("[a-f0-9]{32}"))) throw IOException("Invalid relay stream identifier")
            val streamClient = client.newBuilder().retryOnConnectionFailure(false).build()
            RelayHttpStream(streamClient, path.newBuilder().addPathSegment(id).build(), route.phone, pipe).start()
        }
    }
}
