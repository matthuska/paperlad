package io.github.matthuska.paperlad.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import org.robolectric.Robolectric
import org.robolectric.shadows.ShadowLooper
import java.io.File
import io.github.matthuska.paperlad.AppInfo
import io.github.matthuska.paperlad.data.uploads.PendingUpload
import io.github.matthuska.paperlad.data.uploads.Upload
import io.github.matthuska.paperlad.data.uploads.UploadStatus
import io.github.matthuska.paperlad.ui.scan.ScanScreen
import io.github.matthuska.paperlad.ui.scan.ScanUiState
import io.github.matthuska.paperlad.ui.scan.TagsState
import io.github.matthuska.paperlad.data.api.Tag
import io.github.matthuska.paperlad.data.api.ServerInfo
import io.github.matthuska.paperlad.ui.settings.ConnectionState
import io.github.matthuska.paperlad.ui.settings.SettingsScreen
import io.github.matthuska.paperlad.ui.settings.SettingsUiState
import io.github.matthuska.paperlad.ui.theme.PaperladTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders each screen with Robolectric, light and dark. Images are only
 * written by `./gradlew recordRoborazziDebug` (`pixi run previews`); a normal
 * test run just checks that the screens compose without crashing.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class ScreenPreviewTest {
    private val appInfo = AppInfo(versionName = "0.1.42", buildNumber = 42, commit = "abc1234")

    private fun capture(name: String, dark: Boolean, content: @Composable () -> Unit) {
        captureRoboImage("build/outputs/roborazzi/$name-${if (dark) "dark" else "light"}.png") {
            // Static seed colours, so the images don't depend on a wallpaper.
            PaperladTheme(darkTheme = dark, dynamicColor = false, content = content)
        }
    }

    private val sampleTags = listOf(
        Tag(1, "Bills", "#a6cee3"), Tag(2, "Car", "#1f78b4"), Tag(3, "Health", "#b2df8a"),
        Tag(4, "Insurance", "#33a02c"), Tag(5, "Tax", "#fb9a99"), Tag(6, "Receipts", "#e31a1c"),
        Tag(7, "House", "#fdbf6f"), Tag(8, "Inbox", "#ff7f00"),
    )

    private val now = System.currentTimeMillis()
    private val minute = 60_000L
    // No UPLOADING row: its indeterminate spinner animates forever, and
    // Robolectric would wait for the UI to go idle, hanging the test.
    private val uploads = listOf(
        Upload(5, "Scan 2026-12-10 09-12-01 ab12.pdf", null, 1, now - 3 * minute, UploadStatus.QUEUED, error = "Failed to connect to paperless.tail1234.ts.net/100.101.1.2:8000", attempts = 2),
        Upload(4, "Scan c.pdf", "Insurance letter", 4, now - 40 * minute, UploadStatus.FAILED, error = "HTTP 400: document: File type application/octet-stream not supported", attempts = 1),
        Upload(8, "Scan f.pdf", "Dentist invoice", 1, now - 30 * minute, UploadStatus.REJECTED, taskId = "t", error = "Not consuming Scan f.pdf: It is a duplicate of Dentist invoice (#214)"),
        Upload(7, "Scan g.pdf", "Car service", 2, now - 35 * minute, UploadStatus.UPLOADED, taskId = "t", attempts = 1),
        Upload(9, "Rental contract.pdf", null, 0, now - 2 * 60 * minute, UploadStatus.CONSUMED, taskId = "t", attempts = 1, documentId = 213),
        Upload(10, "Scan h.pdf", "Parking permit", 1, now - 90 * minute, UploadStatus.CONSUMED, taskId = "t", attempts = 1, documentId = 215, lowText = true),
        Upload(3, "Scan d.pdf", "Tax assessment 2025", 3, now - 3 * 60 * minute, UploadStatus.CONSUMED, taskId = "t", attempts = 1, documentId = 212),
        Upload(2, "Scan e.pdf", "Pharmacy receipt", 1, now - 26 * 60 * minute, UploadStatus.UPLOADED, taskId = "t", attempts = 1),
    )

    @Composable
    private fun Scan(state: ScanUiState) = ScanScreen(
        state = state,
        onScan = {},
        onOpenSettings = {},
        onOpenDocument = {},
        onUpload = { _, _ -> },
        onRetryTags = {},
        onDiscard = {},
        onRescan = {},
        onRetry = {},
        onRemove = {},
        onMessageShown = {},
    )

    @Test fun scanLight() = capture("scan", dark = false) { Scan(ScanUiState(loaded = true)) }
    @Test fun scanDark() = capture("scan", dark = true) { Scan(ScanUiState(loaded = true)) }
    @Test fun scanNotConfigured() = capture("scan-not-configured", dark = false) { Scan(ScanUiState(loaded = true, serverConfigured = false)) }
    @Test fun scanListLight() = capture("scan-list", dark = false) { Scan(ScanUiState(loaded = true, uploads = uploads)) }
    @Test fun scanListDark() = capture("scan-list", dark = true) { Scan(ScanUiState(loaded = true, uploads = uploads)) }

    /** Dialogs open their own window, so this one is captured from the whole screen. */
    @OptIn(ExperimentalRoborazziApi::class)
    @Test fun titleDialog() = captureDialog("scan-title-dialog", PendingUpload(listOf(File("Scan.pdf")), pageCount = 3))

    @Test fun blurryDialog() = captureDialog(
        "scan-blurry-dialog",
        PendingUpload(listOf(File("Scan.pdf")), pageCount = 3, blurryPages = listOf(2)),
    )

    @Test fun shareDialog() = captureDialog(
        "share-dialog",
        PendingUpload(listOf(File("Rental contract.pdf"), File("IMG_20261209_1412.jpg"), File("Meter reading.png"))),
    )

    @OptIn(ExperimentalRoborazziApi::class)
    private fun captureDialog(name: String, pending: PendingUpload) {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent {
            PaperladTheme(darkTheme = false, dynamicColor = false) {
                Scan(ScanUiState(loaded = true, uploads = uploads, pending = pending, tags = TagsState.Loaded(sampleTags)))
            }
        }
        ShadowLooper.idleMainLooper()
        captureScreenRoboImage("build/outputs/roborazzi/$name-light.png")
    }
    private val connected = SettingsUiState(
        connection = ConnectionState.Connected(ServerInfo(apiVersion = 10, serverVersion = "2.20.1")),
        hasUnsavedChanges = true,
    )
    private val failed = SettingsUiState(
        connection = ConnectionState.Failed("Plain HTTP isn't allowed to 100.64.0.1. Use https://, or the full *.ts.net name."),
    )

    @Composable
    private fun Settings(state: SettingsUiState, url: String = "", token: String = "") = SettingsScreen(
        state = state,
        urlField = TextFieldState(url),
        tokenField = TextFieldState(token),
        appInfo = appInfo,
        onBack = {},
        onTestConnection = {},
        onSave = {},
        onMessageShown = {},
        onAddTile = {},
        onPinShortcut = {},
    )

    @Test fun settingsLight() = capture("settings", dark = false) { Settings(connected, "http://paperless.tail1234.ts.net:8000/", "0123456789abcdef") }
    @Test fun settingsDark() = capture("settings", dark = true) { Settings(connected, "http://paperless.tail1234.ts.net:8000/", "0123456789abcdef") }
    @Test fun settingsErrorLight() = capture("settings-error", dark = false) { Settings(failed, "http://100.64.0.1:8000/", "0123456789abcdef") }
    @Test fun settingsEmptyDark() = capture("settings-empty", dark = true) { Settings(SettingsUiState(urlError = "Enter the server address")) }
}
