package io.github.matthuska.paperlad

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.matthuska.paperlad.quick.LaunchRequest
import io.github.matthuska.paperlad.quick.toLaunchRequest
import io.github.matthuska.paperlad.ui.nav.PaperladNavHost
import io.github.matthuska.paperlad.ui.theme.PaperladTheme

class MainActivity : ComponentActivity() {
    /** Set when a shortcut, the Quick Settings tile or a share asks the scan screen to act. */
    private var request by mutableStateOf<LaunchRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Only for a fresh launch: not after rotation, and not when reopened from Recents
        // (which replays the original intent).
        val fromHistory = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (savedInstanceState == null && !fromHistory) request = intent.toLaunchRequest()

        val container = (application as PaperladApp).container
        setContent {
            PaperladTheme {
                PaperladNavHost(
                    container = container,
                    request = request,
                    onRequestHandled = { request = null },
                )
            }
        }
    }

    // singleTop: a shortcut tap or share while the app is already on top arrives here.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.toLaunchRequest()?.let { request = it }
    }
}
