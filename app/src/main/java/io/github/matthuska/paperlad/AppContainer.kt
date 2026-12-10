package io.github.matthuska.paperlad

import android.content.Context
import io.github.matthuska.paperlad.data.api.PaperlessApi
import io.github.matthuska.paperlad.data.settings.ServerConfig
import io.github.matthuska.paperlad.data.settings.SettingsRepository
import okhttp3.OkHttpClient

/**
 * Manual dependency injection: builds the app-wide singletons in one place.
 * ViewModels and workers get what they need from here. If this grows
 * unwieldy, it can be swapped for Hilt later without touching the screens much.
 */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext

    val appInfo = AppInfo(
        versionName = BuildConfig.VERSION_NAME,
        buildNumber = BuildConfig.VERSION_CODE,
        commit = BuildConfig.GIT_SHA,
    )

    val settings = SettingsRepository(appContext)

    /** One OkHttp client for the whole app: it owns the connection pool and threads. */
    private val httpClient: OkHttpClient by lazy { PaperlessApi.defaultHttpClient() }

    /** An API client for [config]: the saved server, or unsaved values being tested. */
    fun paperlessApi(config: ServerConfig) = PaperlessApi(httpClient, config)
}

/** Build/version details shown on the About section. */
data class AppInfo(
    val versionName: String,
    val buildNumber: Int,
    val commit: String,
)
