package io.github.matthuska.paperlad.quality

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** A greyscale image: row-major brightness values from 0 to 255. */
class GrayImage(val width: Int, val height: Int, val pixels: FloatArray) {
    init {
        require(pixels.size == width * height) { "Expected ${width * height} pixels, got ${pixels.size}" }
    }

    operator fun get(x: Int, y: Int) = pixels[y * width + x]
}

enum class Sharpness { SHARP, BLURRY, UNKNOWN }

/**
 * Says whether a scanned page looks blurry.
 *
 * Compares edge strength at full and at half resolution, at the page's
 * strongest edges only. A sharp page has as much fine detail as coarse
 * detail; blur removes the fine detail first. Because it's a ratio, a dark or
 * faded page scores like a bright one. Noise can't fake sharpness either:
 * only edges well above the noise level count.
 *
 * Calibrated on rendered text pages (7 to 40 pt, normal, dark, faded and
 * noisy, after JPEG compression): sharp and slightly soft pages pass, and
 * blur of about 0.25 mm and more is flagged. Blank pages get no verdict.
 * Real scans may need the threshold tuned.
 */
object BlurCheck {
    /** Pages are measured at this size (long side, in pixels). */
    const val LONG_SIDE = 1600

    /** Fine-to-coarse edge energy below which a page counts as blurry. */
    internal const val BLURRY_BELOW = 0.105

    /** Share of the strongest half-resolution edges that are measured. */
    private const val EDGE_FRACTION = 0.02

    /** Those edges must be this many times stronger than the noise to count. */
    private const val EDGE_OVER_NOISE = 8.0

    /** Below this brightness variation (8×8 block averages), the page is blank. */
    private const val MIN_CONTENT = 2.0

    fun assess(page: GrayImage): Sharpness = score(page).verdict

    internal class Score(val verdict: Sharpness, val ratio: Double?)

    internal fun score(page: GrayImage): Score {
        val image = if (max(page.width, page.height) > LONG_SIDE) downscale(page, LONG_SIDE) else page
        // Whole 8×8 blocks only, so every scale below lines up.
        val w = image.width / 8 * 8
        val h = image.height / 8 * 8
        if (w < 16 || h < 16) return Score(Sharpness.UNKNOWN, null)

        val full = FloatArray(w * h) { image[it % w, it / w] }
        val fineLap = laplacian(full, w, h)
        val hw = w / 2
        val hh = h / 2
        val half = FloatArray(hw * hh) { i ->
            val x = i % hw * 2
            val y = i / hw * 2
            (full[y * w + x] + full[y * w + x + 1] + full[(y + 1) * w + x] + full[(y + 1) * w + x + 1]) / 4f
        }
        val coarseLap = laplacian(half, hw, hh)

        // Robust noise level: the median Laplacian magnitude is mostly noise on paper.
        val noise = quantile(fineLap, 0.5) / 0.6745 + 0.5
        val edgeThreshold = quantile(coarseLap, 1 - EDGE_FRACTION)
        if (edgeThreshold < EDGE_OVER_NOISE * noise) {
            // No real edges. A blank page has no content either; a blurry one does.
            return if (blockStd(full, w, h, 8) < MIN_CONTENT) Score(Sharpness.UNKNOWN, null) else Score(Sharpness.BLURRY, 0.0)
        }

        var fineEnergy = 0.0
        var coarseEnergy = 0.0
        for (y in 0 until hh) {
            for (x in 0 until hw) {
                val c = coarseLap[y * hw + x]
                if (abs(c) < edgeThreshold) continue
                coarseEnergy += c * c
                // The four full-resolution pixels under this half-resolution one.
                val i = 2 * y * w + 2 * x
                val f1 = fineLap[i]
                val f2 = fineLap[i + 1]
                val f3 = fineLap[i + w]
                val f4 = fineLap[i + w + 1]
                fineEnergy += (f1 * f1 + f2 * f2 + f3 * f3 + f4 * f4) / 4.0
            }
        }
        if (coarseEnergy == 0.0) return Score(Sharpness.UNKNOWN, null)
        val ratio = fineEnergy / coarseEnergy
        return Score(if (ratio < BLURRY_BELOW) Sharpness.BLURRY else Sharpness.SHARP, ratio)
    }

    /** 4-neighbour Laplacian; the one-pixel border stays 0. */
    private fun laplacian(a: FloatArray, w: Int, h: Int): FloatArray {
        val out = FloatArray(w * h)
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val i = y * w + x
                out[i] = 4 * a[i] - a[i - 1] - a[i + 1] - a[i - w] - a[i + w]
            }
        }
        return out
    }

    /** Quantile of |values| from a histogram with 0.25 steps (exact enough here, and no sorting). */
    private fun quantile(values: FloatArray, q: Double): Double {
        val step = 0.25f
        val bins = IntArray(8200)
        for (v in values) bins[min((abs(v) / step).toInt(), bins.size - 1)]++
        val target = (q * values.size).toLong()
        var seen = 0L
        for (b in bins.indices) {
            seen += bins[b]
            if (seen > target) return b * step.toDouble()
        }
        return (bins.size - 1) * step.toDouble()
    }

    /** Standard deviation of the [n]×[n] block averages: coarse content, with the noise averaged out. */
    private fun blockStd(a: FloatArray, w: Int, h: Int, n: Int): Double {
        val bw = w / n
        val bh = h / n
        var sum = 0.0
        var sumSq = 0.0
        for (by in 0 until bh) {
            for (bx in 0 until bw) {
                var s = 0.0
                for (y in by * n until by * n + n) for (x in bx * n until bx * n + n) s += a[y * w + x]
                val mean = s / (n * n)
                sum += mean
                sumSq += mean * mean
            }
        }
        val count = (bw * bh).toDouble()
        val mean = sum / count
        return sqrt(max(0.0, sumSq / count - mean * mean))
    }

    /** Area-average downscale so the long side becomes [longSide]. */
    fun downscale(src: GrayImage, longSide: Int): GrayImage {
        val scale = longSide.toDouble() / max(src.width, src.height)
        val w = max(1, (src.width * scale).roundToInt())
        val h = max(1, (src.height * scale).roundToInt())
        val rows = resizeRows(src.pixels, src.width, src.height, w)
        val cols = resizeRows(transpose(rows, w, src.height), src.height, w, h)
        return GrayImage(w, h, transpose(cols, h, w))
    }

    /** Resizes each row from [w] to [newW] pixels by averaging the source pixels each output pixel covers. */
    private fun resizeRows(a: FloatArray, w: Int, h: Int, newW: Int): FloatArray {
        val out = FloatArray(newW * h)
        val ratio = w.toDouble() / newW
        for (x in 0 until newW) {
            val start = x * ratio
            val end = (x + 1) * ratio
            val first = floor(start).toInt()
            val last = min(w - 1, ceil(end).toInt() - 1)
            for (y in 0 until h) {
                var s = 0.0
                for (sx in first..last) {
                    val cover = min(end, sx + 1.0) - max(start, sx.toDouble())
                    if (cover > 0) s += a[y * w + sx] * cover
                }
                out[y * newW + x] = (s / ratio).toFloat()
            }
        }
        return out
    }

    private fun transpose(a: FloatArray, w: Int, h: Int): FloatArray {
        val out = FloatArray(w * h)
        for (y in 0 until h) for (x in 0 until w) out[x * h + y] = a[y * w + x]
        return out
    }
}
