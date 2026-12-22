package com.lawrencedepp.see

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class SeeOverlayTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        val prefs = getSharedPreferences("overlay_settings", MODE_PRIVATE)
        val enabled = !prefs.getBoolean("overlay_enabled", true)
        prefs.edit().putBoolean("overlay_enabled", enabled).apply()
        refreshTile()
    }

    private fun refreshTile() {
        qsTile?.let { tile ->
            val enabled = getSharedPreferences("overlay_settings", MODE_PRIVATE)
                .getBoolean("overlay_enabled", true)
            tile.state = if (enabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            tile.label = SeeText.t(this, if (enabled) "See ظاهر" else "See مخفي", if (enabled) "See visible" else "See hidden")
            tile.updateTile()
        }
    }
}
