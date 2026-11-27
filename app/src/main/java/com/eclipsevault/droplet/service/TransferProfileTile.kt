package com.eclipsevault.droplet.service

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.eclipsevault.droplet.DropletApplication
import com.eclipsevault.droplet.data.settings.TransferProfile
import com.eclipsevault.droplet.data.settings.TransferProfiles
import com.eclipsevault.droplet.data.settings.activeTransferProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class TransferProfileTile : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val settings get() = (application as DropletApplication).settingsRepository

    override fun onStartListening() {
        super.onStartListening()
        scope.launch { updateTile() }
    }

    override fun onClick() {
        super.onClick()
        scope.launch {
            val current = settings.settingsFlow.first()
            val active = current.activeTransferProfile()
            if (active == null) {
                val next = TransferProfile.fromId(current.savedTransferProfileId) ?: TransferProfile.BATTERY
                TransferProfiles.activate(settings, next, next.defaultHours)
            } else {
                TransferProfiles.reset(settings)
            }
            updateTile()
        }
    }

    private suspend fun updateTile() {
        val current = settings.settingsFlow.first()
        val active = current.activeTransferProfile()
        val tile = qsTile ?: return
        tile.label = active?.label ?: "Droplet profile"
        tile.state = if (active == null) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
        tile.updateTile()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
