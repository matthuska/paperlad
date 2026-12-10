package io.github.matthuska.paperlad.ui.nav

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import io.github.matthuska.paperlad.AppContainer
import io.github.matthuska.paperlad.ui.scan.ScanRoute
import io.github.matthuska.paperlad.ui.settings.SettingsRoute
import kotlinx.serialization.Serializable

// Type-safe routes: each destination is a @Serializable object (or class, when
// it takes arguments, e.g. a future `DocumentRoute(val id: Int)`).
@Serializable object ScanRoute
@Serializable object SettingsRoute

@Composable
fun PaperladNavHost(container: AppContainer) {
    val navController = rememberNavController()
    NavHost(navController = navController, startDestination = ScanRoute) {
        composable<ScanRoute> {
            ScanRoute(container, onOpenSettings = { navController.navigate(SettingsRoute) })
        }
        composable<SettingsRoute> {
            SettingsRoute(container, onBack = { navController.popBackStack() })
        }
    }
}
