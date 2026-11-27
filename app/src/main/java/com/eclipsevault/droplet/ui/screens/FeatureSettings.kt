package com.eclipsevault.droplet.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.MutablePreferences
import com.eclipsevault.droplet.core.Formatters
import com.eclipsevault.droplet.data.settings.DropletSettings
import com.eclipsevault.droplet.data.settings.SettingsRepository

@Composable
internal fun SpeedScheduleSettings(settings: DropletSettings, update: ((MutablePreferences) -> Unit) -> Unit) {
    OneUiSectionCard {
        OneUiSwitchRow(
            title = "Scheduled speed caps",
            subtitle = "Apply lower torrent limits on a daily schedule",
            checked = settings.speedScheduleEnabled,
            onCheckedChange = { enabled -> update { it[SettingsRepository.KEY_SPEED_SCHEDULE] = enabled } }
        )
        if (settings.speedScheduleEnabled) {
            var start by remember(settings.speedScheduleStart) { mutableStateOf(Formatters.formatMinutesOfDay(settings.speedScheduleStart)) }
            var end by remember(settings.speedScheduleEnd) { mutableStateOf(Formatters.formatMinutesOfDay(settings.speedScheduleEnd)) }
            var down by remember(settings.scheduledDownloadKiB) { mutableStateOf(settings.scheduledDownloadKiB.toString()) }
            var up by remember(settings.scheduledUploadKiB) { mutableStateOf(settings.scheduledUploadKiB.toString()) }
            val startMinute = parseClock(start)
            val endMinute = parseClock(end)
            val downLimit = down.toIntOrNull()?.takeIf { it in 0..2_097_151 }
            val upLimit = up.toIntOrNull()?.takeIf { it in 0..2_097_151 }
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Use device time in 24-hour format. Matching start and end times apply all day. A zero cap keeps the normal limit.", style = MaterialTheme.typography.bodySmall)
                ScheduleField("Start (HH:mm)", start) { start = it }
                ScheduleField("End (HH:mm)", end) { end = it }
                ScheduleField("Download (KiB/s)", down, KeyboardType.Number) { down = it }
                ScheduleField("Upload (KiB/s)", up, KeyboardType.Number) { up = it }
                Button(
                    enabled = startMinute != null && endMinute != null && downLimit != null && upLimit != null,
                    onClick = {
                        update {
                            it[SettingsRepository.KEY_SPEED_START] = requireNotNull(startMinute)
                            it[SettingsRepository.KEY_SPEED_END] = requireNotNull(endMinute)
                            it[SettingsRepository.KEY_SPEED_DOWN] = requireNotNull(downLimit)
                            it[SettingsRepository.KEY_SPEED_UP] = requireNotNull(upLimit)
                        }
                    }
                ) { Text("Save schedule") }
            }
        }
    }
}

private fun parseClock(value: String): Int? {
    val parts = value.trim().split(':')
    if (parts.size != 2) return null
    val hour = parts[0].toIntOrNull()?.takeIf { it in 0..23 } ?: return null
    val minute = parts[1].toIntOrNull()?.takeIf { it in 0..59 } ?: return null
    return hour * 60 + minute
}

@Composable
private fun ScheduleField(label: String, value: String, type: KeyboardType = KeyboardType.Text, change: (String) -> Unit) {
    OutlinedTextField(
        value, change, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = type)
    )
}

@Composable
internal fun OnlineSubtitleSettings(settings: DropletSettings, update: ((MutablePreferences) -> Unit) -> Unit) {
    OneUiSectionCard {
        OneUiSwitchRow(
            title = "Online subtitles",
            subtitle = "Find downloadable subtitles in the video player",
            checked = settings.onlineSubtitlesEnabled,
            onCheckedChange = { enabled -> update { it[SettingsRepository.KEY_ONLINE_SUBTITLES] = enabled } }
        )
        if (settings.onlineSubtitlesEnabled) {
            var open by remember(settings.openSubtitlesKey) { mutableStateOf(settings.openSubtitlesKey) }
            var sub by remember(settings.subDlKey) { mutableStateOf(settings.subDlKey) }
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Add either or both provider keys. Search sends the media title and language to the selected provider.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(open, { open = it }, label = { Text("OpenSubtitles.com API key") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, visualTransformation = PasswordVisualTransformation())
                OutlinedTextField(sub, { sub = it }, label = { Text("SubDL API key") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, visualTransformation = PasswordVisualTransformation())
                Button(onClick = {
                    update {
                        it[SettingsRepository.KEY_OPEN_SUBTITLES_KEY] = open.trim()
                        it[SettingsRepository.KEY_SUBDL_KEY] = sub.trim()
                    }
                }) { Text("Save provider keys") }
            }
        }
    }
}

@Composable
internal fun DirectDownloadsSettings(settings: DropletSettings, update: ((MutablePreferences) -> Unit) -> Unit) {
    OneUiSectionCard {
        OneUiSwitchRow(
            title = "Enable direct downloads",
            subtitle = "Show the HTTP and HTTPS queue in the Torrents menu",
            checked = settings.directDownloadsEnabled,
            onCheckedChange = { enabled -> update { it[SettingsRepository.KEY_DIRECT_DOWNLOADS] = enabled } }
        )
        Text("Android manages these transfers separately from BitTorrent. Existing downloads continue if you hide the queue.", modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall)
    }
}
