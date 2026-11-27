package com.eclipsevault.droplet.core.desktop

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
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
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@Serializable
data class DesktopJobRequest(
    val infoHash: String,
    val name: String,
    val magnet: String? = null,
    val torrentBase64: String? = null,
    val filePriorities: List<Int>? = null,
    val category: String? = null
)

@Serializable
data class DesktopJob(
    val id: String,
    val name: String,
    val state: String,
    val progress: Float = 0f,
    val message: String? = null
)

@Serializable
private data class DesktopJobList(val jobs: List<DesktopJob> = emptyList())

class DesktopHandoff(context: Context) {
    private val prefs = context.getSharedPreferences("desktop_handoff", Context.MODE_PRIVATE)
    private val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .callTimeout(20, TimeUnit.SECONDS).build()
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }
    val address: String get() = prefs.getString("endpoint", "").orEmpty()
    val isPaired: Boolean get() = address.isNotBlank() && prefs.contains("token")

    suspend fun pair(server: String, token: String): List<DesktopJob> = withContext(Dispatchers.IO) {
        val endpoint = parseAddress(server)
        require(token.length in 16..512 && token.all { it.code in 33..126 }) { "Enter the access token from your desktop app" }
        val jobs = listJobs(endpoint, token)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, encryptionKey())
        val sealed = Base64.encodeToString(cipher.iv + cipher.doFinal(token.toByteArray()), Base64.NO_WRAP)
        check(prefs.edit().putString("endpoint", endpoint.toString()).putString("token", sealed).commit()) {
            "Could not save the desktop pairing"
        }
        jobs
    }

    fun unpair() { prefs.edit().clear().apply() }

    suspend fun jobs(): List<DesktopJob> = withContext(Dispatchers.IO) {
        listJobs(parseAddress(address), readToken())
    }

    suspend fun send(job: DesktopJobRequest): DesktopJob = withContext(Dispatchers.IO) {
        val endpoint = parseAddress(address)
        val body = json.encodeToString(job)
        val request = request(endpoint, readToken()).post(body.toRequestBody(JSON_TYPE)).build()
        json.decodeFromString<DesktopJob>(execute(request))
    }

    private fun listJobs(endpoint: HttpUrl, token: String): List<DesktopJob> =
        json.decodeFromString<DesktopJobList>(execute(request(endpoint, token).build())).jobs

    private fun request(endpoint: HttpUrl, token: String): Request.Builder =
        Request.Builder().url(endpoint.newBuilder().addPathSegments("api/v1/jobs").build())
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")

    private fun execute(request: Request): String {
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Desktop returned HTTP ${response.code}")
            val source = response.body?.source() ?: throw IOException("Missing desktop response")
            if (source.request(256 * 1024L + 1)) throw IOException("Desktop response is too large")
            return source.readUtf8()
        }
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
