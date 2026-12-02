package com.eclipsevault.droplet.core.desktop

import android.content.Context
import android.net.http.HttpEngine
import android.net.http.NetworkException
import android.os.Build
import androidx.annotation.RequiresApi
import okhttp3.HttpUrl
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.ProtocolException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
internal class AndroidRelayHttpTransport(context: Context) : RelayHttpTransport {
    private val engine = HttpEngine.Builder(context.applicationContext)
        .setEnableQuic(true)
        .addQuicHint("droplet-pc-relay-562aed74.pages.dev", 443, 443)
        .build()

    override fun request(
        endpoint: HttpUrl, token: String, method: String, maxBytes: Int, timeoutMillis: Long,
        payload: ByteArray?, size: Int
    ): RelayHttpReply {
        try {
            val connection = engine.openConnection(endpoint.toUrl()) as HttpURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.requestMethod = method
                connection.connectTimeout = minOf(5_000L, timeoutMillis).toInt()
                connection.readTimeout = timeoutMillis.toInt()
                connection.setRequestProperty("Authorization", "Bearer $token")
                if (payload != null) {
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/octet-stream")
                    connection.setFixedLengthStreamingMode(size)
                    if (size > 0) connection.outputStream.use { it.write(payload, 0, size) }
                }
                val status = connection.responseCode
                val bytes = if (status in 200..299 && status != 204 && maxBytes > 0) {
                    connection.inputStream.use { input ->
                        val output = ByteArrayOutputStream()
                        val buffer = ByteArray(minOf(maxBytes, 8192))
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            if (output.size() + count > maxBytes) throw ProtocolException("Unexpected relay response size")
                            output.write(buffer, 0, count)
                        }
                        output.toByteArray()
                    }
                } else ByteArray(0)
                return RelayHttpReply(status, bytes)
            } finally {
                connection.disconnect()
            }
        } catch (failure: NetworkException) {
            throw when (failure.errorCode) {
                NetworkException.ERROR_HOSTNAME_NOT_RESOLVED -> UnknownHostException().apply { initCause(failure) }
                NetworkException.ERROR_TIMED_OUT, NetworkException.ERROR_CONNECTION_TIMED_OUT ->
                    SocketTimeoutException().apply { initCause(failure) }
                NetworkException.ERROR_QUIC_PROTOCOL_FAILED ->
                    ProtocolException("Android HTTP/3 failed").apply { initCause(failure) }
                else -> failure
            }
        } catch (unavailable: UnsupportedOperationException) {
            throw IOException("Android HTTPS transport unavailable", unavailable)
        }
    }
}
