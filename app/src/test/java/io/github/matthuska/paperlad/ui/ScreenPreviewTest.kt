package io.github.matthuska.paperlad.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.matthuska.paperlad.AppInfo
import io.github.matthuska.paperlad.ui.scan.ScanScreen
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

    @Test fun scanLight() = capture("scan", dark = false) { ScanScreen(onOpenSettings = {}) }
    @Test fun scanDark() = capture("scan", dark = true) { ScanScreen(onOpenSettings = {}) }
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
    )

    @Test fun settingsLight() = capture("settings", dark = false) { Settings(connected, "http://paperless.tail1234.ts.net:8000/", "0123456789abcdef") }
    @Test fun settingsDark() = capture("settings", dark = true) { Settings(connected, "http://paperless.tail1234.ts.net:8000/", "0123456789abcdef") }
    @Test fun settingsErrorLight() = capture("settings-error", dark = false) { Settings(failed, "http://100.64.0.1:8000/", "0123456789abcdef") }
    @Test fun settingsEmptyDark() = capture("settings-empty", dark = true) { Settings(SettingsUiState(urlError = "Enter the server address")) }
}
