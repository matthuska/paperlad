package io.github.matthuska.paperlad.ui.scan

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.SettingsEthernet
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumExtendedFloatingActionButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.matthuska.paperlad.AppContainer
import io.github.matthuska.paperlad.R
import io.github.matthuska.paperlad.data.uploads.PendingScan
import io.github.matthuska.paperlad.data.uploads.Upload
import io.github.matthuska.paperlad.data.uploads.UploadStatus
import io.github.matthuska.paperlad.notifications.displayName
import io.github.matthuska.paperlad.scan.rememberDocumentScanner
import io.github.matthuska.paperlad.ui.components.EmptyState
import io.github.matthuska.paperlad.ui.components.TooltipIconButton

/** Navigation entry point: wires the ViewModel, the scanner and permissions to [ScanScreen]. */
@Composable
fun ScanRoute(container: AppContainer, onOpenSettings: () -> Unit) {
    val viewModel: ScanViewModel = viewModel(
        factory = viewModelFactory { initializer { ScanViewModel(container.uploads, container.settings) } },
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val startScanner = rememberDocumentScanner(onScanned = viewModel::onScanned, onError = viewModel::onScannerError)

    // Android 13+ needs permission to show notifications. Ask in context, right
    // before the first scan; scanning goes ahead whatever the answer.
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        startScanner()
    }
    val onScan = {
        val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        if (needsPermission) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) else startScanner()
    }

    val uriHandler = LocalUriHandler.current
    ScanScreen(
        state = state,
        onScan = onScan,
        onOpenSettings = onOpenSettings,
        onOpenDocument = { documentId ->
            state.serverUrl?.resolve("documents/$documentId/details")?.let { uriHandler.openUri(it.toString()) }
        },
        onUpload = viewModel::upload,
        onDiscard = viewModel::discard,
        onRetry = viewModel::retry,
        onRemove = viewModel::remove,
        onMessageShown = viewModel::messageShown,
    )
}

/**
 * Start destination. M3 pattern: the screen's single most important action
 * (Scan) is an extended FAB that shrinks to an icon while the list is
 * scrolled; the content is the list of recent uploads, or an empty state.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ScanScreen(
    state: ScanUiState,
    onScan: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDocument: (documentId: Int) -> Unit,
    onUpload: (title: String?) -> Unit,
    onDiscard: () -> Unit,
    onRetry: (Long) -> Unit,
    onRemove: (Long) -> Unit,
    onMessageShown: () -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val fabExpanded by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbarHostState.showSnackbar(it, withDismissAction = true, duration = SnackbarDuration.Long)
            onMessageShown()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = { TooltipIconButton(Icons.Outlined.Settings, "Settings", onOpenSettings) },
            )
        },
        floatingActionButton = {
            // Until a server is set up, "Open settings" is the screen's one primary action.
            if (state.loaded && state.serverConfigured) {
                MediumExtendedFloatingActionButton(
                    onClick = onScan,
                    expanded = fabExpanded,
                    icon = { Icon(Icons.Outlined.DocumentScanner, contentDescription = "Scan") },
                    text = { Text("Scan") },
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.Center,
        ) {
            when {
                !state.loaded -> Unit
                state.uploads.isEmpty() && !state.serverConfigured -> EmptyState(
                    icon = Icons.Outlined.SettingsEthernet,
                    title = "Connect to Paperless",
                    body = "Add your server address and API token, then scan away.",
                    action = { Button(onClick = onOpenSettings) { Text("Open settings") } },
                )
                state.uploads.isEmpty() -> EmptyState(
                    icon = Icons.Outlined.CloudUpload,
                    title = "No uploads yet",
                    body = "Scan a document and paperlad sends it straight to Paperless. " +
                        "Your recent uploads and their status show up here.",
                )
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    // Room below the last item so the FAB never covers it.
                    contentPadding = PaddingValues(bottom = 112.dp),
                ) {
                    item {
                        Text(
                            "Recent uploads",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 8.dp),
                        )
                    }
                    items(state.uploads, key = { it.id }) { upload ->
                        UploadItem(
                            upload = upload,
                            onRetry = { onRetry(upload.id) },
                            onRemove = { onRemove(upload.id) },
                            onOpen = upload.documentId?.let { id -> { onOpenDocument(id) } },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }
    }

    state.pendingScan?.let { scan ->
        TitleDialog(scan = scan, onUpload = onUpload, onDiscard = onDiscard)
    }
}

/**
 * One upload: status icon, name, status line, and actions where the user can
 * do something. Consumed uploads open the document in Paperless when tapped.
 */
@Composable
private fun UploadItem(
    upload: Upload,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
    onOpen: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val isFailed = upload.status == UploadStatus.FAILED || upload.status == UploadStatus.REJECTED
    ListItem(
        modifier = if (onOpen != null) modifier.clickable(onClickLabel = "Open in Paperless", onClick = onOpen) else modifier,
        leadingContent = {
            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                when (upload.status) {
                    UploadStatus.QUEUED -> Icon(Icons.Outlined.Schedule, contentDescription = "Queued", tint = colors.onSurfaceVariant)
                    UploadStatus.UPLOADING -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp)
                    UploadStatus.UPLOADED -> Icon(Icons.Outlined.CloudDone, contentDescription = "Uploaded", tint = colors.primary)
                    UploadStatus.FAILED -> Icon(Icons.Outlined.ErrorOutline, contentDescription = "Failed", tint = colors.error)
                    UploadStatus.CONSUMED -> Icon(Icons.Outlined.TaskAlt, contentDescription = "In Paperless", tint = colors.primary)
                    UploadStatus.REJECTED -> Icon(Icons.Outlined.Block, contentDescription = "Rejected by Paperless", tint = colors.error)
                }
            }
        },
        supportingContent = {
            Text(
                statusLine(upload),
                color = if (isFailed) colors.error else colors.onSurfaceVariant,
                maxLines = if (isFailed) 3 else 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = when (upload.status) {
            UploadStatus.FAILED -> {
                {
                    Row {
                        TooltipIconButton(Icons.Outlined.Refresh, "Retry", onRetry)
                        TooltipIconButton(Icons.Outlined.Close, "Remove", onRemove)
                    }
                }
            }
            UploadStatus.QUEUED -> {
                { TooltipIconButton(Icons.Outlined.Close, "Cancel upload", onRemove) }
            }
            UploadStatus.REJECTED -> {
                { TooltipIconButton(Icons.Outlined.Close, "Remove", onRemove) }
            }
            UploadStatus.CONSUMED -> onOpen?.let { open ->
                { TooltipIconButton(Icons.AutoMirrored.Outlined.OpenInNew, "Open in Paperless", open) }
            }
            else -> null
        },
    ) {
        Text(upload.displayName(), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun statusLine(upload: Upload): String {
    val pages = if (upload.pageCount == 1) "1 page" else "${upload.pageCount} pages"
    val time = DateUtils.getRelativeTimeSpanString(
        upload.createdAt,
        System.currentTimeMillis(),
        DateUtils.MINUTE_IN_MILLIS,
    )
    return when (upload.status) {
        UploadStatus.QUEUED -> upload.error?.let { "Will retry: $it" } ?: "Waiting to upload · $pages"
        UploadStatus.UPLOADING -> "Uploading · $pages"
        // While error is null the consumption check is still running.
        UploadStatus.UPLOADED -> if (upload.error == null) "Uploaded, Paperless is processing it · $pages" else "Uploaded · $pages · $time"
        UploadStatus.FAILED -> upload.error ?: "Upload failed"
        UploadStatus.CONSUMED -> "In Paperless · $pages · $time"
        UploadStatus.REJECTED -> upload.error ?: "Paperless couldn't process it"
    }
}

/**
 * Shown after each scan. M3 dialog: icon, headline, one optional field, a
 * confirming and a dismissing text button. Tapping outside doesn't discard
 * the scan by accident; Back does.
 */
@Composable
private fun TitleDialog(scan: PendingScan, onUpload: (String?) -> Unit, onDiscard: () -> Unit) {
    val title = rememberTextFieldState()
    val focusRequester = remember { FocusRequester() }
    val upload = { onUpload(title.text.toString()) }

    AlertDialog(
        onDismissRequest = onDiscard,
        properties = DialogProperties(dismissOnClickOutside = false),
        icon = { Icon(Icons.Outlined.DocumentScanner, contentDescription = null) },
        title = { Text("Upload scan") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(if (scan.pageCount == 1) "1 page scanned." else "${scan.pageCount} pages scanned.")
                OutlinedTextField(
                    state = title,
                    label = { Text("Title (optional)") },
                    supportingText = { Text("Leave empty to let Paperless name it") },
                    lineLimits = TextFieldLineLimits.SingleLine,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    onKeyboardAction = { upload() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                )
            }
        },
        confirmButton = { TextButton(onClick = upload) { Text("Upload") } },
        dismissButton = { TextButton(onClick = onDiscard) { Text("Discard") } },
    )

    LaunchedEffect(Unit) { focusRequester.requestFocus() }
}
