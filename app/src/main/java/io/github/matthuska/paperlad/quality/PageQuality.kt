package io.github.matthuska.paperlad.quality

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

/** Runs [BlurCheck] on the scanner's page images. */
class PageQuality(private val context: Context) {
    /** 1-based numbers of the pages that look blurry. Pages that can't be read are skipped. */
    suspend fun blurryPages(pages: List<Uri>): List<Int> = withContext(Dispatchers.Default) {
        pages.mapIndexedNotNull { index, uri ->
            val page = runCatching { load(uri) }.getOrNull() ?: return@mapIndexedNotNull null
            if (BlurCheck.assess(page) == Sharpness.BLURRY) index + 1 else null
        }
    }

    /** Decodes a page as greyscale, at least [BlurCheck.LONG_SIDE] on its long side, then scales it to exactly that. */
    private fun load(uri: Uri): GrayImage? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: return null
        val longSide = max(bounds.outWidth, bounds.outHeight)
        if (longSide <= 0) return null
        // Let the JPEG decoder do the cheap power-of-two reduction first.
        var sample = 1
        while (longSide / (sample * 2) >= BlurCheck.LONG_SIDE) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
        try {
            val w = bitmap.width
            val h = bitmap.height
            val gray = FloatArray(w * h)
            val row = IntArray(w)
            for (y in 0 until h) {
                bitmap.getPixels(row, 0, w, 0, y, w, 1)
                for (x in 0 until w) {
                    val c = row[x]
                    gray[y * w + x] = 0.299f * (c shr 16 and 0xFF) + 0.587f * (c shr 8 and 0xFF) + 0.114f * (c and 0xFF)
                }
            }
            return GrayImage(w, h, gray)
        } finally {
            bitmap.recycle()
        }
    }
}
