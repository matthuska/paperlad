package io.github.matthuska.paperlad.scan

import android.app.Activity
import android.net.Uri
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult

/**
 * Google's ML Kit document scanner. Its UI (camera, edge detection, cleanup,
 * reordering pages, gallery import) lives in Play services, so the app just
 * asks for an Intent, launches it, and gets a PDF back, plus each page as a
 * JPEG for the blur check.
 *
 * Returns a function that starts a scan.
 */
@Composable
fun rememberDocumentScanner(
    onScanned: (pdf: Uri, pageCount: Int, pageImages: List<Uri>) -> Unit,
    onError: (String) -> Unit,
): () -> Unit {
    val activity: Activity? = LocalActivity.current
    val currentOnScanned by rememberUpdatedState(onScanned)
    val currentOnError by rememberUpdatedState(onError)

    val scanner = remember {
        GmsDocumentScanning.getClient(
            GmsDocumentScannerOptions.Builder()
                .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
                .setGalleryImportAllowed(true)
                .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_PDF, GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
                .build(),
        )
    }
    // Activity results are delivered even if the Activity was recreated meanwhile.
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult // cancelled
        val scan = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
        val pdf = scan?.pdf
        val pages = scan?.pages.orEmpty().map { it.imageUri }
        if (pdf != null) currentOnScanned(pdf.uri, pdf.pageCount, pages) else currentOnError("The scanner returned no PDF.")
    }

    return remember(activity) {
        {
            if (activity == null) {
                currentOnError("The scanner needs an Activity.")
            } else {
                scanner.getStartScanIntent(activity)
                    .addOnSuccessListener { launcher.launch(IntentSenderRequest.Builder(it).build()) }
                    .addOnFailureListener { currentOnError("Couldn't start the scanner: ${it.message}") }
            }
        }
    }
}
