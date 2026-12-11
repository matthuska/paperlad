package io.github.matthuska.paperlad

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.matthuska.paperlad.quick.QuickScan
import io.github.matthuska.paperlad.ui.nav.PaperladNavHost
import io.github.matthuska.paperlad.ui.theme.PaperladTheme

class MainActivity : ComponentActivity() {
    /** Set when the launcher shortcut or Quick Settings tile asked to scan right away. */
    private var scanRequested by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Only for a fresh launch: not after rotation, and not when reopened from Recents
        // (which replays the original intent).
        val fromHistory = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (savedInstanceState == null && !fromHistory && QuickScan.isScanRequest(intent)) scanRequested = true

        val container = (application as PaperladApp).container
        setContent {
            PaperladTheme {
                PaperladNavHost(
                    container = container,
                    scanRequested = scanRequested,
                    onScanRequestHandled = { scanRequested = false },
                )
            }
        }
    }

    // singleTop: a shortcut tap while the app is already open arrives here.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (QuickScan.isScanRequest(intent)) scanRequested = true
    }
}
