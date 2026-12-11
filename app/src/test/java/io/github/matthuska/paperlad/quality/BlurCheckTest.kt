package io.github.matthuska.paperlad.quality

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Synthetic pages: rows of "glyphs" made of short strokes, like printed text
 * at about 10 pt on an A4 page 1600 pixels tall.
 */
class BlurCheckTest {
    private fun textPage(
        width: Int = 1131,
        height: Int = 1600,
        glyph: Int = 9,
        stroke: Int = 2,
        lines: Int = 50,
        seed: Int = 1,
    ): GrayImage {
        val random = Random(seed)
        val px = FloatArray(width * height) { 255f }
        fun fill(x0: Int, y0: Int, w: Int, h: Int) {
            for (y in max(0, y0) until min(height, y0 + h)) for (x in max(0, x0) until min(width, x0 + w)) px[y * width + x] = 20f
        }
        val lineHeight = glyph * 2 + glyph / 2
        var y = 80
        repeat(lines) {
            if (y + glyph * 2 > height - 80) return@repeat
            var x = 80
            while (x < width - 80 - glyph) {
                if (random.nextInt(6) == 0) { x += glyph; continue } // space between words
                repeat(2 + random.nextInt(2)) {
                    if (random.nextBoolean()) {
                        fill(x + random.nextInt(glyph - stroke), y, stroke, glyph + random.nextInt(glyph / 2))
                    } else {
                        fill(x, y + random.nextInt(glyph), glyph - 1, stroke)
                    }
                }
                x += glyph + 1
            }
            y += lineHeight
        }
        return GrayImage(width, height, px)
    }

    private fun GrayImage.map(f: (Float) -> Float) = GrayImage(width, height, FloatArray(pixels.size) { f(pixels[it]) })

    private fun GrayImage.dark() = map { it * 0.25f + 10f }
    private fun GrayImage.faded() = map { 140f + (it - 128f) * 0.15f }

    private fun GrayImage.noisy(sigma: Float, seed: Int = 2): GrayImage {
        val random = java.util.Random(seed.toLong())
        return map { (it + random.nextGaussian().toFloat() * sigma).coerceIn(0f, 255f) }
    }

    /** Quantised to whole grey levels, like a decoded JPEG. */
    private fun GrayImage.quantised() = map { it.roundToInt().toFloat() }

    private fun GrayImage.blurred(sigma: Double): GrayImage {
        val r = (sigma * 3).toInt()
        val kernel = DoubleArray(2 * r + 1) { exp(-((it - r) * (it - r)) / (2 * sigma * sigma)) }
        val sum = kernel.sum()
        fun pass(src: FloatArray, w: Int, h: Int, horizontal: Boolean) = FloatArray(src.size) { i ->
            val x = i % w
            val y = i / w
            var acc = 0.0
            for (k in -r..r) {
                val sx = if (horizontal) (x + k).coerceIn(0, w - 1) else x
                val sy = if (horizontal) y else (y + k).coerceIn(0, h - 1)
                acc += src[sy * w + sx] * kernel[k + r]
            }
            (acc / sum).toFloat()
        }
        return GrayImage(width, height, pass(pass(pixels, width, height, true), width, height, false))
    }

    private fun verdict(page: GrayImage) = BlurCheck.assess(page.quantised())

    @Test fun `sharp text is sharp`() = assertEquals(Sharpness.SHARP, verdict(textPage()))

    @Test fun `blurred text is blurry`() = assertEquals(Sharpness.BLURRY, verdict(textPage().blurred(2.0)))

    @Test fun `slightly soft text still passes`() = assertEquals(Sharpness.SHARP, verdict(textPage().blurred(0.5)))

    @Test fun `a dark page is judged by sharpness, not brightness`() {
        assertEquals(Sharpness.SHARP, verdict(textPage().dark()))
        assertEquals(Sharpness.BLURRY, verdict(textPage().dark().blurred(2.0)))
    }

    @Test fun `a faded page is judged by sharpness, not contrast`() {
        assertEquals(Sharpness.SHARP, verdict(textPage().faded()))
        assertEquals(Sharpness.BLURRY, verdict(textPage().faded().blurred(2.0)))
    }

    @Test fun `noise doesn't make a blurry page look sharp`() {
        assertEquals(Sharpness.SHARP, verdict(textPage().noisy(4f)))
        assertEquals(Sharpness.BLURRY, verdict(textPage().blurred(3.0).noisy(8f)))
    }

    @Test fun `large sharp text is not flagged`() =
        assertEquals(Sharpness.SHARP, verdict(textPage(glyph = 27, stroke = 6, lines = 18)))

    @Test fun `a blank page gets no verdict`() {
        val blank = GrayImage(1131, 1600, FloatArray(1131 * 1600) { 245f })
        assertEquals(Sharpness.UNKNOWN, verdict(blank.noisy(3f)))
    }

    @Test fun `large pages are scaled down first`() {
        // Same page at 1.5x: still sharp, and still blurry when blurred.
        val big = textPage(width = 1697, height = 2400, glyph = 14, stroke = 3)
        assertEquals(Sharpness.SHARP, verdict(big))
        assertEquals(Sharpness.BLURRY, verdict(big.blurred(3.0)))
    }

    @Test fun `downscale averages areas`() {
        // A 4x2 checkerboard of 0/100 scaled to 2x1 averages to 50 everywhere.
        val src = GrayImage(4, 2, floatArrayOf(0f, 100f, 0f, 100f, 100f, 0f, 100f, 0f))
        val out = BlurCheck.downscale(src, 2)
        assertEquals(2, out.width)
        assertEquals(1, out.height)
        out.pixels.forEach { assertEquals(50f, it, 0.001f) }
    }
}
