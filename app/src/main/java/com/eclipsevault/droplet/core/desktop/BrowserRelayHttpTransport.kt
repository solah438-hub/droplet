package com.eclipsevault.droplet.core.desktop

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebMessage
import android.webkit.WebMessagePort
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.RequiresApi
import okhttp3.HttpUrl
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.ProtocolException
import java.net.SocketTimeoutException
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

internal const val HOSTED_RELAY_HOST = "droplet-pc-relay-562aed74.pages.dev"

/** A local document uses WebView's HTTPS stack for the hosted gateway. */
internal class BrowserRelayHttpTransport(context: Context) : RelayHttpTransport {
    private data class Pending(val limit: Int, val result: CompletableFuture<RelayHttpReply>)

    private val main = Handler(Looper.getMainLooper())
    private val ready = CompletableFuture<WebMessagePort>()
    private val pending = ConcurrentHashMap<String, Pending>()
    private var view: WebView? = null

    init {
        main.post { initialize(context.applicationContext) }
    }

    override fun request(
        endpoint: HttpUrl, token: String, method: String, maxBytes: Int, timeoutMillis: Long,
        payload: ByteArray?, size: Int
    ): RelayHttpReply {
        if (!endpoint.isHttps || endpoint.host != HOSTED_RELAY_HOST || endpoint.port != 443 ||
            !ROOM_HTTP.matches(endpoint.encodedPath) || endpoint.query != null) {
            throw ProtocolException("Unexpected browser relay endpoint")
        }
        val started = System.nanoTime()
        val channel = awaitRelayReply(ready, timeoutMillis) {}
        val remaining = timeoutMillis - TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
        if (remaining <= 0) throw SocketTimeoutException("Browser relay connection timed out")
        val id = UUID.randomUUID().toString()
        val request = JSONObject().put("id", id).put("url", endpoint.toString()).put("token", token)
            .put("method", method).put("limit", maxBytes)
        if (payload != null) request.put("body", Base64.encodeToString(payload, 0, size, Base64.NO_WRAP))
        val item = Pending(maxBytes, CompletableFuture())
        pending[id] = item
        main.post {
            if (pending[id] === item) {
                try {
                    channel.postMessage(WebMessage(request.toString()))
                } catch (unavailable: RuntimeException) {
                    item.result.completeExceptionally(IOException("Browser relay channel closed", unavailable))
                }
            }
        }
        try {
            return awaitRelayReply(item.result, remaining) {
                main.post {
                    runCatching { channel.postMessage(WebMessage(JSONObject().put("abort", id).toString())) }
                }
            }
        } finally {
            pending.remove(id)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun initialize(context: Context) {
        try {
            view = WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.blockNetworkImage = true
                webViewClient = object : WebViewClient() {
                    private var channelCreated = false

                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                        val url = request.url
                        if (url.scheme == "https" && url.host == HOSTED_RELAY_HOST && url.port in setOf(-1, 443) &&
                            url.query == null && ROOM_HTTP.matches(url.encodedPath.orEmpty())) return null
                        return WebResourceResponse("text/plain", "UTF-8", 403, "Forbidden", emptyMap(),
                            ByteArrayInputStream(ByteArray(0)))
                    }

                    override fun onPageFinished(view: WebView, url: String) {
                        if (channelCreated) return
                        channelCreated = true
                        try {
                            val ports = view.createWebMessageChannel()
                            ports[0].setWebMessageCallback(object : WebMessagePort.WebMessageCallback() {
                                override fun onMessage(port: WebMessagePort, message: WebMessage) {
                                    receive(port, message.data)
                                }
                            }, main)
                            view.postWebMessage(WebMessage("droplet-relay", arrayOf(ports[1])), Uri.parse(ORIGIN))
                        } catch (unavailable: RuntimeException) {
                            fail(IOException("Browser relay channel unavailable", unavailable))
                        }
                    }

                    @RequiresApi(26)
                    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                        fail(IOException("Browser relay renderer closed"))
                        view.destroy()
                        this@BrowserRelayHttpTransport.view = null
                        return true
                    }
                }
                loadDataWithBaseURL(ORIGIN, DOCUMENT, "text/html", "UTF-8", ORIGIN)
            }
        } catch (unavailable: RuntimeException) {
            fail(IOException("Browser relay unavailable", unavailable))
        } catch (unavailable: LinkageError) {
            fail(IOException("Browser relay unavailable", unavailable))
        }
    }

    private fun receive(port: WebMessagePort, text: String?) {
        if (text == null || text.length > 48_000) return
        val message = runCatching { JSONObject(text) }.getOrNull() ?: return
        if (message.optBoolean("ready")) {
            ready.complete(port)
            return
        }
        val item = pending[message.optString("id")] ?: return
        if (message.optBoolean("failed")) {
            item.result.completeExceptionally(IOException("Browser HTTPS request failed"))
            return
        }
        val status = message.optInt("status")
        val body = runCatching { Base64.decode(message.optString("body"), Base64.DEFAULT) }.getOrNull()
        if (status !in 100..599 || body == null || body.size > item.limit) {
            item.result.completeExceptionally(ProtocolException("Unexpected browser relay response"))
            return
        }
        item.result.complete(RelayHttpReply(status, body))
    }

    private fun fail(failure: IOException) {
        ready.completeExceptionally(failure)
        pending.values.forEach { it.result.completeExceptionally(failure) }
    }

    private companion object {
        const val ORIGIN = "https://$HOSTED_RELAY_HOST/"
        val ROOM_HTTP = Regex("/v1/rooms/[a-f0-9]{32}/http(?:/[a-f0-9]{32})?")
        val DOCUMENT = """
            <!doctype html>
            <meta charset="utf-8">
            <meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline'; connect-src 'self'; base-uri 'none'; form-action 'none'">
            <script>
            window.addEventListener('message', event => {
                if (event.data !== 'droplet-relay' || event.ports.length !== 1) return;
                const port = event.ports[0];
                const requests = new Map();
                port.onmessage = async ({data}) => {
                    const message = JSON.parse(data);
                    if (message.abort) { requests.get(message.abort)?.abort(); return; }
                    const { id, url, token, method, limit, body } = message;
                    const controller = new AbortController();
                    requests.set(id, controller);
                    try {
                        const headers = { Authorization: 'Bearer ' + token };
                        const options = { method, headers, credentials: 'omit', cache: 'no-store',
                            redirect: 'error', signal: controller.signal };
                        if (body !== undefined) {
                            headers['Content-Type'] = 'application/octet-stream';
                            options.body = Uint8Array.from(atob(body), value => value.charCodeAt(0));
                        }
                        const response = await fetch(url, options);
                        let encoded = '';
                        if (response.ok && response.status !== 204 && limit > 0 && response.body) {
                            const reader = response.body.getReader();
                            const chunks = [];
                            let size = 0;
                            while (true) {
                                const { done, value } = await reader.read();
                                if (done) break;
                                size += value.length;
                                if (size > limit) { await reader.cancel(); throw new Error('Response too large'); }
                                chunks.push(String.fromCharCode(...value));
                            }
                            encoded = btoa(chunks.join(''));
                        } else {
                            await response.body?.cancel();
                        }
                        port.postMessage(JSON.stringify({ id, status: response.status, body: encoded }));
                    } catch {
                        port.postMessage(JSON.stringify({ id, failed: true }));
                    } finally {
                        requests.delete(id);
                    }
                };
                port.postMessage(JSON.stringify({ ready: true }));
            });
            </script>
        """.trimIndent()
    }
}
