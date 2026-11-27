package com.eclipsevault.droplet.data.settings

import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey

enum class TransferProfile(val label: String, val detail: String, val defaultHours: Int) {
    OVERNIGHT("Overnight seeding", "Prioritize seeding on unmetered networks.", 8),
    BATTERY("Battery saver", "Run one transfer at a time with lower speed and power use.", 4),
    TRAVEL("Travel", "Limit bandwidth and keep transfers on unmetered networks.", 1);

    companion object {
        fun fromId(id: String?): TransferProfile? = entries.firstOrNull { it.name == id }
    }
}

object TransferProfiles {
    val active = stringPreferencesKey("transfer_profile_active")
    val expires = longPreferencesKey("transfer_profile_expires")
    val previous = stringPreferencesKey("transfer_profile_previous")
    val previousExpires = longPreferencesKey("transfer_profile_previous_expires")
    val saved = stringPreferencesKey("transfer_profile_saved")

    suspend fun activate(repository: SettingsRepository, profile: TransferProfile, hours: Int) {
        repository.update { prefs ->
            val now = System.currentTimeMillis()
            val oldId = prefs[active]
            val oldExpires = prefs[expires] ?: 0L
            if (oldId != profile.name && oldExpires > now) {
                if (oldId != null) prefs[previous] = oldId
                prefs[previousExpires] = oldExpires
            }
            prefs[active] = profile.name
            prefs[saved] = profile.name
            prefs[expires] = now + hours.coerceIn(1, 24) * 3_600_000L
        }
    }

    suspend fun reset(repository: SettingsRepository) {
        repository.update {
            it.remove(active)
            it.remove(expires)
            it.remove(previous)
            it.remove(previousExpires)
        }
    }
}

fun DropletSettings.activeTransferProfile(now: Long = System.currentTimeMillis()): TransferProfile? =
    TransferProfile.fromId(transferProfileId)?.takeIf { transferProfileExpires > now }
        ?: TransferProfile.fromId(previousTransferProfileId)?.takeIf { previousTransferProfileExpires > now }

fun DropletSettings.effectiveTransferSettings(now: Long = System.currentTimeMillis()): DropletSettings {
    fun cap(current: Int, limit: Int) = if (current == 0) limit else minOf(current, limit)
    val profile = when (activeTransferProfile(now)) {
        TransferProfile.OVERNIGHT -> copy(wifiOnly = true, maxActiveDownloads = 0, keepSeedingOnComplete = true)
        TransferProfile.BATTERY -> copy(
            maxActiveDownloads = minOf(maxActiveDownloads, 1),
            maxActiveSeeds = minOf(maxActiveSeeds, 1),
            maxDownloadSpeedKiB = cap(maxDownloadSpeedKiB, 2_048),
            maxUploadSpeedKiB = cap(maxUploadSpeedKiB, 128),
            keepCpuAwakeWhileDownloading = false,
            keepWifiAwakeWhileDownloading = false
        )
        TransferProfile.TRAVEL -> copy(
            wifiOnly = true,
            maxActiveDownloads = minOf(maxActiveDownloads, 1),
            maxDownloadSpeedKiB = cap(maxDownloadSpeedKiB, 1_024),
            maxUploadSpeedKiB = cap(maxUploadSpeedKiB, 128)
        )
        null -> this
    }
    val local = java.util.Calendar.getInstance().apply { timeInMillis = now }
    val minute = local.get(java.util.Calendar.HOUR_OF_DAY) * 60 + local.get(java.util.Calendar.MINUTE)
    if (!speedScheduleEnabled || !speedWindowContains(minute, speedScheduleStart, speedScheduleEnd)) return profile
    return profile.copy(
        maxDownloadSpeedKiB = if (scheduledDownloadKiB > 0) cap(profile.maxDownloadSpeedKiB, scheduledDownloadKiB) else profile.maxDownloadSpeedKiB,
        maxUploadSpeedKiB = if (scheduledUploadKiB > 0) cap(profile.maxUploadSpeedKiB, scheduledUploadKiB) else profile.maxUploadSpeedKiB
    )
}

internal fun speedWindowContains(minute: Int, start: Int, end: Int): Boolean = when {
    start == end -> true
    start < end -> minute in start until end
    else -> minute >= start || minute < end
}
