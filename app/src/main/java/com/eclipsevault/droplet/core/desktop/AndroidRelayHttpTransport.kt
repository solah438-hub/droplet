package com.eclipsevault.droplet.core.desktop

import android.content.Context
import android.net.http.HttpEngine
import android.net.http.HttpException
import android.net.http.NetworkException
import android.net.http.UploadDataProvider
import android.net.http.UploadDataSink
import android.net.http.UrlRequest
import android.net.http.UrlResponseInfo
import android.os.Build
import androidx.annotation.RequiresApi
import okhttp3.HttpUrl
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.ProtocolException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.ByteBuffer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors

@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
internal class AndroidRelayHttpTransport(context: Context) : RelayHttpTransport {
    private val engine = HttpEngine.Builder(context.applicationContext)
        .setEnableQuic(true)
        .addQuicHint("droplet-pc-relay-562aed74.pages.dev", 443, 443)
        .build()
    private val callbacks = Executors.newSingleThreadExecutor()

    override fun request(
        endpoint: HttpUrl, token: String, method: String, maxBytes: Int, timeoutMillis: Long,
        payload: ByteArray?, size: Int
    ): RelayHttpReply {
        val result = CompletableFuture<RelayHttpReply>()
        val output = ByteArrayOutputStream()
        val callback = object : UrlRequest.Callback {
            override fun onRedirectReceived(request: UrlRequest, info: UrlResponseInfo, newLocationUrl: String) {
                result.completeExceptionally(ProtocolException("Unexpected relay redirect"))
                request.cancel()
            }

            override fun onResponseStarted(request: UrlRequest, info: UrlResponseInfo) {
                if (maxBytes == 0 || info.httpStatusCode !in 200..299 || info.httpStatusCode == 204) {
                    result.complete(RelayHttpReply(info.httpStatusCode, ByteArray(0)))
                    request.cancel()
                } else {
                    request.read(ByteBuffer.allocateDirect(minOf(maxBytes + 1, 8192)))
                }
            }

            override fun onReadCompleted(request: UrlRequest, info: UrlResponseInfo, byteBuffer: ByteBuffer) {
                byteBuffer.flip()
                if (output.size() + byteBuffer.remaining() > maxBytes) {
                    result.completeExceptionally(ProtocolException("Unexpected relay response size"))
                    request.cancel()
                    return
                }
                val bytes = ByteArray(byteBuffer.remaining())
                byteBuffer.get(bytes)
                output.write(bytes)
                byteBuffer.clear()
                request.read(byteBuffer)
            }

            override fun onSucceeded(request: UrlRequest, info: UrlResponseInfo) {
                result.complete(RelayHttpReply(info.httpStatusCode, output.toByteArray()))
            }

            override fun onFailed(request: UrlRequest, info: UrlResponseInfo?, error: HttpException) {
                result.completeExceptionally(error)
            }

            override fun onCanceled(request: UrlRequest, info: UrlResponseInfo?) {
                result.completeExceptionally(IOException("Android relay request canceled"))
            }
        }
        try {
            val builder = engine.newUrlRequestBuilder(endpoint.toString(), callbacks, callback)
                .setHttpMethod(method).setCacheDisabled(true).addHeader("Authorization", "Bearer $token")
            if (payload != null && size > 0) {
                builder.addHeader("Content-Type", "application/octet-stream")
                    .setUploadDataProvider(RelayUpload(payload, size), callbacks)
            }
            val request = builder.build()
            request.start()
            return awaitRelayReply(result, timeoutMillis, request::cancel)
        } catch (failure: NetworkException) {
            throw when (failure.errorCode) {
                NetworkException.ERROR_HOSTNAME_NOT_RESOLVED -> UnknownHostException().apply { initCause(failure) }
                NetworkException.ERROR_TIMED_OUT, NetworkException.ERROR_CONNECTION_TIMED_OUT ->
                    SocketTimeoutException().apply { initCause(failure) }
                NetworkException.ERROR_QUIC_PROTOCOL_FAILED ->
                    ProtocolException("Android HTTP/3 failed").apply { initCause(failure) }
                else -> failure
            }
        } catch (unavailable: RuntimeException) {
            throw IOException("Android HTTPS transport unavailable", unavailable)
        }
    }

    private class RelayUpload(private val payload: ByteArray, private val size: Int) : UploadDataProvider() {
        private var offset = 0
        override fun getLength(): Long = size.toLong()
        override fun read(sink: UploadDataSink, buffer: ByteBuffer) {
            val count = minOf(buffer.remaining(), size - offset)
            buffer.put(payload, offset, count)
            offset += count
            sink.onReadSucceeded(false)
        }
        override fun rewind(sink: UploadDataSink) {
            offset = 0
            sink.onRewindSucceeded()
        }
    }
}
