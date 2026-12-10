package io.github.matthuska.paperlad.ui.scan

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.matthuska.paperlad.data.api.ApiResult
import io.github.matthuska.paperlad.data.api.PaperlessApi
import io.github.matthuska.paperlad.data.api.Tag
import io.github.matthuska.paperlad.data.settings.ServerConfig
import io.github.matthuska.paperlad.data.settings.SettingsRepository
import io.github.matthuska.paperlad.data.uploads.PendingScan
import io.github.matthuska.paperlad.data.uploads.Upload
import io.github.matthuska.paperlad.data.uploads.UploadRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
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
    /** A finished scan waiting for its title; shows the dialog. */
    val pendingScan: PendingScan? = null,
    val tags: TagsState = TagsState.Loading,
    /** One-off message for a snackbar; the UI calls [ScanViewModel.messageShown] after showing it. */
    val message: String? = null,
)

class ScanViewModel(
    private val uploads: UploadRepository,
    private val settings: SettingsRepository,
    private val apiFor: (ServerConfig) -> PaperlessApi,
) : ViewModel() {
    private val pendingScan = MutableStateFlow<PendingScan?>(null)
    private val tags = MutableStateFlow<TagsState>(TagsState.Loading)
    private val message = MutableStateFlow<String?>(null)

    val state: StateFlow<ScanUiState> = combine(
        uploads.recentUploads(),
        settings.serverConfig.map { it?.baseUrl },
        pendingScan,
        tags,
        message,
    ) { list, serverUrl, pending, tagsState, msg ->
        ScanUiState(
            loaded = true,
            uploads = list,
            serverConfigured = serverUrl != null,
            serverUrl = serverUrl,
            pendingScan = pending,
            tags = tagsState,
            message = msg,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ScanUiState())

    /** The scanner finished: keep a private copy of the PDF and ask for a title. */
    fun onScanned(pdf: Uri, pageCount: Int) {
        viewModelScope.launch {
            try {
                pendingScan.value = uploads.importScan(pdf, pageCount)
                loadTags()
            } catch (e: IOException) {
                message.value = "Couldn't save the scan: ${e.message}"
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
        val scan = pendingScan.value ?: return
        pendingScan.value = null
        viewModelScope.launch { uploads.enqueue(scan, title, tagIds) }
    }

    fun discard() {
        val scan = pendingScan.value ?: return
        pendingScan.value = null
        viewModelScope.launch { uploads.discard(scan) }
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
