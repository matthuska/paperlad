package io.github.matthuska.paperlad

import android.content.Context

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
}

/** Build/version details shown on the About section. */
data class AppInfo(
    val versionName: String,
    val buildNumber: Int,
    val commit: String,
)
