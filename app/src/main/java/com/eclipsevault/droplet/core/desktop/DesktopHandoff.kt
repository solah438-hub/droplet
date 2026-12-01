package com.eclipsevault.droplet.core.desktop

import android.content.Context
import android.net.Uri
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.net.ssl.SSLContext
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
private data class DesktopJobList(val jobs: List<DesktopJob> = emptyList())

@Serializable
private data class DesktopEnrollment(val ticket: String, val name: String)

@Serializable
private data class DesktopEnrollmentResult(val token: String)

class DesktopHandoff(context: Context) {
    private val prefs = context.getSharedPreferences("desktop_handoff", Context.MODE_PRIVATE)
    private val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .callTimeout(20, TimeUnit.SECONDS).build()
    private var pinnedClient: Pair<String, OkHttpClient>? = null
    private val _connected = MutableStateFlow(false)
    val connected = _connected.asStateFlow()
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }
    val address: String get() = prefs.getString("endpoint", "").orEmpty()
    val isPaired: Boolean get() = address.isNotBlank() && prefs.contains("token")

    suspend fun pairFromQr(payload: String): List<DesktopJob> {
        val uri = Uri.parse(payload.trim())
        require(uri.isHierarchical && uri.scheme == "droplet" && uri.authority == "desktop") {
            "Scan the pairing QR code shown in Droplet for Windows"
        }
        val version = uri.getQueryParameter("v")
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
        require(secret.matches(Regex("[A-Za-z0-9_-]{43}"))) { "Invalid desktop pairing ticket" }
        val token = withContext(Dispatchers.IO) {
            val endpoint = parseAddress(url)
            val body = json.encodeToString(DesktopEnrollment(secret, Build.MODEL.orEmpty().take(80)))
            val request = Request.Builder().url(endpoint.newBuilder().addPathSegments("api/v1/pair").build())
                .header("Accept", "application/json").post(body.toRequestBody(JSON_TYPE)).build()
            json.decodeFromString<DesktopEnrollmentResult>(execute(request, transport(endpoint, pin))).token
        }
        return pair(url, token, pin)
    }

    suspend fun pair(server: String, token: String, pin: String? = null): List<DesktopJob> = withContext(Dispatchers.IO) {
        val endpoint = parseAddress(server)
        val (accessToken, identity) = if (pin == null) parseManualDesktopCredential(token) else token.trim() to pin
        require(accessToken.length in 16..512 && accessToken.all { it.code in 33..126 }) {
            "Enter the access token from your desktop app"
        }
        val jobs = listJobs(endpoint, accessToken, identity)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, encryptionKey())
        val sealed = Base64.encodeToString(cipher.iv + cipher.doFinal(accessToken.toByteArray()), Base64.NO_WRAP)
        check(prefs.edit().putString("endpoint", endpoint.toString()).putString("token", sealed)
            .putString("pin", identity).commit()) {
            "Could not save the desktop pairing"
        }
        _connected.value = true
        jobs
    }

    fun unpair() {
        prefs.edit().clear().apply()
        _connected.value = false
    }

    suspend fun jobs(): List<DesktopJob> = withContext(Dispatchers.IO) {
        val endpoint = address
        try {
            listJobs(parseAddress(endpoint), readToken(), prefs.getString("pin", null)).also {
                if (isPaired && address == endpoint) _connected.value = true
            }
        } catch (failure: Exception) {
            if (address == endpoint) _connected.value = false
            throw failure
        }
    }

    suspend fun send(job: DesktopJobRequest): DesktopJob = withContext(Dispatchers.IO) {
        val endpoint = parseAddress(address)
        val body = json.encodeToString(job)
        val request = request(endpoint, readToken()).post(body.toRequestBody(JSON_TYPE)).build()
        json.decodeFromString<DesktopJob>(execute(request, transport(endpoint, prefs.getString("pin", null))))
    }

    private fun listJobs(endpoint: HttpUrl, token: String, pin: String?): List<DesktopJob> =
        json.decodeFromString<DesktopJobList>(execute(request(endpoint, token).build(), transport(endpoint, pin), 4)).jobs

    private fun request(endpoint: HttpUrl, token: String): Request.Builder =
        Request.Builder().url(endpoint.newBuilder().addPathSegments("api/v1/jobs").build())
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")

    private fun execute(request: Request, transport: OkHttpClient, timeoutSeconds: Long = 20): String {
        val call = transport.newCall(request)
        call.timeout().timeout(timeoutSeconds, TimeUnit.SECONDS)
        call.execute().use { response ->
            if (response.code == 401) throw IOException("Desktop access was revoked. Pair again to reconnect.")
            if (!response.isSuccessful) throw IOException("Desktop returned HTTP ${response.code}")
            val source = response.body?.source() ?: throw IOException("Missing desktop response")
            if (source.request(256 * 1024L + 1)) throw IOException("Desktop response is too large")
            return source.readUtf8()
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
        return client.newBuilder().sslSocketFactory(tls.socketFactory, trust)
            // The scanned public key identifies this PC even when its LAN address changes.
            .hostnameVerifier { host, _ -> host == endpoint.host }
            .build().also { pinnedClient = key to it }
    }

    private fun readToken(): String {
        val raw = prefs.getString("token", null) ?: error("Pair a desktop in Settings first")
        val encoded = Base64.decode(raw, Base64.NO_WRAP)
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
