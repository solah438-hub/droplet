package com.eclipsevault.droplet.core.desktop

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.ConnectionPool
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.toByteString
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.Inet4Address
import java.net.NoRouteToHostException
import java.net.Proxy
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import java.util.concurrent.FutureTask
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.X509TrustManager

@Serializable
data class DesktopJobRequest(
    val infoHash: String,
    val name: String,
    val magnet: String? = null,
    val torrentBase64: String? = null,
    val filePriorities: List<Int>? = null,
    val category: String? = null,
    val startPaused: Boolean? = null,
    val sequential: Boolean? = null
)

@Serializable
data class DesktopJob(
    val id: String,
    val name: String,
    val state: String,
    val progress: Float = 0f,
    val message: String? = null,
    val downloadBytesPerSecond: Long? = null,
    val uploadBytesPerSecond: Long? = null
)

@Serializable
private data class DesktopJobList(
    val jobs: List<DesktopJob> = emptyList(),
    val scope: String? = null,
    val next: String? = null
)

enum class DesktopJobAction(val wire: String) {
    Pause("pause"), Resume("resume"), Stop("stop"), RemoveWithFiles("remove-with-files")
}

data class DesktopHomeQueue(
    val paired: Boolean = false,
    val connected: Boolean = false,
    val scope: String? = null,
    val jobs: List<DesktopJob> = emptyList()
)

@Serializable
private data class DesktopActionRequest(val action: String)

@Serializable
private data class DesktopEnrollment(val ticket: String, val name: String)

@Serializable
private data class DesktopEnrollmentResult(val token: String)

private class DesktopLanUnavailable(message: String, cause: IOException) : IOException(message, cause)
private data class RemoteConnectionKey(val pin: String, val route: RelayRoute, val network: Network?, val cellular: Boolean)

class DesktopHandoff(context: Context) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val prefs = context.getSharedPreferences("desktop_handoff", Context.MODE_PRIVATE)
    private val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .callTimeout(20, TimeUnit.SECONDS).build()
    private var pinnedClient: Pair<String, OkHttpClient>? = null
    private val relayOuter = client.newBuilder().pingInterval(25, TimeUnit.SECONDS)
        .connectTimeout(4, TimeUnit.SECONDS).readTimeout(13, TimeUnit.SECONDS).build()
    private val browserRelayHttps by lazy { BrowserRelayHttpTransport(context.applicationContext) }
    private val androidRelayHttps: RelayHttpTransport? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            try {
                AndroidRelayHttpTransport(context.applicationContext)
            } catch (_: RuntimeException) {
                null
            } catch (_: LinkageError) {
                null
            }
        } else null
    }
    private var remoteClient: Pair<RemoteConnectionKey, OkHttpClient>? = null
    @Volatile private var remoteActive = false
    private var lastRelayRefresh = -1L
    private val _relaySaved = MutableStateFlow(prefs.contains("relay"))
    val relaySaved = _relaySaved.asStateFlow()
    private val _connected = MutableStateFlow(false)
    val connected = _connected.asStateFlow()
    private val _queueScope = MutableStateFlow<String?>(null)
    val queueScope = _queueScope.asStateFlow()
    private val _homeQueue = MutableStateFlow(DesktopHomeQueue(paired = isPaired))
    val homeQueue = _homeQueue.asStateFlow()
    private val jobRefresh = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }
    val address: String get() = prefs.getString("endpoint", "").orEmpty()
    val isPaired: Boolean get() = address.isNotBlank() && prefs.contains("token")
    val canUpdateAddress: Boolean get() = isPaired && prefs.contains("pin")

    suspend fun pairFromQr(payload: String): List<DesktopJob> {
        val uri = Uri.parse(payload.trim())
        require(uri.isHierarchical && uri.scheme == "droplet" && uri.authority == "desktop") {
            "Scan the pairing QR code shown in Droplet for Windows"
        }
        val version = uri.getQueryParameter("v")
        if (version == "3") {
            require(uri.path.isNullOrEmpty() && uri.fragment == null &&
                uri.queryParameterNames == setOf("v", "data") &&
                uri.queryParameterNames.all { uri.getQueryParameters(it).size == 1 }
            ) { "Scan the pairing QR code shown in Droplet for Windows" }
            val pairing = decodeCompactDesktopPairing(uri.getQueryParameter("data").orEmpty())
            return enroll(pairing.address, pairing.ticket, pairing.pin)
        }
        val secretField = if (version == "2") "ticket" else "token"
        require(uri.scheme == "droplet" && uri.authority == "desktop" &&
            (uri.path.isNullOrEmpty() || uri.path == "/") && uri.fragment == null &&
            uri.queryParameterNames == setOf("v", "url", secretField, "pin") &&
            uri.queryParameterNames.all { uri.getQueryParameters(it).size == 1 } &&
            (version == "1" || version == "2")
        ) { "Scan the pairing QR code shown in Droplet for Windows" }
        val url = uri.getQueryParameter("url").orEmpty()
        val secret = uri.getQueryParameter(secretField).orEmpty()
        val pin = uri.getQueryParameter("pin").orEmpty()
        if (version == "1") return pair(url, secret, pin)
        return enroll(url, secret, pin)
    }

    private suspend fun enroll(url: String, secret: String, pin: String): List<DesktopJob> {
        require(secret.matches(Regex("[A-Za-z0-9_-]{43}"))) { "Invalid desktop pairing ticket" }
        val token = withContext(Dispatchers.IO) {
            val endpoint = parseAddress(url)
            val body = json.encodeToString(DesktopEnrollment(secret, Build.MODEL.orEmpty().take(80)))
            val request = Request.Builder().url(endpoint.newBuilder().addPathSegments("api/v1/pair").build())
                .header("Accept", "application/json").post(body.toRequestBody(JSON_TYPE)).build()
            json.decodeFromString<DesktopEnrollmentResult>(execute(request, transport(endpoint, pin), 10)).token
        }
        return pair(url, token, pin)
    }

    suspend fun pair(server: String, token: String, pin: String? = null): List<DesktopJob> = withContext(Dispatchers.IO) {
        val endpoint = parseAddress(server)
        val (accessToken, identity) = if (pin == null) parseManualDesktopCredential(token) else token.trim() to pin
        require(accessToken.length in 16..512 && accessToken.all { it.code in 33..126 }) {
            "Enter the access token from your desktop app"
        }
        val jobs = listJobs(endpoint, accessToken, identity, 10)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, encryptionKey())
        val sealed = Base64.encodeToString(cipher.iv + cipher.doFinal(accessToken.toByteArray()), Base64.NO_WRAP)
        check(prefs.edit().putString("endpoint", endpoint.toString()).putString("token", sealed)
            .putString("pin", identity).remove("relay").commit()) {
            "Could not save the desktop pairing"
        }
        remoteActive = false
        _relaySaved.value = false
        refreshRelay(endpoint, accessToken, identity, sealed)
        scopedJobs(jobs)
    }

    fun unpair() {
        prefs.edit().clear().apply()
        remoteActive = false
        _relaySaved.value = false
        _connected.value = false
        _queueScope.value = null
        _homeQueue.value = DesktopHomeQueue()
    }

    suspend fun reconnectAt(server: String): List<DesktopJob> = withContext(Dispatchers.IO) {
        val pin = requireNotNull(prefs.getString("pin", null)) { "Pair again to change this server’s address" }
        pair(server, readToken(), pin)
    }

    suspend fun jobs(): List<DesktopJob> = jobRefresh.withLock { fetchJobs() }

    /** Uses the exact same relay and PC credentials as cellular handoff, even on the LAN. */
    suspend fun testRelay() {
        val completed = withTimeoutOrNull(25_000) {
            suspendCancellableCoroutine<Unit> { waiting ->
                val task = FutureTask {
                    waiting.resumeWith(runCatching { probeRelay() })
                }
                waiting.invokeOnCancellation { task.cancel(true) }
                Dispatchers.IO.asExecutor().execute(task)
            }
            true
        }
        if (completed == null) throw IOException("The relay test reached its 25-second limit. Droplet couldn’t verify the PC on this network.")
    }

    private fun probeRelay() {
        val pin = prefs.getString("pin", null)
        val credential = requireNotNull(prefs.getString("token", null)) { "Pair with Droplet PC first." }
        val token = readToken()
        if (relayAccess(pin) == null) refreshRelay(parseAddress(address), token, pin, credential)
        val (endpoint, network) = relayAccess(pin)
            ?: throw IOException("Remote access hasn’t synced to this phone. On the PC, open Mobile pairing and confirm Remote access is set up. Then connect the phone on the PC’s Wi-Fi and retry.")
        execute(request(endpoint, token).build(), network, 22)
    }

    private suspend fun fetchJobs(): List<DesktopJob> = withContext(Dispatchers.IO) {
        val endpoint = address
        val credential = prefs.getString("token", null)
        try {
            val local = parseAddress(endpoint)
            val token = readToken()
            val pin = prefs.getString("pin", null)
            val remote = relayAccess(pin)
            var usedRelay = remote != null && (remoteActive || usesCellular(connectivity?.activeNetwork))
            val result = try {
                if (usedRelay && remote != null) listJobs(remote.first, token, pin, 23, remote.second)
                else listJobs(local, token, pin, if (remote != null) 2 else 5)
            } catch (failed: IOException) {
                if (remote == null) {
                    if (failed !is DesktopLanUnavailable) throw failed
                    throw IOException("Can’t reach Droplet PC. Remote access hasn’t synced to this phone. Connect on the PC’s Wi-Fi and run Test remote access in Desktop handoff.", failed)
                }
                val relayFirst = usedRelay
                usedRelay = !relayFirst
                try {
                    if (usedRelay) listJobs(remote.first, token, pin, 23, remote.second)
                    else listJobs(local, token, pin, 2)
                } catch (other: IOException) {
                    throw if (relayFirst) failed else other
                }
            }
            if (credential != null && address == endpoint && prefs.getString("token", null) == credential) {
                remoteActive = usedRelay
                val now = android.os.SystemClock.elapsedRealtime()
                val refreshInterval = if (remote == null) 5_000 else 30_000
                if (!usedRelay && (lastRelayRefresh < 0 || now - lastRelayRefresh >= refreshInterval)) {
                    lastRelayRefresh = now
                    refreshRelay(local, token, pin, credential)
                }
                scopedJobs(result)
            } else emptyList()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (address == endpoint && prefs.getString("token", null) == credential) {
                _connected.value = false
                _queueScope.value = null
                _homeQueue.value = DesktopHomeQueue(paired = isPaired)
            }
            throw failure
        }
    }

    suspend fun send(job: DesktopJobRequest): DesktopJob = withContext(Dispatchers.IO) {
        val (endpoint, network) = activeAccess()
        val body = json.encodeToString(job)
        val request = request(endpoint, readToken()).post(body.toRequestBody(JSON_TYPE)).build()
        json.decodeFromString<DesktopJob>(execute(request, network))
    }

    suspend fun control(id: String, action: DesktopJobAction) = withContext(Dispatchers.IO) {
        check(_queueScope.value in setOf("own", "all")) { "Update Droplet PC to control transfers" }
        require(id.matches(Regex("[a-f0-9]{40}|[a-f0-9]{64}"))) { "Invalid desktop transfer ID" }
        val (endpoint, network) = activeAccess()
        val url = endpoint.newBuilder().addPathSegments("api/v1/jobs").addPathSegment(id).addPathSegment("action").build()
        val body = json.encodeToString(DesktopActionRequest(action.wire)).toRequestBody(JSON_TYPE)
        execute(request(endpoint, readToken()).url(url).post(body).build(), network)
        Unit
    }

    private fun activeAccess(): Pair<HttpUrl, OkHttpClient> {
        val pin = prefs.getString("pin", null)
        if (remoteActive) return checkNotNull(relayAccess(pin)) { "Remote connection changed. Retry the connection." }
        val endpoint = parseAddress(address)
        return endpoint to transport(endpoint, pin)
    }

    private fun refreshRelay(endpoint: HttpUrl, token: String, pin: String?, encryptedToken: String) {
        if (pin == null) return
        val url = endpoint.newBuilder().addPathSegments("api/v1/relay").build()
        val update = runCatching {
            val body = execute(request(endpoint, token).url(url).build(), transport(endpoint, pin), 2)
            val route = json.decodeFromString<RelayRoute?>(body)
            route?.phoneUrl()
            route
        }
        val route = update.getOrNull() ?: return
        if (prefs.getString("token", null) != encryptedToken) return
        val saved = seal(json.encodeToString(route))
        if (prefs.edit().putString("relay", saved).commit()) _relaySaved.value = true
    }

    @Synchronized
    private fun relayAccess(pin: String?): Pair<HttpUrl, OkHttpClient>? {
        if (pin == null) return null
        val sealed = prefs.getString("relay", null) ?: return null
        val route = runCatching { json.decodeFromString<RelayRoute>(unseal(sealed)) }.getOrNull() ?: return null
        val endpoint = parseAddress("https://droplet-relay.invalid")
        val network = connectivity?.activeNetwork
        val key = RemoteConnectionKey(pin, route, network, usesCellular(network))
        remoteClient?.takeIf { it.first == key }?.let { return endpoint to it.second }
        remoteClient?.second?.connectionPool?.evictAll()
        val outer = relayOuter.newBuilder().connectionPool(ConnectionPool()).apply {
            if (key.cellular) {
                dns(object : Dns {
                    override fun lookup(hostname: String) = Dns.SYSTEM.lookup(hostname)
                        .sortedBy { if (it is Inet4Address) 0 else 1 }
                })
            }
        }.build()
        val nativeTransport = if (key.cellular) androidRelayHttps else null
        val browserTransport = if (key.cellular && route.phoneUrl().host == HOSTED_RELAY_HOST) browserRelayHttps else null
        val tunneled = transport(endpoint, pin).newBuilder().connectionPool(ConnectionPool())
            .socketFactory(RelaySocketFactory(outer, route, preferHttps = key.cellular,
                androidHttps = nativeTransport, browserHttps = browserTransport))
            .proxy(Proxy.NO_PROXY)
            .dns(object : Dns {
                override fun lookup(hostname: String) = listOf(java.net.InetAddress.getByName("127.0.0.1"))
            })
            .retryOnConnectionFailure(false).build()
        remoteClient = key to tunneled
        return endpoint to tunneled
    }

    private fun usesCellular(network: Network?): Boolean = network?.let { connectivity?.getNetworkCapabilities(it) }
        ?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true

    private fun scopedJobs(result: DesktopJobList): List<DesktopJob> {
        val scope = result.scope?.takeIf { it == "own" || it == "all" }
        _queueScope.value = scope
        _connected.value = true
        val jobs = if (scope == null) emptyList() else result.jobs
        _homeQueue.value = DesktopHomeQueue(paired = true, connected = true, scope = scope, jobs = jobs)
        return jobs
    }

    private fun listJobs(endpoint: HttpUrl, token: String, pin: String?, timeoutSeconds: Long = 5,
                         network: OkHttpClient = transport(endpoint, pin)): DesktopJobList {
        val firstRequest = request(endpoint, token).build()
        val first = json.decodeFromString<DesktopJobList>(execute(firstRequest, network, timeoutSeconds))
        if (first.scope !in setOf("own", "all") || first.next == null) return first
        val jobs = first.jobs.associateByTo(LinkedHashMap()) { it.id }
        val visited = HashSet<String>()
        var cursor = first.next
        while (cursor != null && visited.size < 128 && visited.add(cursor)) {
            val url = firstRequest.url.newBuilder().addQueryParameter("after", cursor).build()
            val page = json.decodeFromString<DesktopJobList>(
                execute(firstRequest.newBuilder().url(url).build(), network, timeoutSeconds)
            )
            if (page.scope != first.scope) return page.copy(jobs = emptyList(), next = null)
            page.jobs.forEach { jobs[it.id] = it }
            cursor = page.next
        }
        return first.copy(jobs = jobs.values.toList(), next = null)
    }

    private fun request(endpoint: HttpUrl, token: String): Request.Builder =
        Request.Builder().url(endpoint.newBuilder().addPathSegments("api/v1/jobs").build())
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")

    private fun execute(request: Request, transport: OkHttpClient, timeoutSeconds: Long = 20): String {
        val call = transport.newCall(request)
        call.timeout().timeout(timeoutSeconds, TimeUnit.SECONDS)
        try {
            call.execute().use { response ->
                if (response.code == 401) {
                    val message = if (request.url.encodedPath.endsWith("/pair"))
                        "This QR code has expired or was used. Show a new code on the PC."
                    else "The desktop rejected this token. Pair again or generate a fresh token."
                    throw IOException(message)
                }
                val source = response.body?.source() ?: throw IOException("Missing desktop response")
                if (source.request(256 * 1024L + 1)) throw IOException("Desktop response is too large")
                val body = source.readUtf8()
                if (!response.isSuccessful) {
                    val message = runCatching { org.json.JSONObject(body).optString("error").take(240) }.getOrNull()
                    throw IOException(message?.takeIf(String::isNotBlank) ?: "Desktop returned HTTP ${response.code}")
                }
                return body
            }
        } catch (failure: IOException) {
            val endpoint = "${request.url.host}:${request.url.port}"
            val message = when (failure) {
                is RelayConnectionException -> throw failure
                is InterruptedIOException, is ConnectException, is NoRouteToHostException -> {
                    if (request.url.host == "droplet-relay.invalid")
                        throw RelayConnectionException("Remote access timed out. Check that Droplet PC is connected to the relay.", failure)
                    throw DesktopLanUnavailable("Can’t reach $endpoint. Check that both devices are on the same local network and use Allow local network in Droplet for Windows. Guest Wi-Fi and VPNs can block this connection.", failure)
                }
                is SSLException -> "Could not verify the desktop’s HTTPS identity. Use a fresh QR or access token from the PC."
                else -> throw failure
            }
            throw IOException(message, failure)
        }
    }

    @Synchronized
    private fun transport(endpoint: HttpUrl, pin: String?): OkHttpClient {
        if (pin == null) return client
        require(pin.matches(Regex("[A-Za-z0-9_-]{43}"))) { "Invalid desktop identity in pairing code" }
        val key = "${endpoint.host}|$pin"
        pinnedClient?.takeIf { it.first == key }?.let { return it.second }
        val expected = Base64.decode(pin, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val trust = object : X509TrustManager {
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) {
                throw CertificateException("Client certificates are not used")
            }
            override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) {
                val leaf = chain.firstOrNull() ?: throw CertificateException("Missing desktop certificate")
                leaf.checkValidity()
                val actual = MessageDigest.getInstance("SHA-256").digest(leaf.publicKey.encoded)
                if (!MessageDigest.isEqual(expected, actual)) throw CertificateException("Desktop identity changed")
            }
        }
        val tls = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }
        val builder = client.newBuilder().sslSocketFactory(tls.socketFactory, trust)
            // The scanned public key identifies this PC even when its LAN address changes.
            .hostnameVerifier { host, _ -> host == endpoint.host }
        if (isPrivateDesktopIpv4(endpoint.host)) builder.proxy(Proxy.NO_PROXY)
        return builder.build().also { pinnedClient = key to it }
    }

    private fun readToken(): String {
        val raw = prefs.getString("token", null) ?: error("Pair a desktop in Settings first")
        return unseal(raw)
    }

    private fun seal(value: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, encryptionKey())
        return Base64.encodeToString(cipher.iv + cipher.doFinal(value.toByteArray()), Base64.NO_WRAP)
    }

    private fun unseal(value: String): String {
        val encoded = Base64.decode(value, Base64.NO_WRAP)
        check(encoded.size > 12) { "Pair the desktop again" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, encryptionKey(), GCMParameterSpec(128, encoded.copyOf(12)))
        return cipher.doFinal(encoded.copyOfRange(12, encoded.size)).toString(Charsets.UTF_8)
    }

    @Synchronized
    private fun encryptionKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey(KEY_ALIAS, null)
        if (existing is SecretKey) return existing
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build()
            )
        }.generateKey()
    }

    private fun parseAddress(value: String): HttpUrl {
        val url = requireNotNull(value.trim().toHttpUrlOrNull()) { "Enter a valid desktop HTTPS address" }
        require(url.isHttps && url.username.isEmpty() && url.password.isEmpty() &&
            url.query == null && url.fragment == null) { "Use HTTPS without credentials or query parameters in the address" }
        return url.newBuilder().encodedPath(url.encodedPath.trimEnd('/') + "/").build()
    }

    companion object {
        private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val KEY_ALIAS = "droplet_desktop_token"
    }
}

internal data class CompactDesktopPairing(val address: String, val ticket: String, val pin: String)

internal fun decodeCompactDesktopPairing(encoded: String): CompactDesktopPairing {
    require(encoded.matches(Regex("[A-Za-z0-9_-]{94}"))) { "Invalid desktop pairing code" }
    val bytes = requireNotNull(encoded.decodeBase64()?.toByteArray()) { "Invalid desktop pairing code" }
    require(bytes.size == 70) { "Invalid desktop pairing code" }
    val ip = bytes.take(4).joinToString(".") { (it.toInt() and 255).toString() }
    val port = ((bytes[4].toInt() and 255) shl 8) or (bytes[5].toInt() and 255)
    require(port > 0 && isPrivateDesktopIpv4(ip)) { "This pairing code does not contain a local IPv4 address" }
    return CompactDesktopPairing("https://$ip:$port/",
        bytes.toByteString(6, 32).base64Url().trimEnd('='),
        bytes.toByteString(38, 32).base64Url().trimEnd('='))
}

private fun isPrivateDesktopIpv4(host: String): Boolean {
    val bytes = host.split('.').map { it.toIntOrNull() ?: return false }
    if (bytes.size != 4 || bytes.any { it !in 0..255 }) return false
    val (first, second) = bytes
    return first == 10 || first == 172 && second in 16..31 || first == 192 && second == 168
}

internal fun parseManualDesktopCredential(value: String): Pair<String, String?> {
    val token = value.trim()
    if (!token.startsWith("droplet-pc.")) return token to null
    val parts = token.split('.')
    val component = Regex("[A-Za-z0-9_-]{43}")
    require(parts.size == 3 && component.matches(parts[1]) && component.matches(parts[2])) {
        "Copy the complete access token from Droplet for Windows"
    }
    return parts[2] to parts[1]
}
