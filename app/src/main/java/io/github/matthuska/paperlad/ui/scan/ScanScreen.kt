package io.github.matthuska.paperlad.ui.scan

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MediumExtendedFloatingActionButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.matthuska.paperlad.R
import io.github.matthuska.paperlad.ui.components.EmptyState
import io.github.matthuska.paperlad.ui.components.TooltipIconButton
import kotlinx.coroutines.launch

/**
 * Start destination. M3 pattern: the screen's single most important action
 * (Scan) is an extended FAB; the content area shows recent uploads, or an
 * empty state until there are any.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ScanScreen(onOpenSettings: () -> Unit) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    TooltipIconButton(Icons.Outlined.Settings, "Settings", onOpenSettings)
                },
            )
        },
        floatingActionButton = {
            MediumExtendedFloatingActionButton(
                onClick = {
                    // The ML Kit scanner arrives in step 4.
                    scope.launch { snackbarHostState.showSnackbar("Scanning isn't wired up yet") }
                },
                icon = { Icon(Icons.Outlined.DocumentScanner, contentDescription = null) },
                text = { Text("Scan") },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.Center,
        ) {
            EmptyState(
                icon = Icons.Outlined.CloudUpload,
                title = "No uploads yet",
                body = "Scan a document and paperlad sends it straight to Paperless. " +
                    "Your recent uploads and their status show up here.",
            )
        }
    }
}
