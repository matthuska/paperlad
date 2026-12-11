package io.github.matthuska.paperlad.quick

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * Quick Settings tile: one tap opens paperlad and starts the scanner. It's an
 * action, not an on/off switch, so it always shows as inactive.
 */
class ScanTileService : TileService() {
    override fun onStartListening() {
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        // On a locked phone, ask for the unlock first; the scanner needs the full app.
        if (isLocked) unlockAndRun(::openScanner) else openScanner()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openScanner() {
        val intent = QuickScan.scanIntent(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(
                PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
            )
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
