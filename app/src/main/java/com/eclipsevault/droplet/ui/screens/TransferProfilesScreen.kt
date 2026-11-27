package com.eclipsevault.droplet.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.eclipsevault.droplet.DropletApplication
import com.eclipsevault.droplet.data.settings.DropletSettings
import com.eclipsevault.droplet.data.settings.TransferProfile
import com.eclipsevault.droplet.data.settings.TransferProfiles
import com.eclipsevault.droplet.data.settings.activeTransferProfile
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun TransferProfilesContent(settings: DropletSettings) {
    val context = LocalContext.current
    val repository = (context.applicationContext as DropletApplication).settingsRepository
    val scope = rememberCoroutineScope()
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }
    val active = settings.activeTransferProfile(now)
    var hours by remember { mutableIntStateOf(4) }
    OneUiSectionCard {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(active?.label ?: "Standard settings", style = MaterialTheme.typography.titleLarge)
            Text("Choose a temporary profile. Add the Droplet profile tile in Android Quick Settings for one-tap access.")
            if (active != null) TextButton(onClick = { scope.launch { TransferProfiles.reset(repository) } }) {
                Text("Return to standard settings")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 4, 8).forEach { duration ->
                    FilterChip(selected = hours == duration, onClick = { hours = duration }, label = { Text("${duration}h") })
                }
            }
        }
    }
    TransferProfile.entries.forEach { profile ->
        OneUiSectionCard {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(profile.label, style = MaterialTheme.typography.titleMedium)
                Text(profile.detail, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = { scope.launch { TransferProfiles.activate(repository, profile, hours) } }) {
                    Text("Use for ${hours}h")
                }
            }
        }
    }
}
