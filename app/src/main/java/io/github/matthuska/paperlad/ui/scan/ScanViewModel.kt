package io.github.matthuska.paperlad.ui.scan

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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

data class ScanUiState(
    /** False until the first database read, so the empty state doesn't flash. */
    val loaded: Boolean = false,
    val uploads: List<Upload> = emptyList(),
    val serverConfigured: Boolean = true,
    /** Base URL of the saved server, for links to consumed documents. */
    val serverUrl: HttpUrl? = null,
    /** A finished scan waiting for its title; shows the dialog. */
    val pendingScan: PendingScan? = null,
    /** One-off message for a snackbar; the UI calls [ScanViewModel.messageShown] after showing it. */
    val message: String? = null,
)

class ScanViewModel(
    private val uploads: UploadRepository,
    settings: SettingsRepository,
) : ViewModel() {
    private val pendingScan = MutableStateFlow<PendingScan?>(null)
    private val message = MutableStateFlow<String?>(null)

    val state: StateFlow<ScanUiState> = combine(
        uploads.recentUploads(),
        settings.serverConfig.map { it?.baseUrl },
        pendingScan,
        message,
    ) { list, serverUrl, pending, msg ->
        ScanUiState(
            loaded = true,
            uploads = list,
            serverConfigured = serverUrl != null,
            serverUrl = serverUrl,
            pendingScan = pending,
            message = msg,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ScanUiState())

    /** The scanner finished: keep a private copy of the PDF and ask for a title. */
    fun onScanned(pdf: Uri, pageCount: Int) {
        viewModelScope.launch {
            try {
                pendingScan.value = uploads.importScan(pdf, pageCount)
            } catch (e: IOException) {
                message.value = "Couldn't save the scan: ${e.message}"
            }
        }
    }

    fun onScannerError(text: String) {
        message.value = text
    }

    fun upload(title: String?) {
        val scan = pendingScan.value ?: return
        pendingScan.value = null
        viewModelScope.launch { uploads.enqueue(scan, title) }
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
