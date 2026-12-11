package io.github.matthuska.paperlad.quick

import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.matthuska.paperlad.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class QuickScanTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test
    fun scanIntentTargetsMainActivity() {
        val intent = QuickScan.scanIntent(context)
        assertEquals(QuickScan.ACTION_SCAN, intent.action)
        assertEquals(MainActivity::class.java.name, intent.component?.className)
        assertTrue(QuickScan.isScanRequest(intent))
    }

    @Test
    fun ordinaryLaunchIsNotAScanRequest() {
        assertFalse(QuickScan.isScanRequest(Intent(Intent.ACTION_MAIN)))
        assertFalse(QuickScan.isScanRequest(null))
    }

    @Test
    fun shortcutUsesScanIntent() {
        val shortcut = QuickScan.scanShortcut(context)
        assertEquals("scan", shortcut.id)
        assertEquals(QuickScan.ACTION_SCAN, shortcut.intent.action)
    }
}
