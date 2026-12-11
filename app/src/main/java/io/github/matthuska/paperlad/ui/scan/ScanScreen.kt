package io.github.matthuska.paperlad.ui.scan

import android.Manifest
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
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
import io.github.matthuska.paperlad.data.uploads.PendingUpload
import io.github.matthuska.paperlad.quick.LaunchRequest
import io.github.matthuska.paperlad.data.uploads.Upload
import io.github.matthuska.paperlad.data.uploads.UploadStatus
import io.github.matthuska.paperlad.notifications.displayName
import io.github.matthuska.paperlad.scan.rememberDocumentScanner
import io.github.matthuska.paperlad.ui.components.EmptyState
import io.github.matthuska.paperlad.ui.components.TooltipIconButton

/** Navigation entry point: wires the ViewModel, the scanner and permissions to [ScanScreen]. */
@Composable
fun ScanRoute(
    container: AppContainer,
    onOpenSettings: () -> Unit,
    request: LaunchRequest? = null,
    onRequestHandled: () -> Unit = {},
) {
    val viewModel: ScanViewModel = viewModel(
        factory = viewModelFactory {
            initializer { ScanViewModel(container.uploads, container.settings, container::paperlessApi, container.pageQuality::blurryPages) }
        },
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

    // Requests from outside the app, once the screen knows whether a server is set up.
    LaunchedEffect(request, state.loaded) {
        if (request == null || !state.loaded) return@LaunchedEffect
        onRequestHandled()
        when (request) {
            // Launcher shortcut / Quick Settings tile. Without a server, the screen's
            // "Open settings" prompt shows instead.
            LaunchRequest.Scan -> if (state.serverConfigured && state.pending == null) onScan()
            is LaunchRequest.Share -> viewModel.onShared(request.uris)
        }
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
        onRetryTags = viewModel::loadTags,
        onDiscard = viewModel::discard,
        onRescan = {
            viewModel.discard()
            onScan()
        },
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
    onUpload: (title: String?, tagIds: List<Int>) -> Unit,
    onRetryTags: () -> Unit,
    onDiscard: () -> Unit,
    onRescan: () -> Unit,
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

    state.pending?.let { pending ->
        UploadDialog(
            pending = pending,
            tags = state.tags,
            onUpload = onUpload,
            onRetryTags = onRetryTags,
            onDiscard = onDiscard,
            onRescan = onRescan,
        )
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
    val isWarning = upload.status == UploadStatus.CONSUMED && upload.lowText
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
                color = if (isFailed || isWarning) colors.error else colors.onSurfaceVariant,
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
    // Shared files have no page count (0): leave it out.
    val pages = when (upload.pageCount) {
        0 -> ""
        1 -> " · 1 page"
        else -> " · ${upload.pageCount} pages"
    }
    val time = DateUtils.getRelativeTimeSpanString(
        upload.createdAt,
        System.currentTimeMillis(),
        DateUtils.MINUTE_IN_MILLIS,
    )
    return when (upload.status) {
        UploadStatus.QUEUED -> upload.error?.let { "Will retry: $it" } ?: "Waiting to upload$pages"
        UploadStatus.UPLOADING -> "Uploading$pages"
        // While error is null the consumption check is still running.
        UploadStatus.UPLOADED -> if (upload.error == null) "Uploaded, Paperless is processing it$pages" else "Uploaded$pages · $time"
        UploadStatus.FAILED -> upload.error ?: "Upload failed"
        UploadStatus.CONSUMED -> if (upload.lowText) "In Paperless, but almost no text found$pages · $time" else "In Paperless$pages · $time"
        UploadStatus.REJECTED -> upload.error ?: "Paperless couldn't process it"
    }
}

/**
 * Shown after each scan or share. M3 dialog: icon, headline, an optional
 * title (single file only), tag filter chips (M3's multi-select component),
 * a confirming and a dismissing text button. Tapping outside doesn't discard
 * the files by accident; Back does.
 */
@Composable
private fun UploadDialog(
    pending: PendingUpload,
    tags: TagsState,
    onUpload: (String?, List<Int>) -> Unit,
    onRetryTags: () -> Unit,
    onDiscard: () -> Unit,
    onRescan: () -> Unit,
) {
    val title = rememberTextFieldState()
    var selected by rememberSaveable { mutableStateOf(intArrayOf()) }
    val upload = { onUpload(title.text.toString(), selected.toList()) }

    AlertDialog(
        onDismissRequest = onDiscard,
        properties = DialogProperties(dismissOnClickOutside = false),
        icon = {
            Icon(if (pending.isScan) Icons.Outlined.DocumentScanner else Icons.Outlined.UploadFile, contentDescription = null)
        },
        title = {
            Text(
                when {
                    pending.isScan -> "Upload scan"
                    pending.files.size == 1 -> "Upload file"
                    else -> "Upload ${pending.files.size} files"
                },
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    when {
                        pending.pageCount == 1 -> "1 page scanned."
                        pending.isScan -> "${pending.pageCount} pages scanned."
                        else -> pending.files.joinToString("\n") { it.name }
                    },
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                )
                if (pending.blurryPages.isNotEmpty()) {
                    BlurWarning(pending.blurryPages, pending.pageCount, onRescan)
                }
                // Several files keep their own names, so only a single file gets a title.
                if (pending.files.size == 1) OutlinedTextField(
                    state = title,
                    label = { Text("Title (optional)") },
                    supportingText = { Text("Leave empty to let Paperless name it") },
                    lineLimits = TextFieldLineLimits.SingleLine,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    onKeyboardAction = { upload() },
                    modifier = Modifier.fillMaxWidth(),
                )
                TagPicker(
                    tags = tags,
                    selected = selected,
                    onToggle = { id -> selected = if (id in selected) selected.filter { it != id }.toIntArray() else selected + id },
                    onRetry = onRetryTags,
                )
            }
        },
        confirmButton = { TextButton(onClick = upload) { Text("Upload") } },
        dismissButton = { TextButton(onClick = onDiscard) { Text("Discard") } },
    )
}

/**
 * Shown when the blur check flags pages. A warning, not a block: the scan may
 * still be good enough, so Upload stays the main action.
 */
@Composable
private fun BlurWarning(pages: List<Int>, pageCount: Int, onRescan: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = colors.errorContainer,
        contentColor = colors.onErrorContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 8.dp, bottom = 4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Outlined.BlurOn, contentDescription = null)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(blurText(pages, pageCount), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Hold the phone steady, or add light, and scan again.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            TextButton(
                onClick = onRescan,
                colors = ButtonDefaults.textButtonColors(contentColor = colors.onErrorContainer),
                modifier = Modifier.align(Alignment.End),
            ) { Text("Scan again") }
        }
    }
}

internal fun blurText(pages: List<Int>, pageCount: Int): String = when {
    pageCount <= 1 -> "This scan looks blurry."
    pages.size == pageCount -> "All pages look blurry."
    pages.size == 1 -> "Page ${pages[0]} looks blurry."
    else -> "Pages ${pages.dropLast(1).joinToString(", ")} and ${pages.last()} look blurry."
}

/** Tags as filter chips; a filter field appears once there are many. */
@Composable
private fun TagPicker(tags: TagsState, selected: IntArray, onToggle: (Int) -> Unit, onRetry: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Tags", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
        when (tags) {
            // Plain text, not a spinner: an endless animation would also stall the preview tests.
            TagsState.Loading -> Text("Loading tags…", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            is TagsState.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Couldn't load tags",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.error,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onRetry) { Text("Retry") }
            }
            is TagsState.Loaded -> if (tags.tags.isEmpty()) {
                Text("No tags in Paperless yet.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            } else {
                val filter = rememberTextFieldState()
                if (tags.tags.size > FILTER_THRESHOLD) {
                    OutlinedTextField(
                        state = filter,
                        placeholder = { Text("Filter tags") },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                        lineLimits = TextFieldLineLimits.SingleLine,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                val query = filter.text.toString().trim()
                // Selected tags always stay visible, whatever the filter.
                val shown = tags.tags.filter { it.id in selected || query.isEmpty() || it.name.contains(query, ignoreCase = true) }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    shown.forEach { tag ->
                        val isSelected = tag.id in selected
                        FilterChip(
                            selected = isSelected,
                            onClick = { onToggle(tag.id) },
                            label = { Text(tag.name) },
                            leadingIcon = {
                                if (isSelected) {
                                    Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize))
                                } else {
                                    TagDot(tag.color)
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

/** The tag's Paperless colour as a small dot, like in the Paperless web UI. */
@Composable
private fun TagDot(hex: String?) {
    val color = remember(hex) { hex?.let { runCatching { Color(AndroidColor.parseColor(it)) }.getOrNull() } } ?: return
    Box(
        Modifier
            .size(10.dp)
            .background(color, CircleShape),
    )
}

private const val FILTER_THRESHOLD = 12
