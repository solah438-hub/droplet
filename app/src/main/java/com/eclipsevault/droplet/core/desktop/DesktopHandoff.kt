package com.eclipsevault.droplet.core.desktop

import android.content.Context
import android.net.ConnectivityManager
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
import java.net.NoRouteToHostException
import java.net.Proxy
import java.net.SocketException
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
private class DesktopTailnetUnavailable(message: String, cause: IOException) : IOException(message, cause)
private class DesktopTokenRejected(message: String) : IOException(message)
private class WebRtcUnavailable : IOException("This PC version does not offer WebRTC.")
private data class DesktopAccess(val endpoint: HttpUrl, val client: OkHttpClient, val tailnet: Boolean = false)

class DesktopHandoff(context: Context) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val prefs = context.getSharedPreferences("desktop_handoff", Context.MODE_PRIVATE)
    private val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .callTimeout(20, TimeUnit.SECONDS).build()
    val embedded = EmbeddedTailnet(context)
    private val rtc = DesktopRtc(context)
    @Volatile private var legacyEndpoint: Pair<String, Long>? = null
    private var pinnedLanClient: Pair<String, OkHttpClient>? = null
    private var pinnedInternetClient: Pair<String, OkHttpClient>? = null
    private var pinnedTailnetClient: Pair<String, OkHttpClient>? = null
    @Volatile private var directActive = false
    @Volatile private var activeTailnetAddress: String? = null
    init {
        if (prefs.contains("relay")) prefs.edit().remove("relay").apply()
    }
    private val _connected = MutableStateFlow(false)
    val connected = _connected.asStateFlow()
    private val _queueScope = MutableStateFlow<String?>(null)
    val queueScope = _queueScope.asStateFlow()
    private val _homeQueue = MutableStateFlow(DesktopHomeQueue(paired = isPaired))
    val homeQueue = _homeQueue.asStateFlow()
    private val jobRefresh = Mutex()
    private val retries = DesktopRetry(prefs)
    val retryMessage = retries.message


    private fun startRetries() = retries.start {
        jobRefresh.withLock {
            if (isPaired && !connected.value) fetchJobs()
            Unit
        }
    }

    // UI observers share the application-scoped retry task. No screen can bypass backoff.
    suspend fun poll() = jobRefresh.withLock {
        if (isPaired && !retries.active()) fetchJobs()
        Unit
    }

    suspend fun retryNow() = jobRefresh.withLock {
        retries.clear()
        if (isPaired) fetchJobs()
        Unit
    }
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }
    val address: String get() = prefs.getString("endpoint", "").orEmpty()
    val directAddress: String get() = prefs.getString("direct_endpoint", "").orEmpty()
    val tailnetAddress: String get() = prefs.getString("tailnet_endpoint", "").orEmpty()
    val isPaired: Boolean get() = address.isNotBlank() && prefs.contains("token")
    val canUpdateAddress: Boolean get() = isPaired && prefs.contains("pin")

    init {
        if (isPaired && prefs.contains("pc_outage_since")) startRetries()
    }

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
        val tailnet = isTailnetDesktopIpv4(endpoint.host) && endpoint.port == 46328
        if (tailnet) {
            parseTailnetDesktopAddress(server)
            require(identity != null) { "Use the full Tailscale access token from Droplet PC." }
        }
        val samePc = identity != null && prefs.getString("pin", null) == identity
        var usedToken = accessToken
        val jobs = if (tailnet && samePc && isPaired) {
            val savedToken = readToken()
            try {
                listJobs(endpoint, savedToken, identity, 5, tailnet = true).also { usedToken = savedToken }
            } catch (_: DesktopTokenRejected) {
                listJobs(endpoint, accessToken, identity, 5, tailnet = true)
            }
        } else listJobs(endpoint, accessToken, identity, 10, tailnet = tailnet)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, encryptionKey())
        val sealed = Base64.encodeToString(cipher.iv + cipher.doFinal(usedToken.toByteArray()), Base64.NO_WRAP)
        val primary = if (tailnet && samePc && address.isNotBlank()) address else endpoint.toString()
        val preferences = prefs.edit().putString("endpoint", primary)
            .putString("token", sealed).putString("pin", identity)
        if (!samePc) preferences.remove("direct_endpoint").remove("tailnet_endpoint")
        if (tailnet) preferences.putString("tailnet_endpoint", endpoint.toString())
        check(preferences.commit()) {
            "Could not save the desktop pairing"
        }
        directActive = false
        activeTailnetAddress = endpoint.toString().takeIf { tailnet }
        scopedJobs(jobs)
    }

    fun unpair() {
        retries.clear()
        prefs.edit().clear().apply()
        directActive = false
        activeTailnetAddress = null
        _connected.value = false
        _queueScope.value = null
        _homeQueue.value = DesktopHomeQueue()
    }

    suspend fun reconnectAt(server: String): List<DesktopJob> = withContext(Dispatchers.IO) {
        val pin = requireNotNull(prefs.getString("pin", null)) { "Pair again to change this server’s address" }
        pair(server, readToken(), pin)
    }

    suspend fun jobs(): List<DesktopJob> = jobRefresh.withLock { fetchJobs() }

    fun setDirectAddress(value: String) {
        check(canUpdateAddress) { "Pair with a QR code or the full access token first." }
        val normalized = value.takeUnless { it.isBlank() }?.let(::parseDirectDesktopAddress)?.toString()
        check(prefs.edit().putString("direct_endpoint", normalized).commit()) { "Could not save the internet address." }
        directActive = false
    }

    suspend fun testDirectAccess() {
        val completed = withTimeoutOrNull(45_000) {
            suspendCancellableCoroutine<Unit> { waiting ->
                val task = FutureTask {
                    waiting.resumeWith(runCatching {
                        val (endpoint, network) = directAccess(prefs.getString("pin", null))
                            ?: throw IOException("Save the PC’s internet HTTPS address first.")
                        transfer(request(endpoint, readToken()).build(), network, 10, true, direct = true)
                        Unit
                    })
                }
                waiting.invokeOnCancellation { task.cancel(true) }
                Dispatchers.IO.asExecutor().execute(task)
            }
            true
        }
        if (completed == null) throw IOException("The internet access test timed out. Check the PC’s address and network settings.")
    }

    fun setTailnetAddress(value: String) {
        check(canUpdateAddress) { "Pair with this PC before setting up Tailscale." }
        val normalized = value.takeUnless(String::isBlank)?.let(::parseTailnetDesktopAddress)?.toString()
        check(prefs.edit().putString("tailnet_endpoint", normalized).commit()) { "Could not save the Tailscale address." }
        activeTailnetAddress = null
    }

    suspend fun testTailnetAccess() = withContext(Dispatchers.IO) {
        val endpoint = parseTailnetDesktopAddress(tailnetAddress)
        val pin = requireNotNull(prefs.getString("pin", null)) { "Pair with this PC first." }
        val request = request(endpoint, readToken()).build()
        val result = json.decodeFromString<DesktopJobList>(execute(request, transport(endpoint, pin), 5))
        check(result.scope in setOf("own", "all")) { "The PC did not return a paired transfer queue." }
    }

    private suspend fun fetchJobs(): List<DesktopJob> = withContext(Dispatchers.IO) {
        val endpoint = address
        val credential = prefs.getString("token", null)
        val preferredTailnet = tailnetAddress
        try {
            val local = parseAddress(endpoint)
            val token = readToken()
            val pin = prefs.getString("pin", null)
            var tailnetFailure: DesktopTailnetUnavailable? = null
            if (pin != null && preferredTailnet.isNotBlank() && embedded.enabled.value) {
                val tailnet = parseTailnetDesktopAddress(preferredTailnet)
                try {
                    val result = listJobs(tailnet, token, pin, 3, tailnet = true)
                    if (credential == prefs.getString("token", null) && preferredTailnet == tailnetAddress) {
                        activeTailnetAddress = preferredTailnet
                        directActive = false
                        return@withContext scopedJobs(result)
                    }
                    return@withContext emptyList()
                } catch (failed: DesktopTailnetUnavailable) {
                    tailnetFailure = failed
                }
            }
            activeTailnetAddress = null
            val direct = directAccess(pin)
            val localIsTailnet = pin != null && isTailnetDesktopIpv4(local.host) && local.port == 46328
            if (tailnetFailure != null && localIsTailnet && direct == null && local.toString() == preferredTailnet) {
                throw tailnetFailure
            }
            var usedDirect = direct != null && usingCellular()
            val result = try {
                if (usedDirect && direct != null) listJobs(direct.first, token, pin, 10, direct.second, direct = true)
                else listJobs(local, token, pin, if (direct != null) 2 else 5, tailnet = localIsTailnet)
            } catch (failed: IOException) {
                if (direct == null) throw tailnetFailure ?: failed
                val directFirst = usedDirect
                usedDirect = !directFirst
                try {
                    if (usedDirect) listJobs(direct.first, token, pin, 10, direct.second, direct = true)
                    else listJobs(local, token, pin, 2, tailnet = localIsTailnet)
                } catch (other: IOException) {
                    throw tailnetFailure ?: if (directFirst) failed else other
                }
            }
            if (credential != null && address == endpoint && prefs.getString("token", null) == credential) {
                directActive = usedDirect && direct?.first?.toString() == directAddress
                scopedJobs(result)
            } else emptyList()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (address == endpoint && prefs.getString("token", null) == credential) {
                activeTailnetAddress = null
                _connected.value = false
                _queueScope.value = null
                _homeQueue.value = DesktopHomeQueue(paired = isPaired)
                if (isPaired) startRetries()
            }
            throw failure
        }
    }

    suspend fun send(job: DesktopJobRequest): DesktopJob = withContext(Dispatchers.IO) {
        val access = activeAccess()
        val body = json.encodeToString(job)
        val request = request(access.endpoint, readToken()).post(body.toRequestBody(JSON_TYPE)).build()
        json.decodeFromString<DesktopJob>(sendCommand(request, access))
    }

    suspend fun control(id: String, action: DesktopJobAction) = withContext(Dispatchers.IO) {
        check(_queueScope.value in setOf("own", "all")) { "Update Droplet PC to control transfers" }
        require(id.matches(Regex("[a-f0-9]{40}|[a-f0-9]{64}"))) { "Invalid desktop transfer ID" }
        val access = activeAccess()
        val endpoint = access.endpoint
        val url = endpoint.newBuilder().addPathSegments("api/v1/jobs").addPathSegment(id).addPathSegment("action").build()
        val body = json.encodeToString(DesktopActionRequest(action.wire)).toRequestBody(JSON_TYPE)
        sendCommand(request(endpoint, readToken()).url(url).post(body).build(), access)
        Unit
    }

    private fun sendCommand(request: Request, access: DesktopAccess): String =
        transfer(request, access.client, 20, canUpdateAddress && !access.tailnet,
            direct = access.endpoint.toString() == directAddress)

    private fun activeAccess(): DesktopAccess {
        val pin = prefs.getString("pin", null)
        val tailnet = activeTailnetAddress
        if (pin != null && tailnet != null && tailnet == tailnetAddress) {
            val endpoint = parseTailnetDesktopAddress(tailnet)
            return DesktopAccess(endpoint, transport(endpoint, pin), tailnet = true)
        }
        if (directActive || usingCellular()) {
            directAccess(pin)?.let { (endpoint, client) -> return DesktopAccess(endpoint, client) }
        }
        val endpoint = parseAddress(address)
        return DesktopAccess(endpoint, transport(endpoint, pin),
            tailnet = pin != null && isTailnetDesktopIpv4(endpoint.host) && endpoint.port == 46328)
    }

    private fun usingCellular(): Boolean =
        connectivity?.activeNetwork?.let { connectivity.getNetworkCapabilities(it) }
            ?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true

    private fun directAccess(pin: String?): Pair<HttpUrl, OkHttpClient>? {
        if (pin == null) return null
        val value = directAddress.takeUnless(String::isBlank) ?: return null
        val endpoint = parseDirectDesktopAddress(value)
        return endpoint to transport(endpoint, pin, direct = true)
    }

    private fun scopedJobs(result: DesktopJobList): List<DesktopJob> {
        val scope = result.scope?.takeIf { it == "own" || it == "all" }
        _queueScope.value = scope
        _connected.value = true
        retries.clear()
        val jobs = if (scope == null) emptyList() else result.jobs
        _homeQueue.value = DesktopHomeQueue(paired = true, connected = true, scope = scope, jobs = jobs)
        return jobs
    }

    private fun listJobs(endpoint: HttpUrl, token: String, pin: String?, timeoutSeconds: Long = 5,
                         network: OkHttpClient = transport(endpoint, pin), direct: Boolean = false,
                         tailnet: Boolean = false): DesktopJobList {
        val firstRequest = request(endpoint, token).build()
        val useRtc = pin != null && !tailnet
        val first = json.decodeFromString<DesktopJobList>(
            transfer(firstRequest, network, timeoutSeconds, useRtc, direct))
        if (first.scope !in setOf("own", "all") || first.next == null) return first
        val jobs = first.jobs.associateByTo(LinkedHashMap()) { it.id }
        val visited = HashSet<String>()
        var cursor = first.next
        while (cursor != null && visited.size < 128 && visited.add(cursor)) {
            val url = firstRequest.url.newBuilder().addQueryParameter("after", cursor).build()
            val page = json.decodeFromString<DesktopJobList>(
                transfer(firstRequest.newBuilder().url(url).build(), network, timeoutSeconds, useRtc, direct)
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

    private fun transfer(
        request: Request, network: OkHttpClient, timeout: Long, useRtc: Boolean, direct: Boolean
    ): String {
        if (!useRtc) return execute(request, network, timeout, direct)
        val signalUrl = request.url.newBuilder().encodedPath("/api/v1/webrtc").query(null).build()
        val authorization = requireNotNull(request.header("Authorization"))
        val key = "$signalUrl|${connectivity?.activeNetwork}|$authorization"
        if (legacyEndpoint?.let { it.first == key && it.second > android.os.SystemClock.elapsedRealtime() } == true) {
            return execute(request, network, timeout, direct)
        }
        val route = request.url.encodedPath + request.url.encodedQuery?.let { "?$it" }.orEmpty()
        val body = okio.Buffer().also { request.body?.writeTo(it) }.readUtf8()
        val reply = try {
            rtc.exchange(key, direct, request.method, route, body) { offer ->
                val json = org.json.JSONObject().put("sdp", offer).toString()
                val signal = request.newBuilder().url(signalUrl).post(json.toRequestBody(JSON_TYPE)).build()
                org.json.JSONObject(execute(signal, network, 20, direct)).getString("sdp")
            }
        } catch (legacy: WebRtcUnavailable) {
            legacyEndpoint = key to (android.os.SystemClock.elapsedRealtime() + 30_000)
            return execute(request, network, timeout, direct)
        }
        if (reply.status !in 200..299) {
            val message = runCatching { org.json.JSONObject(reply.body).optString("error").take(240) }.getOrNull()
            throw IOException(message?.takeIf(String::isNotBlank) ?: "Desktop returned HTTP ${reply.status}")
        }
        return reply.body
    }

    private fun execute(request: Request, transport: OkHttpClient, timeoutSeconds: Long = 20, direct: Boolean = false): String {
        val call = transport.newCall(request)
        call.timeout().timeout(timeoutSeconds, TimeUnit.SECONDS)
        try {
            call.execute().use { response ->
                if (response.code == 404 && request.url.encodedPath == "/api/v1/webrtc") throw WebRtcUnavailable()
                if (response.code == 401) {
                    val message = if (request.url.encodedPath.endsWith("/pair"))
                        "This QR code has expired or was used. Show a new code on the PC."
                    else "The desktop rejected this token. Pair again or generate a fresh token."
                    throw DesktopTokenRejected(message)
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
            if (isTailnetDesktopIpv4(request.url.host) &&
                (failure is SocketException || failure is InterruptedIOException || failure is java.io.EOFException ||
                    (failure is SSLException && failure.cause !is CertificateException && failure !is javax.net.ssl.SSLPeerUnverifiedException))) {
                throw DesktopTailnetUnavailable(
                    "Can’t reach $endpoint over Tailscale. Sign in to built-in Tailscale on both devices and scan the PC’s new QR.", failure
                )
            }
            val message = when (failure) {
                is InterruptedIOException, is ConnectException, is NoRouteToHostException, is java.net.UnknownHostException -> {
                    if (direct) throw IOException("Can’t reach the PC at $endpoint. Check Internet access in Droplet PC and its router.", failure)
                    throw DesktopLanUnavailable("Can’t reach $endpoint. Check that both devices are on the same local network and use Allow local network in Droplet for Windows. Guest Wi-Fi and VPNs can block this connection.", failure)
                }
                is SSLException -> "Could not verify the desktop’s HTTPS identity. Use a fresh QR or access token from the PC."
                else -> throw failure
            }
            throw IOException(message, failure)
        }
    }

    @Synchronized
    private fun transport(endpoint: HttpUrl, pin: String?, direct: Boolean = false): OkHttpClient {
        if (pin == null) return client
        require(pin.matches(Regex("[A-Za-z0-9_-]{43}"))) { "Invalid desktop identity in pairing code" }
        val tailnet = isTailnetDesktopIpv4(endpoint.host)
        val key = "${endpoint.host}:${endpoint.port}|$pin|$direct"
        val saved = when {
            tailnet -> pinnedTailnetClient
            direct -> pinnedInternetClient
            else -> pinnedLanClient
        }
        saved?.takeIf { it.first == key }?.let { return it.second }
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
        if (tailnet || isPrivateDesktopIpv4(endpoint.host)) builder.proxy(Proxy.NO_PROXY)
        if (tailnet) builder.socketFactory(embedded.sockets)
        if (tailnet || direct) builder.retryOnConnectionFailure(false)
        return builder.build().also {
            when {
                tailnet -> pinnedTailnetClient = key to it
                direct -> pinnedInternetClient = key to it
                else -> pinnedLanClient = key to it
            }
        }
    }

    private fun readToken(): String {
        val raw = prefs.getString("token", null) ?: error("Pair a desktop in Settings first")
        return unseal(raw)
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

internal fun parseDirectDesktopAddress(value: String): HttpUrl {
    val url = requireNotNull(value.trim().toHttpUrlOrNull()) { "Enter a valid HTTPS address for the PC." }
    require(url.isHttps && url.username.isEmpty() && url.password.isEmpty() &&
        url.encodedPath == "/" && url.query == null && url.fragment == null) {
        "Enter an HTTPS address with only a hostname or IP address and optional port."
    }
    return url
}

internal fun parseTailnetDesktopAddress(value: String): HttpUrl {
    val url = parseDirectDesktopAddress(value)
    require(isTailnetDesktopIpv4(url.host) && url.port == 46328) {
        "Copy the PC’s Tailscale HTTPS address with port 46328 from Mobile pairing."
    }
    return url
}

internal fun isTailnetDesktopIpv4(host: String): Boolean {
    val bytes = host.split('.').map { it.toIntOrNull() ?: return false }
    return bytes.size == 4 && bytes.all { it in 0..255 } && bytes[0] == 100 && bytes[1] in 64..127
}

internal data class CompactDesktopPairing(val address: String, val ticket: String, val pin: String)

internal fun readTailnetPairingQr(payload: String): Pair<String, String> {
    val uri = Uri.parse(payload.trim())
    require(uri.isHierarchical && uri.scheme == "droplet" && uri.authority == "desktop" &&
        uri.path.isNullOrEmpty() && uri.fragment == null && uri.queryParameterNames == setOf("v", "data") &&
        uri.getQueryParameters("v") == listOf("4") && uri.getQueryParameters("data").size == 1) {
        "Scan the Tailscale QR shown in Droplet PC."
    }
    val pairing = decodeCompactDesktopPairing(uri.getQueryParameter("data").orEmpty(), tailnet = true)
    return pairing.address to "droplet-pc.${pairing.pin}.${pairing.ticket}"
}

internal fun decodeCompactDesktopPairing(encoded: String, tailnet: Boolean = false): CompactDesktopPairing {
    require(encoded.matches(Regex("[A-Za-z0-9_-]{94}"))) { "Invalid desktop pairing code" }
    val bytes = requireNotNull(encoded.decodeBase64()?.toByteArray()) { "Invalid desktop pairing code" }
    require(bytes.size == 70) { "Invalid desktop pairing code" }
    val ip = bytes.take(4).joinToString(".") { (it.toInt() and 255).toString() }
    val port = ((bytes[4].toInt() and 255) shl 8) or (bytes[5].toInt() and 255)
    if (tailnet) {
        require(isTailnetDesktopIpv4(ip) && port == 46328) { "This QR does not contain a Droplet Tailscale address." }
    } else {
        require(port > 0 && isPrivateDesktopIpv4(ip)) { "This pairing code does not contain a local IPv4 address" }
    }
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
