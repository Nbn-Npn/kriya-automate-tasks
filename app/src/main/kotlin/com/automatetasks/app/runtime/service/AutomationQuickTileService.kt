package com.automatetasks.app.runtime.service

import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.automatetasks.app.R

class AutomationQuickTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        syncTileState(isTileActive)
    }

    override fun onClick() {
        super.onClick()
        val nextActive = !isTileActive
        isTileActive = nextActive
        syncTileState(nextActive)

        val broadcastIntent = Intent(ACTION_QUICK_TILE_TRIGGER).apply {
            setPackage(packageName)
            putExtra(EXTRA_TILE_ACTIVE, nextActive)
        }
        sendBroadcast(broadcastIntent)

        AutomationForegroundService.onTriggerDispatched?.invoke(
            TRIGGER_QUICK_TILE,
            mapOf("active" to nextActive.toString()),
        )
    }

    private fun syncTileState(active: Boolean) {
        val tile = qsTile ?: return
        tile.label = getString(R.string.app_name)
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }

    companion object {
        const val ACTION_QUICK_TILE_TRIGGER = "com.automatetasks.app.ACTION_QUICK_TILE_TRIGGER"
        const val EXTRA_TILE_ACTIVE = "extra_tile_active"
        private const val TRIGGER_QUICK_TILE = "trg_quick_tile"

        @Volatile
        var isTileActive: Boolean = false
    }
}
