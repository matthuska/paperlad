package io.github.matthuska.paperlad.ui.settings

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.AddToHomeScreen
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Commit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Numbers
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.matthuska.paperlad.AppContainer
import io.github.matthuska.paperlad.AppInfo
import io.github.matthuska.paperlad.quick.QuickScan
import io.github.matthuska.paperlad.ui.components.TooltipIconButton

/** Navigation entry point: wires the ViewModel to the stateless [SettingsScreen]. */
@Composable
fun SettingsRoute(container: AppContainer, onBack: () -> Unit) {
    val viewModel: SettingsViewModel = viewModel(
        factory = viewModelFactory {
            initializer { SettingsViewModel(container.settings, container::paperlessApi) }
        },
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    SettingsScreen(
        state = state,
        urlField = viewModel.urlField,
        tokenField = viewModel.tokenField,
        appInfo = container.appInfo,
        onBack = onBack,
        onTestConnection = viewModel::testConnection,
        onSave = viewModel::save,
        onMessageShown = viewModel::messageShown,
        onAddTile = if (QuickScan.canRequestTile()) {
            { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) QuickScan.requestTile(context, viewModel::showMessage) }
        } else {
            null
        },
        onPinShortcut = if (QuickScan.canPinShortcut(context)) {
            { QuickScan.pinShortcut(context) }
        } else {
            null
        },
    )
}

/**
 * M3 pattern for a secondary screen: a large top app bar that collapses as
 * the content scrolls, an up button, outlined text fields for the form, and
 * grouped list items under section headers.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: SettingsUiState,
    urlField: TextFieldState,
    tokenField: TextFieldState,
    appInfo: AppInfo,
    onBack: () -> Unit,
    onTestConnection: () -> Unit,
    onSave: () -> Unit,
    onMessageShown: () -> Unit,
    onAddTile: (() -> Unit)? = null,
    onPinShortcut: (() -> Unit)? = null,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbarHostState.showSnackbar(it)
            onMessageShown()
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    TooltipIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onBack)
                },
                scrollBehavior = scrollBehavior,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState()),
        ) {
            SectionHeader("Paperless server")
            ServerForm(state, urlField, tokenField, onTestConnection, onSave)

            if (onAddTile != null || onPinShortcut != null) {
                SectionHeader("Quick scan")
                onAddTile?.let {
                    ActionItem(Icons.Outlined.Widgets, "Add Quick Settings tile", "Scan from the notification shade", it)
                }
                onPinShortcut?.let {
                    ActionItem(Icons.Outlined.AddToHomeScreen, "Add to home screen", "A Scan icon that opens the scanner", it)
                }
            }

            SectionHeader("About")
            InfoItem(Icons.Outlined.Info, "Version", appInfo.versionName)
            InfoItem(Icons.Outlined.Numbers, "Build", appInfo.buildNumber.toString())
            InfoItem(Icons.Outlined.Commit, "Commit", appInfo.commit)
        }
    }
}

@Composable
private fun ServerForm(
    state: SettingsUiState,
    urlField: TextFieldState,
    tokenField: TextFieldState,
    onTestConnection: () -> Unit,
    onSave: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    var showToken by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            state = urlField,
            label = { Text("Server URL") },
            placeholder = { Text("http://paperless.tailnet.ts.net:8000") },
            supportingText = { Text(state.urlError ?: "Plain http:// only works with a *.ts.net address") },
            isError = state.urlError != null,
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        // Secure text field: masks the token, blocks copying it, and offers a show/hide toggle.
        OutlinedSecureTextField(
            state = tokenField,
            label = { Text("API token") },
            supportingText = { Text(state.tokenError ?: "In Paperless: My Profile → API Auth Token") },
            isError = state.tokenError != null,
            textObfuscationMode = if (showToken) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
            trailingIcon = {
                TooltipIconButton(
                    icon = if (showToken) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                    label = if (showToken) "Hide token" else "Show token",
                    onClick = { showToken = !showToken },
                )
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            onKeyboardAction = { focusManager.clearFocus() },
            modifier = Modifier.fillMaxWidth(),
        )

        // Button hierarchy: Save is the primary action (filled), testing is secondary (outlined).
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        ) {
            OutlinedButton(
                onClick = onTestConnection,
                enabled = state.connection != ConnectionState.Testing,
            ) { Text("Test connection") }
            Button(onClick = onSave, enabled = state.hasUnsavedChanges) { Text("Save") }
        }

        ConnectionStatus(state.connection)
    }
}

/** Result of the last connection test, in M3 colour roles (error container for failures). */
@Composable
private fun ConnectionStatus(connection: ConnectionState) {
    val colors = MaterialTheme.colorScheme
    when (connection) {
        ConnectionState.Idle -> Unit
        ConnectionState.Testing -> StatusCard(
            containerColor = colors.surfaceContainerHigh,
            contentColor = colors.onSurface,
            leading = { CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 3.dp) },
            text = "Connecting…",
        )
        is ConnectionState.Connected -> StatusCard(
            containerColor = colors.secondaryContainer,
            contentColor = colors.onSecondaryContainer,
            leading = { Icon(Icons.Outlined.CheckCircle, contentDescription = null) },
            text = buildString {
                append("Connected")
                connection.info.serverVersion?.let { append(" to Paperless-ngx $it") }
                connection.info.apiVersion?.let { append(" (API v$it)") }
            },
        )
        is ConnectionState.Failed -> StatusCard(
            containerColor = colors.errorContainer,
            contentColor = colors.onErrorContainer,
            leading = { Icon(Icons.Outlined.ErrorOutline, contentDescription = null) },
            text = connection.message,
        )
    }
}

@Composable
private fun StatusCard(
    containerColor: Color,
    contentColor: Color,
    leading: @Composable () -> Unit,
    text: String,
) {
    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            leading()
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 24.dp, end = 16.dp, bottom = 8.dp),
    )
}

@Composable
private fun ActionItem(icon: ImageVector, label: String, description: String, onClick: () -> Unit) {
    ListItem(
        supportingContent = { Text(description) },
        leadingContent = { Icon(icon, contentDescription = null) },
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(label)
    }
}

@Composable
private fun InfoItem(icon: ImageVector, label: String, value: String) {
    ListItem(
        supportingContent = { Text(value) },
        leadingContent = { Icon(icon, contentDescription = null) },
    ) {
        Text(label)
    }
}
