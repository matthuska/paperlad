package io.github.matthuska.paperlad

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.matthuska.paperlad.ui.nav.PaperladNavHost
import io.github.matthuska.paperlad.ui.theme.PaperladTheme

/** The app's single Activity; all screens are Compose destinations inside it. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as PaperladApp).container
        setContent {
            PaperladTheme {
                PaperladNavHost(container)
            }
        }
    }
}
