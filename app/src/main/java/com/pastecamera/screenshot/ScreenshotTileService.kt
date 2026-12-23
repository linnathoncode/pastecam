package com.pastecamera.screenshot

// Quick Settings tile: one tap screenshots the screen straight into Pastecam, never into the gallery.

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class ScreenshotTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        // A one-shot action, not a toggle: keep the tile in its "available" look.
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        // Screenshots of the lock screen aren't useful, and capture needs the phone unlocked anyway.
        if (isLocked) unlockAndRun { startCapture() } else startCapture()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun startCapture() {
        // Collapsing the shade first keeps it out of the screenshot.
        // The first tap offers to do away with Android's prompt; from then on the tile goes straight to capturing.
        val intent = if (ScreenshotSetupActivity.shouldOffer(this)) {
            ScreenshotSetupActivity.tileIntent(this)
        } else {
            ScreenshotActivity.intent(this)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pending = PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            startActivityAndCollapse(pending)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
