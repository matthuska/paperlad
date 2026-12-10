package io.github.matthuska.paperlad.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/**
 * The single place the server URL and API token live. DataStore writes a
 * small file in app-private storage (other apps can't read it, and backups
 * are disabled in the manifest). Everything else reads [serverConfig].
 */
class SettingsRepository(context: Context) {
    private val dataStore = context.applicationContext.dataStore

    /** The saved server, or null until both URL and token are set. */
    val serverConfig: Flow<ServerConfig?> = dataStore.data.map { prefs ->
        val url = prefs[KEY_URL]?.toHttpUrlOrNull()
        val token = prefs[KEY_TOKEN]
        if (url != null && !token.isNullOrBlank()) ServerConfig(url, token) else null
    }

    suspend fun currentServerConfig(): ServerConfig? = serverConfig.first()

    suspend fun save(config: ServerConfig) {
        dataStore.edit { prefs ->
            prefs[KEY_URL] = config.baseUrl.toString()
            prefs[KEY_TOKEN] = config.token
        }
    }

    private companion object {
        val KEY_URL = stringPreferencesKey("server_url")
        val KEY_TOKEN = stringPreferencesKey("api_token")
    }
}
