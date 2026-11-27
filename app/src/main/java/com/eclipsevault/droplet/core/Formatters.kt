package com.eclipsevault.droplet.core

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ln
import kotlin.math.pow

object Formatters {

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = arrayOf("B", "KiB", "MiB", "GiB", "TiB")
        val digitGroups = (ln(bytes.toDouble()) / ln(1024.0)).toInt().coerceIn(0, units.lastIndex)
        val value = bytes / 1024.0.pow(digitGroups.toDouble())
        return if (digitGroups == 0) {
            "$bytes B"
        } else {
            String.format(Locale.US, "%.2f %s", value, units[digitGroups])
        }
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return "0 B/s"
        return "${formatBytes(bytesPerSec)}/s"
    }

    fun formatEta(seconds: Long): String {
        if (seconds < 0L || seconds >= 365L * 24 * 3600) return "∞"
        if (seconds == 0L) return "Done"
        val days = seconds / 86400
        val hours = (seconds % 86400) / 3600
        val minutes = (seconds % 3600) / 60
        val secs = seconds % 60
        return when {
            days > 0 -> "${days}d ${hours}h"
            hours > 0 -> "${hours}h ${minutes}m"
            minutes > 0 -> "${minutes}m ${secs}s"
            else -> "${secs}s"
        }
    }

    fun formatDuration(seconds: Long): String {
        if (seconds <= 0L) return "0s"
        val hours = seconds / 3600
        val minutes = (seconds % 3600) / 60
        val secs = seconds % 60
        return when {
            hours > 0 -> "${hours}h ${minutes}m"
            minutes > 0 -> "${minutes}m ${secs}s"
            else -> "${secs}s"
        }
    }

    fun formatDateTime(millis: Long): String {
        if (millis <= 0L) return "Unknown"
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
        return fmt.format(Date(millis))
    }

    fun formatMinutesOfDay(minutes: Int): String {
        val clamped = minutes.coerceIn(0, 1439)
        val h = clamped / 60
        val m = clamped % 60
        return String.format(Locale.US, "%02d:%02d", h, m)
    }

    fun normalizeMagnetOrHash(rawInput: String): String? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("magnet:?", ignoreCase = true)) {
            return trimmed
        }
        val hexRegex = Regex("^[a-fA-F0-9]{40}$")
        val base32Regex = Regex("^[a-zA-Z2-7]{32}$")
        val sha256HexRegex = Regex("^[a-fA-F0-9]{64}$")
        return when {
            hexRegex.matches(trimmed) -> "magnet:?xt=urn:btih:${trimmed.lowercase(Locale.US)}"
            base32Regex.matches(trimmed) -> "magnet:?xt=urn:btih:${trimmed.uppercase(Locale.US)}"
            sha256HexRegex.matches(trimmed) -> "magnet:?xt=urn:btmh:1220${trimmed.lowercase(Locale.US)}"
            else -> null
        }
    }

    fun safeUnitFloat(value: Float): Float =
        if (value.isFinite()) value.coerceIn(0f, 1f) else 0f

    fun safeNonNegFloat(value: Float): Float =
        if (value.isFinite() && value >= 0f) value else 0f
}
