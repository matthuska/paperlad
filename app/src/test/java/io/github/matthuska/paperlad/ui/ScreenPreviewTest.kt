package io.github.matthuska.paperlad.ui

import androidx.compose.runtime.Composable
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.matthuska.paperlad.AppInfo
import io.github.matthuska.paperlad.ui.scan.ScanScreen
import io.github.matthuska.paperlad.ui.settings.SettingsScreen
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
    @Test fun settingsLight() = capture("settings", dark = false) { SettingsScreen(appInfo, onBack = {}) }
    @Test fun settingsDark() = capture("settings", dark = true) { SettingsScreen(appInfo, onBack = {}) }
}
