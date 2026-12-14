package app.tuyasync.core

import kotlin.math.abs
import kotlin.math.pow

/** How a frame becomes one colour; the same four styles the desktop app offers. */
enum class ScreenStyle(val label: String) { RICH("Rich"), EDGES("Edges"), DOMINANT("Dominant"), AVERAGE("Average") }

/** How quickly the light follows the screen (desktop: Responsive, Balanced, Cinematic). */
enum class ScreenResponse(val label: String, val slow: Double, val medium: Double, val fast: Double) {
    FAST("Fast", 0.18, 0.09, 0.035),
    BALANCED("Balanced", 0.30, 0.15, 0.055),
    SMOOTH("Smooth", 0.42, 0.24, 0.085);

    /** desktop perceptual.adaptive_time_constant: small changes are smoothed, big cuts land quickly. */
    fun timeConstant(change: Double): Double = when {
        change <= 0.04 -> slow
        change <= 0.18 -> slow + (medium - slow) * (change - 0.04) / 0.14
        change <= 0.36 -> medium + (fast - medium) * (change - 0.18) / 0.18
        else -> fast
    }
}

data class ScreenSettings(
    val style: ScreenStyle = ScreenStyle.RICH,
    val response: ScreenResponse = ScreenResponse.BALANCED,
    val ignoreBlackBars: Boolean = true,
    val reduceStaticUi: Boolean = true,
    /** 0..1 */
    val minBrightness: Double = 0.08,
    /** 0..1 */
    val maxBrightness: Double = 1.0,
    val saturationBoost: Double = 1.25,
    val blackSceneThreshold: Int = 12,
    val blackBarThreshold: Double = 14.0,
    val staticUiWeight: Double = 0.25,
    val whiteBackgroundWeight: Double = 0.18,
    val brightnessAttack: Double = 0.12,
    val brightnessRelease: Double = 0.40,
)

/** One processed frame: the colour picked from the screen, what the light should show, and at what level. */
data class ScreenOutput(val raw: Triple<Int, Int, Int>, val smoothed: Rgb, val brightness: Double, val light: Triple<Int, Int, Int>, val black: Boolean)

/**
 * Port of the desktop's ScreenProcessor + coordinator output stage (screensync/screen_sync/ambient.py and
 * coordinator.py), for small frames the phone has already scaled down. Pixels are packed 0xRRGGBB (alpha ignored).
 */
class ScreenAnalyzer(var settings: ScreenSettings = ScreenSettings()) {
    private var previous: IntArray? = null
    private var previousW = 0
    private var barCandidate: IntArray? = null
    private var barFrames = 0
    private var confirmedBars: IntArray? = null
    private var lastRaw = Rgb.BLACK
    private var smoothed = Rgb.BLACK
    private var brightness = 0.0

    fun reset() {
        previous = null; barCandidate = null; confirmedBars = null; barFrames = 0
        lastRaw = Rgb.BLACK; smoothed = Rgb.BLACK; brightness = 0.0
    }

    fun process(pixels: IntArray, width: Int, height: Int, dtSeconds: Double): ScreenOutput {
        val s = settings
        require(pixels.size >= width * height) { "Frame is smaller than $width×$height" }
        val full = intArrayOf(0, 0, width, height)
        var region = full
        if (s.ignoreBlackBars) region = confirmBars(cropBlackBars(pixels, width, height, s.blackBarThreshold), full)
        val prev = previous?.takeIf { it.size == pixels.size && previousW == width }
        val legacy = s.style == ScreenStyle.AVERAGE
        val weights = contentWeights(pixels, width, region, if (s.reduceStaticUi) prev else null, s, legacy)
        val picked = representative(pixels, width, region, weights, s.style)
        val raw = boostSaturation(picked, s.saturationBoost)
        previous = pixels.copyOf(width * height)
        previousW = width
        val black = maxOf(raw.first, raw.second, raw.third) <= s.blackSceneThreshold

        val rawRgb = Rgb(raw.first, raw.second, raw.third)
        val change = Perceptual.distance(lastRaw, rawRgb)
        lastRaw = rawRgb
        smoothed = Perceptual.smooth(smoothed, rawRgb, dtSeconds, s.response.timeConstant(change))

        val peak = (smoothed.peak / 255.0).coerceIn(0.0, 1.0)
        val target = (if (black) s.minBrightness else s.minBrightness + (s.maxBrightness - s.minBrightness) * peak).coerceIn(0.0, 1.0)
        val attack = if (change > 0.30) minOf(s.brightnessAttack, 0.07) else s.brightnessAttack
        val release = if (change > 0.30) minOf(s.brightnessRelease, 0.12) else s.brightnessRelease
        brightness = Perceptual.smoothValue(brightness, target, dtSeconds, attack, release)
        return ScreenOutput(raw, smoothed, brightness, smoothed.scaledTo(brightness), black)
    }

    private fun confirmBars(detected: IntArray, full: IntArray): IntArray {
        if (detected.contentEquals(full)) {
            barCandidate = null; confirmedBars = null; barFrames = 0
            return full
        }
        val candidate = barCandidate
        if (candidate != null && candidate.indices.all { abs(candidate[it] - detected[it]) <= 2 }) barFrames++
        else { barCandidate = detected; barFrames = 1 }
        if (barFrames >= 5) confirmedBars = detected
        return confirmedBars ?: full
    }

    companion object {
        private fun red(p: Int) = (p shr 16) and 0xFF
        private fun green(p: Int) = (p shr 8) and 0xFF
        private fun blue(p: Int) = p and 0xFF
        private fun grey(p: Int) = (red(p) + green(p) + blue(p)) / 3.0
        private fun satVal(p: Int): Pair<Double, Double> {
            val max = maxOf(red(p), green(p), blue(p)) / 255.0
            val min = minOf(red(p), green(p), blue(p)) / 255.0
            return (if (max > 0) (max - min) / max else 0.0) to max
        }

        /** Returns [left, top, right, bottom] of the picture inside letterbox or pillarbox bars. */
        fun cropBlackBars(px: IntArray, w: Int, h: Int, threshold: Double): IntArray {
            if (h < 10 || w < 10) return intArrayOf(0, 0, w, h)
            val rowDark = BooleanArray(h) { y -> (0 until w).sumOf { x -> grey(px[y * w + x]) } / w <= threshold }
            val colDark = BooleanArray(w) { x -> (0 until h).sumOf { y -> grey(px[y * w + x]) } / h <= threshold }
            var top = rowDark.indexOfFirst { !it }.let { if (it < 0) h else it }
            var bottom = rowDark.indexOfLast { !it } + 1
            var left = colDark.indexOfFirst { !it }.let { if (it < 0) w else it }
            var right = colDark.indexOfLast { !it } + 1
            fun darkShare(x0: Int, x1: Int, y0: Int, y1: Int): Double {
                var dark = 0; var total = 0
                for (y in y0 until y1) for (x in x0 until x1) { total++; if (grey(px[y * w + x]) <= threshold * 1.5) dark++ }
                return if (total == 0) 0.0 else dark.toDouble() / total
            }
            val topSize = top; val bottomSize = h - bottom
            if (topSize > 0 || bottomSize > 0) {
                val balanced = topSize >= 2 && bottomSize >= 2 && abs(topSize - bottomSize) <= maxOf(2, (h * 0.05).toInt())
                val uniform = balanced && darkShare(0, w, 0, topSize) >= 0.92 && darkShare(0, w, bottom, h) >= 0.92
                if (!uniform) { top = 0; bottom = h }
            }
            val leftSize = left; val rightSize = w - right
            if (leftSize > 0 || rightSize > 0) {
                val balanced = leftSize >= 2 && rightSize >= 2 && abs(leftSize - rightSize) <= maxOf(2, (w * 0.05).toInt())
                val uniform = balanced && darkShare(0, leftSize, 0, h) >= 0.92 && darkShare(right, w, 0, h) >= 0.92
                if (!uniform) { left = 0; right = w }
            }
            if (top == h || (bottom - top) < h * 0.55) { top = 0; bottom = h }
            if (left == w || (right - left) < w * 0.55) { left = 0; right = w }
            return intArrayOf(left, top, right, bottom)
        }

        /** Weights per pixel of [region] (row-major within the region): white pages, static UI and black count less. */
        fun contentWeights(px: IntArray, w: Int, region: IntArray, previous: IntArray?, s: ScreenSettings, legacy: Boolean): DoubleArray {
            val (l, t, r, b) = region.toList()
            val rw = r - l; val count = rw * (b - t)
            val weights = DoubleArray(count) { 1.0 }
            val neutral = BooleanArray(count)
            var whites = 0
            for (i in 0 until count) {
                val p = px[(t + i / rw) * w + l + i % rw]
                val (sat, value) = satVal(p)
                if (sat < 0.13 && value > 0.72) { neutral[i] = true; whites++ }
            }
            val mostlyWhite = ((whites.toDouble() / count.coerceAtLeast(1) - 0.35) / 0.40).coerceIn(0.0, 1.0)
            val neutralWeight = if (legacy) s.whiteBackgroundWeight else s.whiteBackgroundWeight + (4.0 - s.whiteBackgroundWeight) * mostlyWhite
            for (i in 0 until count) {
                val index = (t + i / rw) * w + l + i % rw
                val p = px[index]
                if (neutral[i]) weights[i] *= maxOf(0.02, neutralWeight)
                if (previous != null) {
                    val q = previous[index]
                    val delta = (abs(red(p) - red(q)) + abs(green(p) - green(q)) + abs(blue(p) - blue(q))) / 3.0 / 255.0
                    val motion = (delta / 0.10).coerceIn(0.0, 1.0)
                    weights[i] *= s.staticUiWeight + (1.0 - s.staticUiWeight) * motion
                }
                if (satVal(p).second < 0.025) weights[i] *= 0.08
            }
            return weights
        }

        fun representative(px: IntArray, w: Int, region: IntArray, weights: DoubleArray, style: ScreenStyle): Triple<Int, Int, Int> {
            val (l, t, r, b) = region.toList()
            val rw = r - l; val rh = b - t
            // Which region pixels to read (as indices into the region).
            val picks: IntArray = if (style == ScreenStyle.EDGES) {
                val by = maxOf(1, (rh * 0.20).toInt()); val bx = maxOf(1, (rw * 0.20).toInt())
                val list = ArrayList<Int>()
                for (y in 0 until by) for (x in 0 until rw) list += y * rw + x
                for (y in rh - by until rh) for (x in 0 until rw) list += y * rw + x
                for (y in 0 until rh) for (x in 0 until bx) list += y * rw + x
                for (y in 0 until rh) for (x in rw - bx until rw) list += y * rw + x
                list.toIntArray()
            } else IntArray(rw * rh) { it }
            fun pixel(i: Int) = px[(t + i / rw) * w + l + i % rw]
            when (style) {
                ScreenStyle.DOMINANT -> {
                    val totals = HashMap<Int, Double>()
                    for (i in picks) {
                        val p = pixel(i)
                        val (sat, value) = satVal(p)
                        val key = ((red(p) / 32) shl 16) or ((green(p) / 32) shl 8) or (blue(p) / 32)
                        totals[key] = (totals[key] ?: 0.0) + weights[i] * (0.2 + sat) * (0.25 + value)
                    }
                    val best = totals.maxByOrNull { it.value }?.key ?: return Triple(0, 0, 0)
                    return Triple(((best shr 16) and 0xFF) * 32 + 16, ((best shr 8) and 0xFF) * 32 + 16, (best and 0xFF) * 32 + 16)
                }
                else -> {
                    var sr = 0.0; var sg = 0.0; var sb = 0.0; var sw = 0.0
                    for (i in picks) {
                        val p = pixel(i)
                        val (sat, value) = satVal(p)
                        val wt = weights[i] * (0.15 + sat.pow(1.65)) * (0.25 + value)
                        sr += red(p) * wt; sg += green(p) * wt; sb += blue(p) * wt; sw += wt
                    }
                    if (sw <= 0) return Triple(0, 0, 0)
                    return Triple((sr / sw).toInt().coerceIn(0, 255), (sg / sw).toInt().coerceIn(0, 255), (sb / sw).toInt().coerceIn(0, 255))
                }
            }
        }

        fun boostSaturation(c: Triple<Int, Int, Int>, boost: Double): Triple<Int, Int, Int> {
            val r = c.first / 255.0; val g = c.second / 255.0; val b = c.third / 255.0
            val max = maxOf(r, g, b); val min = minOf(r, g, b)
            if (max <= 0 || max == min) return c
            val s = (max - min) / max
            val boosted = minOf(1.0, s * boost)
            // Keep hue and value; move the other channels away from the maximum.
            fun channel(x: Double) = max - (max - x) * (boosted / s)
            return Triple((channel(r) * 255).toInt().coerceIn(0, 255), (channel(g) * 255).toInt().coerceIn(0, 255), (channel(b) * 255).toInt().coerceIn(0, 255))
        }
    }
}
