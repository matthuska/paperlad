package io.github.matthuska.paperlad.quick

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import io.github.matthuska.paperlad.MainActivity
import io.github.matthuska.paperlad.R

/**
 * "Scan right away" entry points: a launcher shortcut (long-press the app
 * icon) and a Quick Settings tile. Both open [MainActivity] with [ACTION_SCAN].
 */
object QuickScan {
    const val ACTION_SCAN = "io.github.matthuska.paperlad.action.SCAN"
    private const val SHORTCUT_ID = "scan"

    fun isScanRequest(intent: Intent?): Boolean = intent?.action == ACTION_SCAN

    fun scanIntent(context: Context): Intent =
        Intent(ACTION_SCAN).setClass(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    /**
     * Dynamic rather than a static shortcuts.xml: static shortcuts hard-code
     * the package name, which differs for the .debug build.
     */
    fun scanShortcut(context: Context): ShortcutInfoCompat =
        ShortcutInfoCompat.Builder(context, SHORTCUT_ID)
            .setShortLabel(context.getString(R.string.shortcut_scan_short))
            .setLongLabel(context.getString(R.string.shortcut_scan_long))
            .setIcon(IconCompat.createWithResource(context, R.drawable.ic_shortcut_scan))
            .setIntent(scanIntent(context))
            .build()

    /** Called at app start; replaces the shortcut if it changed. */
    fun publishShortcut(context: Context) {
        ShortcutManagerCompat.pushDynamicShortcut(context, scanShortcut(context))
    }

    fun canPinShortcut(context: Context) = ShortcutManagerCompat.isRequestPinShortcutSupported(context)

    /** Asks the launcher to put a "Scan" icon on the home screen (it shows its own confirmation). */
    fun pinShortcut(context: Context) {
        ShortcutManagerCompat.requestPinShortcut(context, scanShortcut(context), null)
    }

    fun canRequestTile() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    /** Android 13+: the system asks the user whether to add the tile. [onResult] gets a short message. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun requestTile(context: Context, onResult: (String) -> Unit) {
        val statusBar = context.getSystemService(StatusBarManager::class.java)
        statusBar.requestAddTileService(
            ComponentName(context, ScanTileService::class.java),
            context.getString(R.string.tile_scan),
            Icon.createWithResource(context, R.drawable.ic_tile_scan),
            context.mainExecutor,
        ) { result ->
            onResult(
                when (result) {
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> "Tile added to Quick Settings"
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> "The tile is already in Quick Settings"
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED -> "Tile not added"
                    else -> "Couldn't add the tile; edit Quick Settings to add it by hand"
                },
            )
        }
    }
}
