package io.github.matthuska.paperlad

import android.app.Application
import io.github.matthuska.paperlad.quick.QuickScan
import kotlinx.coroutines.launch

/**
 * The Application object is created once per process, before any screen.
 * It owns the [AppContainer], so every screen and background worker shares
 * the same settings store and API client.
 */
class PaperladApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.notifications.createChannels()
        QuickScan.publishShortcut(this)
        container.applicationScope.launch {
            container.uploads.deleteOrphanedFiles()
            container.uploads.resumeConsumptionChecks()
        }
    }
}
