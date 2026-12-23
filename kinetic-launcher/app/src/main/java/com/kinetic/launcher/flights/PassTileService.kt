package com.kinetic.launcher.flights

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** "Boarding pass" quick-settings tile: works from the lock screen too. */
class PassTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        val tile = qsTile ?: return
        val now = System.currentTimeMillis()
        val next = FlightRules.upcoming(FlightStore.load(this), now).firstOrNull()
        tile.state = if (next != null) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "Boarding pass"
        tile.subtitle = next?.let { "${it.shown} ${FlightRules.dayWords(it, FlightRules.today(now))}".trim() } ?: "No flights"
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        super.onClick()
        val i = PassActivity.intent(this, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 1, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(i)
        }
    }
}
