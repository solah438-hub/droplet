package com.eclipsevault.droplet.service

import com.eclipsevault.droplet.widget.TransferWidgets
import com.eclipsevault.droplet.core.torrent.StalledRecovery
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.eclipsevault.droplet.DropletApplication
import com.eclipsevault.droplet.MainActivity
import com.eclipsevault.droplet.R
import com.eclipsevault.droplet.core.Formatters
import com.eclipsevault.droplet.core.network.NetworkDiagnostics
import com.eclipsevault.droplet.core.storage.StorageUtils
import com.eclipsevault.droplet.core.torrent.SessionStatsUi
import com.eclipsevault.droplet.core.torrent.TorrentNotificationEvent
import com.eclipsevault.droplet.data.settings.DropletSettings
import com.eclipsevault.droplet.data.settings.effectiveTransferSettings
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.Calendar

class TorrentService : Service() {

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e("DropletService", "Unhandled service coroutine error", throwable)
    }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)
    private val notificationManager by lazy {
        getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }
    private val connectivityManager by lazy {
        getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    }
    private val powerManager by lazy {
        getSystemService(Context.POWER_SERVICE) as PowerManager
    }
    private val wifiManager by lazy {
        applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    }

    private val meteredUsage by lazy { getSharedPreferences("metered_usage", MODE_PRIVATE) }
    private var lastTrafficBytes = 0L
    private var lastTrafficSession = 0L
    @Volatile
    private var meteredBytesToday = 0L
    @Volatile
    private var meteredDay = -1

    private var cpuWakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    @Volatile
    private var latestSettings = DropletSettings()
    @Volatile
    private var settingsReady = false
    @Volatile
    private var isUnmeteredNetwork = true
    @Volatile
    private var isCharging = false
    @Volatile
    private var batteryPercent = 100
    @Volatile
    private var foregroundStarted = false
    @Volatile
    private var isShuttingDown = false
    @Volatile
    private var receiversRegistered = false
    @Volatile
    private var idleSinceMillis = 0L

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = evaluateRules()
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = evaluateRules()
        override fun onLost(network: Network) = evaluateRules()
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null) return
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (level >= 0 && scale > 0) {
                batteryPercent = (level * 100) / scale
            }
            evaluateRules()
        }
    }

    override fun onCreate() {
        super.onCreate()
        isShuttingDown = false
        idleSinceMillis = 0L
        activeInstance = this
        if (!promoteToForeground()) {
            stopSelf()
            return
        }

        val app = application as DropletApplication
        runCatching { connectivityManager.registerDefaultNetworkCallback(networkCallback) }
        runCatching {
            ContextCompat.registerReceiver(
                this,
                batteryReceiver,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            receiversRegistered = true
        }

        serviceScope.launch {
            app.settingsRepository.settingsFlow.collect { settings ->
                if (!isShuttingDown) {
                    latestSettings = settings
                    settingsReady = true
                    evaluateRules()
                }
            }
        }

        serviceScope.launch {
            combine(
                app.torrentEngine.sessionStats,
                app.settingsRepository.settingsFlow
            ) { stats, settings -> stats to settings }
                .collect { (stats, settings) ->
                    if (foregroundStarted && !isShuttingDown) {
                        sampleMeteredTraffic(stats)
                        updatePowerLocks(stats, settings.effectiveTransferSettings())
                        checkAutoStopWhenIdle(stats, settings)
                        runCatching {
                            notificationManager.notify(
                                NOTIFICATION_ID_SERVICE,
                                buildServiceNotification(stats, settings.showDetailedServiceNotification)
                            )
                        }
                    }
                }
        }

        serviceScope.launch {
            combine(app.torrentEngine.sessionStats, app.torrentEngine.torrents, ::Pair)
                .collect { (stats, items) ->
                    if (foregroundStarted && !isShuttingDown) {
                        app.transferAnalytics.sample(stats)
                        TransferWidgets.telemetry(this@TorrentService, stats, items)
                    }
                }
        }

        serviceScope.launch {
            val recovery = StalledRecovery()
            while (true) {
                val stats = app.torrentEngine.sessionStats.value
                val active = connectivityManager.activeNetwork
                val online = active?.let(connectivityManager::getNetworkCapabilities)
                    ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
                val allowed = foregroundStarted && !isShuttingDown && settingsReady && latestSettings.autoRecoverStalled &&
                    online && stats.isRunning && stats.pausedByRuleReason == null
                recovery.next(app.torrentEngine.torrents.value, allowed, android.os.SystemClock.elapsedRealtime())
                    ?.let(app.torrentEngine::recoverStalledTorrent)
                delay(10_000)
            }
        }

        serviceScope.launch {
            app.torrentEngine.events.collect { event ->
                if (isShuttingDown) return@collect
                when (event) {
                    is TorrentNotificationEvent.Finished -> {
                        if (latestSettings.notifyFinished) {
                            postAlertNotification(
                                id = event.infoHash.hashCode(),
                                title = "Download complete",
                                body = event.name,
                                targetInfoHash = event.infoHash
                            )
                        }
                    }
                    is TorrentNotificationEvent.Error -> {
                        if (latestSettings.notifyErrors) {
                            postAlertNotification(
                                id = event.infoHash.hashCode() + 1,
                                title = "Torrent error: ${event.name}",
                                body = event.message,
                                targetInfoHash = event.infoHash
                            )
                        }
                    }
                }
            }
        }

        // Periodic rules + watch folder check every 30s
        serviceScope.launch {
            var ticks = 0
            while (isActive && !isShuttingDown) {
                evaluateRules()
                val intervalMinutes = latestSettings.watchFolderIntervalMinutes.coerceAtLeast(1)
                if (latestSettings.watchFolderEnabled &&
                    latestSettings.watchFolderTreeUri.isNotBlank() &&
                    ticks % (intervalMinutes * 2) == 0
                ) {
                    scanWatchFolderOnce(app, latestSettings)
                }
                ticks++
                delay(30_000L)
            }
        }
    }

    suspend fun scanWatchFolderNow() {
        val app = application as? DropletApplication ?: return
        scanWatchFolderOnce(app, latestSettings)
    }

    private suspend fun scanWatchFolderOnce(app: DropletApplication, settings: DropletSettings) {
        val treeUri = settings.watchFolderTreeUri
        if (treeUri.isBlank()) return
        val docs = StorageUtils.listTreeTorrents(this, treeUri)
        if (docs.isEmpty()) return

        val savePosix = StorageUtils.resolveTreeUriToPosixPath(this, settings.defaultSaveTreeUri)
            ?: settings.defaultSavePath
        val saveDir = File(savePosix).apply { runCatching { if (!exists()) mkdirs() } }
        val safExport = if (settings.defaultSaveTreeUri.isNotBlank() &&
            StorageUtils.resolveTreeUriToPosixPath(this, settings.defaultSaveTreeUri) == null
        ) settings.defaultSaveTreeUri else ""

        for (doc in docs) {
            val key = doc.documentId.ifBlank { doc.uri.toString() }
            if (app.torrentRepository.hasWatchImported(key)) continue
            val bytes = runCatching {
                contentResolver.openInputStream(doc.uri)?.use { it.readBytes() }
            }.getOrNull() ?: continue
            val res = app.torrentEngine.addTorrentBytes(
                bytes = bytes,
                saveDir = saveDir,
                selectedFileIndices = null,
                sequential = settings.sequentialByDefault,
                startImmediately = true,
                safExportTreeUri = safExport
            )
            if (res.isSuccess) {
                app.torrentRepository.markWatchImported(key)
                if (settings.watchFolderDeleteAfterImport) {
                    StorageUtils.deleteSafDocument(this, doc.uri)
                }
            }
        }
    }

    private fun updatePowerLocks(stats: SessionStatsUi, settings: DropletSettings) {
        val isActivelyDownloading = stats.downloadingCount > 0 && stats.pausedByRuleReason == null
        val wantCpu = settings.keepCpuAwakeWhileDownloading && isActivelyDownloading
        val wantWifi = settings.keepWifiAwakeWhileDownloading && isActivelyDownloading

        if (wantCpu) {
            if (cpuWakeLock == null) {
                runCatching {
                    cpuWakeLock = powerManager.newWakeLock(
                        PowerManager.PARTIAL_WAKE_LOCK,
                        "Droplet::DownloadCpuWakeLock"
                    ).apply { setReferenceCounted(false) }
                }
            }
            if (cpuWakeLock?.isHeld == false) {
                runCatching { cpuWakeLock?.acquire(60 * 60 * 1000L) }
            }
        } else {
            releaseCpuLock()
        }

        if (wantWifi) {
            if (wifiLock == null) {
                runCatching {
                    @Suppress("DEPRECATION")
                    val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                    } else {
                        WifiManager.WIFI_MODE_FULL_HIGH_PERF
                    }
                    wifiLock = wifiManager.createWifiLock(mode, "Droplet::DownloadWifiLock").apply {
                        setReferenceCounted(false)
                    }
                }
            }
            if (wifiLock?.isHeld == false) {
                runCatching { wifiLock?.acquire() }
            }
        } else {
            releaseWifiLock()
        }
    }

    private fun releaseCpuLock() {
        runCatching {
            if (cpuWakeLock?.isHeld == true) cpuWakeLock?.release()
        }
    }

    private fun releaseWifiLock() {
        runCatching {
            if (wifiLock?.isHeld == true) wifiLock?.release()
        }
    }

    private fun checkAutoStopWhenIdle(stats: SessionStatsUi, settings: DropletSettings) {
        if (!settings.autoStopServiceWhenIdle) {
            idleSinceMillis = 0L
            return
        }
        val isBusy = stats.activeCount > 0 || stats.downloadingCount > 0 || stats.pausedByRuleReason != null
        if (isBusy) {
            idleSinceMillis = 0L
            return
        }
        val now = System.currentTimeMillis()
        if (idleSinceMillis == 0L) {
            idleSinceMillis = now
        } else if (now - idleSinceMillis >= 60_000L) {
            Log.i("DropletService", "Auto-stopping idle TorrentService after 60s inactivity")
            performShutdown()
        }
    }

    private fun promoteToForeground(): Boolean {
        return try {
            createChannels()
            val stats = (application as? DropletApplication)?.torrentEngine?.sessionStats?.value
                ?: SessionStatsUi()
            val initialNotif = buildServiceNotification(stats, showDetailed = true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID_SERVICE,
                    initialNotif,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(NOTIFICATION_ID_SERVICE, initialNotif)
            }
            foregroundStarted = true
            true
        } catch (t: Throwable) {
            foregroundStarted = false
            Log.e("DropletService", "Failed to promote TorrentService to foreground", t)
            false
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as DropletApplication
        if (intent?.action == ACTION_SHUTDOWN) {
            performShutdown()
            return START_NOT_STICKY
        }
        isShuttingDown = false
        if (!foregroundStarted && !promoteToForeground()) {
            stopSelf()
            return START_NOT_STICKY
        }
        when (intent?.action) {
            ACTION_PAUSE_ALL -> app.torrentEngine.pauseAll()
            ACTION_RESUME_ALL -> app.torrentEngine.resumeAll()
            ACTION_SCAN_WATCH_FOLDER -> serviceScope.launch { scanWatchFolderNow() }
        }
        return START_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        Log.i("DropletService", "Android background transfer time limit reached")
        performShutdown()
    }

    private fun performShutdown() {
        TransferWidgets.stopped(this)
        isShuttingDown = true
        foregroundStarted = false
        releaseCpuLock()
        releaseWifiLock()
        serviceScope.cancel()
        val app = application as? DropletApplication
        app?.torrentEngine?.stop()
        runCatching { app?.torrentStreamServer?.stop() }
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        runCatching { notificationManager.cancel(NOTIFICATION_ID_SERVICE) }
        stopSelf()
    }

    override fun onDestroy() {
        isShuttingDown = true
        foregroundStarted = false
        TransferWidgets.stopped(this)
        if (activeInstance === this) {
            activeInstance = null
        }
        releaseCpuLock()
        releaseWifiLock()
        runCatching { connectivityManager.unregisterNetworkCallback(networkCallback) }
        if (receiversRegistered) {
            runCatching { unregisterReceiver(batteryReceiver) }
            receiversRegistered = false
        }
        val app = application as? DropletApplication
        app?.torrentEngine?.stop()
        runCatching { app?.torrentStreamServer?.stop() }
        serviceScope.cancel()
        runCatching { notificationManager.cancel(NOTIFICATION_ID_SERVICE) }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun todayKey(): Int = Calendar.getInstance().let {
        it.get(Calendar.YEAR) * 1000 + it.get(Calendar.DAY_OF_YEAR)
    }

    private fun sampleMeteredTraffic(stats: SessionStatsUi) {
        if (!stats.isRunning) return
        val today = todayKey()
        if (meteredDay != today) {
            meteredDay = today
            meteredBytesToday = if (meteredUsage.getInt("day", -1) == today) {
                meteredUsage.getLong("bytes", 0L)
            } else 0L
        }
        if (lastTrafficSession != stats.sessionGeneration) {
            lastTrafficSession = stats.sessionGeneration
            lastTrafficBytes = 0L
        }
        val delta = (stats.sessionTrafficBytes - lastTrafficBytes).coerceAtLeast(0L)
        lastTrafficBytes = stats.sessionTrafficBytes
        if (!isUnmeteredNetwork && delta > 0L) {
            val before = meteredBytesToday
            meteredBytesToday = before + delta
            meteredUsage.edit().putInt("day", today).putLong("bytes", meteredBytesToday).apply()
            val limit = latestSettings.meteredLimitMiB.toLong() * 1024L * 1024L
            if (limit > 0L && before < limit && meteredBytesToday >= limit) evaluateRules()
        }
    }

    private fun evaluateRules() {
        if (isShuttingDown || !settingsReady) return
        val activeNetwork = connectivityManager.activeNetwork
        val caps = activeNetwork?.let { connectivityManager.getNetworkCapabilities(it) }
        isUnmeteredNetwork = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true

        val s = latestSettings.effectiveTransferSettings()
        val vpnBlocked = s.vpnKillSwitch && NetworkDiagnostics.defaultVpnInterface(this) == null
        val effectiveStoragePath = StorageUtils.resolveTreeUriToPosixPath(this, s.defaultSaveTreeUri)
            ?.takeIf { it.isNotBlank() }
            ?: s.defaultSavePath
        val lowStorageTriggered = if (s.pauseOnLowStorage && effectiveStoragePath.isNotBlank()) {
            val freeBytes = StorageUtils.getStorageFreeSpaceBytes(effectiveStoragePath)
            freeBytes >= 0L && freeBytes < s.lowStorageThresholdMb.toLong() * 1024L * 1024L
        } else false

        val usedToday = if (meteredDay == todayKey()) meteredBytesToday
            else if (meteredUsage.getInt("day", -1) == todayKey()) meteredUsage.getLong("bytes", 0L)
            else 0L
        val meteredLimitReached = !isUnmeteredNetwork && s.meteredLimitMiB > 0 &&
            usedToday >= s.meteredLimitMiB.toLong() * 1024L * 1024L &&
            System.currentTimeMillis() >= s.meteredOverrideUntilMillis
        val reason = when {
            meteredLimitReached -> "Daily metered data limit reached"
            lowStorageTriggered -> "Paused: Low disk space (< ${s.lowStorageThresholdMb} MB)"
            s.wifiOnly && !isUnmeteredNetwork -> "Waiting for Wi-Fi / unmetered network"
            s.chargingOnly && !isCharging -> "Waiting for device charger"
            s.pauseOnLowBattery && !isCharging && batteryPercent <= s.lowBatteryThreshold ->
                "Paused on low battery ($batteryPercent%)"
            s.scheduleEnabled && !isWithinSchedule(s.scheduleStartMinute, s.scheduleEndMinute) ->
                "Outside scheduled active hours"
            else -> null
        }
        val engine = (application as DropletApplication).torrentEngine
        engine.setRulePauseReason(reason, enforceForForcedTorrents = meteredLimitReached)
        engine.start(latestSettings, vpnBlocked)
    }

    private fun isWithinSchedule(startMin: Int, endMin: Int): Boolean {
        val cal = Calendar.getInstance()
        val now = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return if (startMin <= endMin) {
            now in startMin..endMin
        } else {
            now >= startMin || now <= endMin
        }
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val serviceChannel = NotificationChannel(
                CHANNEL_SERVICE,
                getString(R.string.notification_channel_service),
                NotificationManager.IMPORTANCE_LOW
            )
            val alertsChannel = NotificationChannel(
                CHANNEL_ALERTS,
                getString(R.string.notification_channel_alerts),
                NotificationManager.IMPORTANCE_DEFAULT
            )
            notificationManager.createNotificationChannel(serviceChannel)
            notificationManager.createNotificationChannel(alertsChannel)
        }
    }

    private fun actionBroadcastIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, TorrentNotificationReceiver::class.java).setAction(action)
        return PendingIntent.getBroadcast(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildServiceNotification(
        stats: SessionStatsUi,
        showDetailed: Boolean
    ): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            stats.primaryActiveHash?.let { putExtra(EXTRA_TARGET_INFO_HASH, it) }
        }
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val pauseIntent = actionBroadcastIntent(ACTION_PAUSE_ALL, REQ_PAUSE_ALL)
        val resumeIntent = actionBroadcastIntent(ACTION_RESUME_ALL, REQ_RESUME_ALL)
        val shutdownIntent = actionBroadcastIntent(ACTION_SHUTDOWN, REQ_SHUTDOWN)

        val isActivelyDownloading = stats.downloadingCount > 0 && stats.pausedByRuleReason == null
        val smallIconRes = if (isActivelyDownloading) {
            android.R.drawable.stat_sys_download
        } else {
            R.drawable.ic_droplet_status
        }

        val title = when {
            stats.pausedByRuleReason != null -> "${getString(R.string.app_name)} • Rule Paused"
            isActivelyDownloading -> "${getString(R.string.app_name)} • Downloading (${stats.downloadingCount})"
            stats.activeCount > 0 -> "${getString(R.string.app_name)} • Seeding (${stats.activeCount})"
            stats.pausedCount > 0 -> "${getString(R.string.app_name)} • Paused"
            else -> "${getString(R.string.app_name)} • Ready"
        }

        val subText = when {
            stats.pausedByRuleReason != null -> "Rule Active"
            isActivelyDownloading && stats.avgDownloadProgressPct > 0 -> "${stats.avgDownloadProgressPct}% • DHT ${stats.dhtNodes}"
            stats.activeCount > 0 || isActivelyDownloading -> "DHT ${stats.dhtNodes}"
            stats.pausedCount > 0 -> "${stats.pausedCount} paused"
            else -> "Idle"
        }

        val compactText = when {
            stats.pausedByRuleReason != null -> stats.pausedByRuleReason
            !showDetailed -> "Active: ${stats.activeCount} • Paused: ${stats.pausedCount} • DHT: ${stats.dhtNodes}"
            isActivelyDownloading ->
                "↓ ${Formatters.formatSpeed(stats.downloadRateBytes)}  •  ↑ ${Formatters.formatSpeed(stats.uploadRateBytes)}"
            stats.activeCount > 0 ->
                "↑ ${Formatters.formatSpeed(stats.uploadRateBytes)}  •  Seeding ${stats.activeCount}"
            stats.pausedCount > 0 ->
                "Paused (${stats.pausedCount} ${if (stats.pausedCount == 1) "torrent" else "torrents"})"
            else -> "Ready for magnets and .torrent transfers"
        }

        val throttleSummary = buildList {
            if (stats.downloadLimitKiB > 0) add("↓ ${stats.downloadLimitKiB} KiB/s")
            if (stats.uploadLimitKiB > 0) add("↑ ${stats.uploadLimitKiB} KiB/s")
        }.joinToString(" / ")

        val expandedText = buildString {
            append(compactText)
            if (showDetailed) {
                if (stats.activeTransferSummary.isNotBlank()) {
                    append("\n").append(stats.activeTransferSummary)
                }
                append("\nActive: ${stats.activeCount}  •  Paused: ${stats.pausedCount}  •  DHT Nodes: ${stats.dhtNodes}")
                if (throttleSummary.isNotEmpty()) {
                    append("\nSpeed Cap: $throttleSummary")
                }
            }
        }

        val accentColor = when {
            stats.pausedByRuleReason != null -> 0xFFD97706.toInt()
            isActivelyDownloading -> 0xFF006494.toInt()
            stats.activeCount > 0 -> 0xFF059669.toInt()
            else -> 0xFF006494.toInt()
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_SERVICE)
            .setSmallIcon(smallIconRes)
            .setColor(accentColor)
            .setContentTitle(title)
            .setContentText(compactText)
            .setSubText(subText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(expandedText))
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(android.R.drawable.ic_media_pause, getString(R.string.action_pause_all), pauseIntent)
            .addAction(android.R.drawable.ic_media_play, getString(R.string.action_resume_all), resumeIntent)
            .addAction(android.R.drawable.ic_lock_power_off, getString(R.string.action_shutdown), shutdownIntent)

        if (isActivelyDownloading) {
            val pct = stats.avgDownloadProgressPct.coerceIn(0, 100)
            if (pct == 0) {
                builder.setProgress(0, 0, true)
            } else {
                builder.setProgress(100, pct, false)
            }
        } else {
            builder.setProgress(0, 0, false)
        }

        return builder.build()
    }

    private fun postAlertNotification(id: Int, title: String, body: String, targetInfoHash: String? = null) {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (!targetInfoHash.isNullOrBlank()) {
                putExtra(EXTRA_TARGET_INFO_HASH, targetInfoHash)
            }
        }
        val openIntent = PendingIntent.getActivity(
            this,
            id,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val isError = title.startsWith("Torrent error", ignoreCase = true)
        val notification = NotificationCompat.Builder(this, CHANNEL_ALERTS)
            .setSmallIcon(
                if (isError) android.R.drawable.stat_notify_error else android.R.drawable.stat_sys_download_done
            )
            .setColor(if (isError) 0xFFDC2626.toInt() else 0xFF059669.toInt())
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(if (isError) NotificationCompat.CATEGORY_ERROR else NotificationCompat.CATEGORY_STATUS)
            .setGroup("droplet_transfer_events")
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()
        runCatching {
            notificationManager.notify(id, notification)
            if (notificationManager.activeNotifications.count { it.notification.group == "droplet_transfer_events" } > 1) {
                val summary = NotificationCompat.Builder(this, CHANNEL_ALERTS)
                    .setSmallIcon(R.drawable.ic_droplet_status)
                    .setContentTitle("Droplet transfer alerts")
                    .setContentText("Completion and error updates")
                    .setGroup("droplet_transfer_events")
                    .setGroupSummary(true)
                    .setOnlyAlertOnce(true)
                    .setContentIntent(openIntent)
                    .build()
                notificationManager.notify(8652, summary)
            }
        }
    }

    companion object {
        const val CHANNEL_SERVICE = "droplet_service_channel"
        const val CHANNEL_ALERTS = "droplet_alerts_channel"
        const val NOTIFICATION_ID_SERVICE = 1001
        const val EXTRA_TARGET_INFO_HASH = "com.eclipsevault.droplet.EXTRA_TARGET_INFO_HASH"
        const val ACTION_PAUSE_ALL = "com.eclipsevault.droplet.ACTION_PAUSE_ALL"
        const val ACTION_RESUME_ALL = "com.eclipsevault.droplet.ACTION_RESUME_ALL"
        const val ACTION_SHUTDOWN = "com.eclipsevault.droplet.ACTION_SHUTDOWN"
        const val ACTION_SCAN_WATCH_FOLDER = "com.eclipsevault.droplet.ACTION_SCAN_WATCH_FOLDER"
        private const val REQ_PAUSE_ALL = 101
        private const val REQ_RESUME_ALL = 102
        private const val REQ_SHUTDOWN = 103

        @Volatile
        private var activeInstance: TorrentService? = null

        fun start(context: Context): Boolean {
            return runCatching {
                val intent = Intent(context, TorrentService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                true
            }.onFailure { err ->
                Log.w("DropletService", "Unable to start TorrentService", err)
            }.getOrDefault(false)
        }

        fun scanWatchFolderNow(context: Context) {
            val running = activeInstance
            if (running != null) {
                running.serviceScope.launch { running.scanWatchFolderNow() }
            } else {
                runCatching {
                    val intent = Intent(context, TorrentService::class.java).setAction(ACTION_SCAN_WATCH_FOLDER)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        context.startForegroundService(intent)
                    } else {
                        context.startService(intent)
                    }
                }
            }
        }

        fun shutdown(context: Context) {
            val app = context.applicationContext as? DropletApplication
            val runningService = activeInstance
            if (runningService != null) {
                runningService.performShutdown()
            } else {
                app?.torrentEngine?.stop()
                runCatching { context.stopService(Intent(context, TorrentService::class.java)) }
                runCatching {
                    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    nm.cancel(NOTIFICATION_ID_SERVICE)
                }
            }
        }
    }
}

class TorrentNotificationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? DropletApplication ?: return
        when (intent.action) {
            TorrentService.ACTION_PAUSE_ALL -> {
                app.torrentEngine.pauseAll()
            }
            TorrentService.ACTION_RESUME_ALL -> {
                app.torrentEngine.resumeAll()
                if (!app.torrentEngine.isSessionRunning()) {
                    TorrentService.start(context)
                }
            }
            TorrentService.ACTION_SHUTDOWN -> {
                TorrentService.shutdown(context)
            }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            // Android 15+ (API 35+) prohibits starting dataSync foreground services from BOOT_COMPLETED
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                return
            }
            val app = context.applicationContext as? DropletApplication ?: return
            CoroutineScope(Dispatchers.IO).launch {
                runCatching {
                    val flow = app.settingsRepository.settingsFlow
                    flow.collect { settings ->
                        if (settings.autoStartOnBoot) {
                            TorrentService.start(context)
                        }
                        cancel()
                    }
                }
            }
        }
    }
}
