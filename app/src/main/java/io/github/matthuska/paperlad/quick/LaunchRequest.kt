package io.github.matthuska.paperlad.quick

import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat

/** What an incoming intent asks the scan screen to do. */
sealed interface LaunchRequest {
    /** Launcher shortcut or Quick Settings tile: open the scanner. */
    data object Scan : LaunchRequest

    /** Files shared from another app ("Share → paperlad"). */
    data class Share(val uris: List<Uri>) : LaunchRequest
}

fun Intent.toLaunchRequest(): LaunchRequest? = when (action) {
    QuickScan.ACTION_SCAN -> LaunchRequest.Scan
    Intent.ACTION_SEND ->
        IntentCompat.getParcelableExtra(this, Intent.EXTRA_STREAM, Uri::class.java)
            ?.let { LaunchRequest.Share(listOf(it)) }
    Intent.ACTION_SEND_MULTIPLE ->
        IntentCompat.getParcelableArrayListExtra(this, Intent.EXTRA_STREAM, Uri::class.java)
            ?.filterNotNull()
            ?.takeIf { it.isNotEmpty() }
            ?.let { LaunchRequest.Share(it) }
    else -> null
}
