package io.github.matthuska.paperlad.ui.scan

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.matthuska.paperlad.data.api.ApiResult
import io.github.matthuska.paperlad.data.api.PaperlessApi
import io.github.matthuska.paperlad.data.api.Tag
import io.github.matthuska.paperlad.data.settings.ServerConfig
import io.github.matthuska.paperlad.data.settings.SettingsRepository
import io.github.matthuska.paperlad.data.uploads.PendingUpload
import io.github.matthuska.paperlad.data.uploads.Upload
import io.github.matthuska.paperlad.data.uploads.UploadRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.HttpUrl
import java.io.IOException

/** The tag list for the title dialog. */
sealed interface TagsState {
    data object Loading : TagsState
    data class Loaded(val tags: List<Tag>) : TagsState
    data class Failed(val message: String) : TagsState
}

data class ScanUiState(
    /** False until the first database read, so the empty state doesn't flash. */
    val loaded: Boolean = false,
    val uploads: List<Upload> = emptyList(),
    val serverConfigured: Boolean = true,
    /** Base URL of the saved server, for links to consumed documents. */
    val serverUrl: HttpUrl? = null,
    /** A finished scan or shared files waiting for confirmation; shows the dialog. */
    val pending: PendingUpload? = null,
    val tags: TagsState = TagsState.Loading,
    /** One-off message for a snackbar; the UI calls [ScanViewModel.messageShown] after showing it. */
    val message: String? = null,
)

class ScanViewModel(
    private val uploads: UploadRepository,
    private val settings: SettingsRepository,
    private val apiFor: (ServerConfig) -> PaperlessApi,
    /** Returns the 1-based numbers of blurry pages among the scanner's page images. */
    private val blurryPages: suspend (List<Uri>) -> List<Int> = { emptyList() },
) : ViewModel() {
    private val pending = MutableStateFlow<PendingUpload?>(null)
    private val tags = MutableStateFlow<TagsState>(TagsState.Loading)
    private val message = MutableStateFlow<String?>(null)

    val state: StateFlow<ScanUiState> = combine(
        uploads.recentUploads(),
        settings.serverConfig.map { it?.baseUrl },
        pending,
        tags,
        message,
    ) { list, serverUrl, pendingUpload, tagsState, msg ->
        ScanUiState(
            loaded = true,
            uploads = list,
            serverConfigured = serverUrl != null,
            serverUrl = serverUrl,
            pending = pendingUpload,
            tags = tagsState,
            message = msg,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ScanUiState())

    /**
     * The scanner finished: keep a private copy of the PDF and ask for a title.
     * The blur check runs while the dialog is already open, and adds its
     * warning when it's done.
     */
    fun onScanned(pdf: Uri, pageCount: Int, pageImages: List<Uri> = emptyList()) {
        viewModelScope.launch {
            val scan = try {
                uploads.importScan(pdf, pageCount)
            } catch (e: IOException) {
                message.value = "Couldn't save the scan: ${e.message}"
                return@launch
            }
            pending.value = scan
            loadTags()
            if (pageImages.isEmpty()) return@launch
            val blurry = blurryPages(pageImages)
            // Only if the dialog still shows this scan.
            pending.update { current -> if (current?.files == scan.files) current.copy(blurryPages = blurry) else current }
        }
    }

    /** Another app shared files with us: copy them now, then ask for title and tags. */
    fun onShared(uris: List<Uri>) {
        if (pending.value != null) {
            message.value = "Finish the open upload, then share again"
            return
        }
        viewModelScope.launch {
            if (settings.currentServerConfig() == null) {
                message.value = "Set up your Paperless server first, then share again"
                return@launch
            }
            try {
                val result = uploads.importShared(uris)
                pending.value = result.pending
                when {
                    result.pending == null -> message.value =
                        if (result.skipped == 1) "Paperless takes PDFs and images only" else "None of these are PDFs or images"
                    result.skipped > 0 -> message.value =
                        "Skipped ${result.skipped} ${if (result.skipped == 1) "file that isn't" else "files that aren't"} a PDF or image"
                }
                if (result.pending != null) loadTags()
            } catch (e: IOException) {
                message.value = "Couldn't read the shared file: ${e.message}"
            }
        }
    }

    fun onScannerError(text: String) {
        message.value = text
    }

    /** Fetches the tags for the dialog; the previous list stays visible while refreshing. */
    fun loadTags() {
        viewModelScope.launch {
            val config = settings.currentServerConfig() ?: return@launch
            if (tags.value !is TagsState.Loaded) tags.value = TagsState.Loading
            tags.value = when (val result = apiFor(config).getTags()) {
                is ApiResult.Success -> TagsState.Loaded(result.value)
                is ApiResult.Failure -> (tags.value as? TagsState.Loaded) ?: TagsState.Failed(result.error.message)
            }
        }
    }

    fun upload(title: String?, tagIds: List<Int>) {
        val toUpload = pending.value ?: return
        pending.value = null
        viewModelScope.launch { uploads.enqueue(toUpload, title, tagIds) }
    }

    fun discard() {
        val toDiscard = pending.value ?: return
        pending.value = null
        viewModelScope.launch { uploads.discard(toDiscard) }
    }

    fun retry(id: Long) {
        viewModelScope.launch { uploads.retry(id) }
    }

    fun remove(id: Long) {
        viewModelScope.launch { uploads.remove(id) }
    }

    fun messageShown() {
        message.value = null
    }
}
