package com.eclipsevault.droplet.core.update

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.eclipsevault.droplet.BuildConfig
import com.eclipsevault.droplet.R
import com.eclipsevault.droplet.ui.screens.UpdatesActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class AppRelease(val version: String, val notes: String, val apkUrl: String, val sha256: String, val size: Long)
data class UpdateUi(
    val busy: Boolean = false,
    val release: AppRelease? = null,
    val progress: Float? = null,
    val message: String? = null,
    val availableApk: File? = null
)

@Serializable
internal data class GithubRelease(
    @SerialName("tag_name") val tag: String,
    val body: String? = null,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val assets: List<GithubAsset> = emptyList()
)

@Serializable
internal data class GithubAsset(
    val name: String,
    @SerialName("browser_download_url") val url: String,
    val digest: String? = null,
    val size: Long = 0
)

internal fun GithubRelease.updateFor(installed: String, includePreviews: Boolean = false): AppRelease? {
    val version = tag.removePrefix("v")
        .let { if (prerelease && includePreviews && it.endsWith("-preview")) it.removeSuffix("-preview") else it }
    if (draft || (prerelease && (!includePreviews || tag != "v$version-preview")) ||
        !isNewerVersion(version, installed)) return null
    val asset = assets.singleOrNull { it.name == "Droplet-$version.apk" } ?: return null
    val digest = asset.digest?.removePrefix("sha256:")?.lowercase() ?: return null
    if (!digest.matches(Regex("[0-9a-f]{64}")) || asset.size !in 1..MAX_APK_SIZE) return null
    val url = asset.url.toHttpUrlOrNull() ?: return null
    if (!url.isHttps || url.host != "github.com" || url.port != 443 || url.query != null ||
        url.pathSegments != listOf("solah438-hub", "droplet", "releases", "download", tag, asset.name)) return null
    return AppRelease(version, body.orEmpty().take(8_000), asset.url, digest, asset.size)
}

internal fun isNewerVersion(candidate: String, installed: String): Boolean {
    fun components(value: String): List<Int>? {
        if (!value.matches(Regex("[0-9]+\\.[0-9]+\\.[0-9]+"))) return null
        return value.split('.').map { it.toIntOrNull() ?: return null }
    }
    val newParts = components(candidate) ?: return false
    val currentParts = components(installed) ?: return false
    return newParts.zip(currentParts).firstOrNull { it.first != it.second }
        ?.let { it.first > it.second } ?: false
}

private const val MAX_APK_SIZE = 256L * 1024 * 1024
private const val WORK_NAME = "droplet-update-reminder"
private const val CHANNEL = "droplet_updates"
private const val NOTIFICATION_ID = 8651
private const val RELEASE_URL = "https://api.github.com/repos/solah438-hub/droplet/releases/latest"
private const val PREVIEW_URL = "https://api.github.com/repos/solah438-hub/droplet/releases?per_page=12"

class AppUpdates(private val context: Context) {
    private val prefs = context.getSharedPreferences("app_updates", Context.MODE_PRIVATE)
    private val client = OkHttpClient.Builder()
        .followSslRedirects(false)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true }
    private val _ui = MutableStateFlow(UpdateUi())
    val ui = _ui.asStateFlow()
    private val _reminders = MutableStateFlow(prefs.getBoolean("daily_reminders", true))
    val reminders = _reminders.asStateFlow()
    private val _previewUpdates = MutableStateFlow(prefs.getBoolean("preview_updates", false))
    val previewUpdates = _previewUpdates.asStateFlow()

    fun schedule() {
        val workManager = WorkManager.getInstance(context)
        if (!_reminders.value) {
            workManager.cancelUniqueWork(WORK_NAME)
            context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
            return
        }
        val request = PeriodicWorkRequestBuilder<UpdateReminderWorker>(24, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        workManager.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun setReminders(enabled: Boolean) {
        prefs.edit().putBoolean("daily_reminders", enabled).apply()
        _reminders.value = enabled
        schedule()
    }

    fun setPreviewUpdates(enabled: Boolean) {
        if (_ui.value.busy) return
        prefs.edit().putBoolean("preview_updates", enabled).apply()
        _previewUpdates.value = enabled
        _ui.value = UpdateUi()
        context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
    }

    internal suspend fun latestRelease(): AppRelease? = withContext(Dispatchers.IO) {
        val includePreviews = _previewUpdates.value
        val request = Request.Builder().url(if (includePreviews) PREVIEW_URL else RELEASE_URL)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .build()
        client.newCall(request).execute().use { response ->
            if (response.code == 404) return@use null
            if (!response.isSuccessful) throw IOException("GitHub returned HTTP ${response.code}")
            val source = response.body?.source() ?: throw IOException("Missing release information")
            val limit = if (includePreviews) 1024 * 1024L else 128 * 1024L
            if (source.request(limit + 1)) throw IOException("Release information is too large")
            val body = source.readUtf8()
            if (includePreviews) {
                json.decodeFromString<List<GithubRelease>>(body)
                    .mapNotNull { it.updateFor(BuildConfig.VERSION_NAME, includePreviews = true) }
                    .reduceOrNull { newest, candidate ->
                        if (isNewerVersion(candidate.version, newest.version)) candidate else newest
                    }
            } else json.decodeFromString<GithubRelease>(body).updateFor(BuildConfig.VERSION_NAME)
        }
    }

    suspend fun check() {
        if (_ui.value.busy) return
        _ui.value = _ui.value.copy(busy = true, message = null)
        try {
            val release = latestRelease()
            _ui.value = UpdateUi(
                release = release,
                message = if (release == null) "You have the latest available build." else null
            )
        } catch (cancelled: CancellationException) {
            _ui.value = _ui.value.copy(busy = false)
            throw cancelled
        } catch (error: Exception) {
            _ui.value = _ui.value.copy(busy = false, message = "Couldn't check for updates. ${error.message.orEmpty()}")
        }
    }

    suspend fun download() {
        val state = _ui.value
        val release = state.release ?: return
        if (state.busy) return
        _ui.value = state.copy(busy = true, progress = 0f, message = null, availableApk = null)
        try {
            val verified = withContext(Dispatchers.IO) { downloadVerified(release) }
            _ui.value = UpdateUi(release = release, availableApk = verified)
        } catch (cancelled: CancellationException) {
            _ui.value = _ui.value.copy(busy = false, progress = null)
            throw cancelled
        } catch (error: Exception) {
            _ui.value = UpdateUi(release = release, message = "Couldn't prepare the update. ${error.message.orEmpty()}")
        }
    }

    private suspend fun downloadVerified(release: AppRelease): File {
        val folder = File(context.cacheDir, "updates").apply { mkdirs() }
        val apk = File(folder, "droplet-update.apk")
        val temp = File(folder, "droplet-update.part.apk")
        val digest = MessageDigest.getInstance("SHA-256")
        try {
            val request = Request.Builder().url(release.apkUrl).build()
            client.newCall(request).execute().use { response ->
                val host = response.request.url.host
                check(response.isSuccessful && response.request.url.isHttps &&
                    (host == "github.com" || host.endsWith(".githubusercontent.com"))) {
                    "GitHub couldn't deliver the APK"
                }
                val body = checkNotNull(response.body) { "Missing APK" }
                val buffer = ByteArray(64 * 1024)
                var received = 0L
                body.byteStream().use { input ->
                    temp.outputStream().use { output ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            received += count
                            check(received <= release.size) { "Unexpected APK size" }
                            digest.update(buffer, 0, count)
                            output.write(buffer, 0, count)
                            _ui.value = _ui.value.copy(progress = (received.toDouble() / release.size).toFloat())
                        }
                    }
                }
                check(received == release.size) { "The APK download is incomplete" }
            }
            val checksum = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
            check(checksum == release.sha256) { "APK checksum does not match the release" }
            verifyPackage(temp)
            check(!apk.exists() || apk.delete()) { "Couldn't replace the cached APK" }
            check(temp.renameTo(apk)) { "Couldn't save the verified APK" }
            return apk
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    @Suppress("DEPRECATION")
    private fun verifyPackage(apk: File) {
        val manager = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val candidate = checkNotNull(manager.getPackageArchiveInfo(apk.absolutePath, flags)) { "Invalid Android package" }
        val installed = manager.getPackageInfo(context.packageName, flags)
        fun signers(info: PackageInfo) =
            (if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures)
                ?.toSet().orEmpty()
        check(candidate.packageName == context.packageName) { "The APK belongs to a different app" }
        check(PackageInfoCompat.getLongVersionCode(candidate) > PackageInfoCompat.getLongVersionCode(installed)) {
            "The APK isn't newer than the installed version"
        }
        check(signers(installed).isNotEmpty() && signers(candidate) == signers(installed)) {
            "The APK signing certificate doesn't match the installed app"
        }
    }

    fun installIntent(): Intent? {
        val apk = _ui.value.availableApk?.takeIf { it.isFile } ?: return null
        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            return Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        return Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    internal fun remind(release: AppRelease) {
        if (!_reminders.value || (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "App updates", NotificationManager.IMPORTANCE_DEFAULT))
        }
        val open = PendingIntent.getActivity(
            context, NOTIFICATION_ID, Intent(context, UpdatesActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        manager.notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_droplet_status)
                .setContentTitle("Droplet ${release.version} is available")
                .setContentText("Review what's new and install the update.")
                .setAutoCancel(true)
                .setContentIntent(open)
                .build()
        )
    }
}

class UpdateReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val updates = (applicationContext as com.eclipsevault.droplet.DropletApplication).appUpdates
        if (!updates.reminders.value) return Result.success()
        return try {
            updates.latestRelease()?.let(updates::remind)
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: IOException) {
            if (runAttemptCount < 2) Result.retry() else Result.success()
        } catch (error: Exception) {
            Result.success()
        }
    }
}
