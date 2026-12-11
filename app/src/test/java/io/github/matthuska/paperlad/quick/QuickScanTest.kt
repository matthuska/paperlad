package io.github.matthuska.paperlad.quick

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.matthuska.paperlad.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class QuickScanTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun scanIntentTargetsMainActivity() {
        val intent = QuickScan.scanIntent(context)
        assertEquals(QuickScan.ACTION_SCAN, intent.action)
        assertEquals(MainActivity::class.java.name, intent.component?.className)
        assertEquals(LaunchRequest.Scan, intent.toLaunchRequest())
    }

    @Test
    fun shortcutUsesScanIntent() {
        val shortcut = QuickScan.scanShortcut(context)
        assertEquals("scan", shortcut.id)
        assertEquals(QuickScan.ACTION_SCAN, shortcut.intent.action)
    }

    @Test
    fun ordinaryLaunchIsNoRequest() {
        assertNull(Intent(Intent.ACTION_MAIN).toLaunchRequest())
    }

    @Test
    fun singleShare() {
        val uri = Uri.parse("content://example/doc.pdf")
        val intent = Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri)
        assertEquals(LaunchRequest.Share(listOf(uri)), intent.toLaunchRequest())
    }

    @Test
    fun multipleShare() {
        val uris = arrayListOf(Uri.parse("content://example/a.jpg"), Uri.parse("content://example/b.png"))
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).setType("image/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        assertEquals(LaunchRequest.Share(uris), intent.toLaunchRequest())
    }

    @Test
    fun shareWithoutStreamIsIgnored() {
        // e.g. sharing plain text: nothing for Paperless.
        assertNull(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_TEXT, "hi").toLaunchRequest())
    }
}
