package io.github.matthuska.paperlad.ui.settings

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.matthuska.paperlad.data.api.ApiResult
import io.github.matthuska.paperlad.data.api.PaperlessApi
import io.github.matthuska.paperlad.data.api.ServerInfo
import io.github.matthuska.paperlad.data.settings.ServerConfig
import io.github.matthuska.paperlad.data.settings.ServerUrlResult
import io.github.matthuska.paperlad.data.settings.SettingsRepository
import io.github.matthuska.paperlad.data.settings.parseServerUrl
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface ConnectionState {
    data object Idle : ConnectionState
    data object Testing : ConnectionState
    data class Connected(val info: ServerInfo) : ConnectionState
    data class Failed(val message: String) : ConnectionState
}

data class SettingsUiState(
    val urlError: String? = null,
    val tokenError: String? = null,
    val connection: ConnectionState = ConnectionState.Idle,
    /** True when the fields differ from what's saved. */
    val hasUnsavedChanges: Boolean = false,
    /** One-off message for a snackbar; the UI calls [SettingsViewModel.messageShown] after showing it. */
    val message: String? = null,
)

/**
 * Holds the Settings form. A ViewModel survives configuration changes
 * (e.g. rotation), so typed-but-unsaved values and a running connection test
 * aren't lost.
 */
class SettingsViewModel(
    private val settings: SettingsRepository,
    private val apiFor: (ServerConfig) -> PaperlessApi,
) : ViewModel() {
    /** The text fields' contents (Compose's state-based text fields read and write these directly). */
    val urlField = TextFieldState()
    val tokenField = TextFieldState()

    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    private var saved: ServerConfig? = null
    private var testJob: Job? = null
    /** The config the current [ConnectionState] is about. */
    private var testedConfig: ServerConfig? = null

    init {
        viewModelScope.launch {
            saved = settings.currentServerConfig()
            saved?.let { config ->
                urlField.setTextAndPlaceCursorAtEnd(config.baseUrl.toString())
                tokenField.setTextAndPlaceCursorAtEnd(config.token)
            }
            // React to typing: clear errors and stale test results, track unsaved changes.
            combine(snapshotFlow { urlField.text.toString() }, snapshotFlow { tokenField.text.toString() }, ::Pair)
                .collect { (url, token) -> onFieldsChanged(url, token.trim()) }
        }
    }

    fun testConnection() {
        val config = validate() ?: return
        testJob?.cancel()
        testedConfig = config
        _state.update { it.copy(connection = ConnectionState.Testing) }
        testJob = viewModelScope.launch {
            val connection = when (val result = apiFor(config).testConnection()) {
                is ApiResult.Success -> ConnectionState.Connected(result.value)
                is ApiResult.Failure -> ConnectionState.Failed(result.error.message)
            }
            _state.update { it.copy(connection = connection) }
        }
    }

    fun save() {
        val config = validate() ?: return
        viewModelScope.launch {
            settings.save(config)
            saved = config
            urlField.setTextAndPlaceCursorAtEnd(config.baseUrl.toString())
            _state.update { it.copy(hasUnsavedChanges = false, message = "Settings saved") }
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }

    fun showMessage(text: String) = _state.update { it.copy(message = text) }

    private fun onFieldsChanged(url: String, token: String) {
        // A test result stays valid while the fields still mean the same server
        // (e.g. after Save rewrites the URL into its normalised form).
        val current = (parseServerUrl(url) as? ServerUrlResult.Valid)?.let { ServerConfig(it.url, token) }
        val stillTested = current != null && current == testedConfig
        if (!stillTested) {
            testJob?.cancel()
            testedConfig = null
        }
        _state.update {
            it.copy(
                urlError = null,
                tokenError = null,
                connection = if (stillTested) it.connection else ConnectionState.Idle,
                hasUnsavedChanges = url != saved?.baseUrl?.toString() || token != saved?.token,
            )
        }
    }

    /** Checks the fields; on error, shows it on the field and returns null. */
    private fun validate(): ServerConfig? {
        val token = tokenField.text.toString().trim()
        val url = when (val result = parseServerUrl(urlField.text.toString())) {
            is ServerUrlResult.Valid -> result.url
            is ServerUrlResult.Invalid -> {
                _state.update { it.copy(urlError = result.reason) }
                null
            }
        }
        if (token.isBlank()) _state.update { it.copy(tokenError = "Enter your API token") }
        return if (url != null && token.isNotBlank()) ServerConfig(url, token) else null
    }
}
