package io.github.matthuska.paperlad.ui.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import io.github.matthuska.paperlad.AppContainer
import io.github.matthuska.paperlad.quick.LaunchRequest
import io.github.matthuska.paperlad.ui.scan.ScanRoute
import io.github.matthuska.paperlad.ui.settings.SettingsRoute
import kotlinx.serialization.Serializable

// Type-safe routes: each destination is a @Serializable object (or class, when
// it takes arguments, e.g. a future `DocumentRoute(val id: Int)`).
@Serializable object ScanRoute
@Serializable object SettingsRoute

@Composable
fun PaperladNavHost(
    container: AppContainer,
    request: LaunchRequest? = null,
    onRequestHandled: () -> Unit = {},
) {
    val navController = rememberNavController()
    // Quick scans and shares always land on the scan screen, even if Settings is open.
    LaunchedEffect(request) {
        if (request != null) navController.popBackStack(ScanRoute, inclusive = false)
    }
    NavHost(navController = navController, startDestination = ScanRoute) {
        composable<ScanRoute> {
            ScanRoute(
                container,
                onOpenSettings = { navController.navigate(SettingsRoute) },
                request = request,
                onRequestHandled = onRequestHandled,
            )
        }
        composable<SettingsRoute> {
            SettingsRoute(container, onBack = { navController.popBackStack() })
        }
    }
}
