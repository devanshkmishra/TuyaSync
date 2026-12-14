package app.tuyasync.core

import kotlin.math.cbrt
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sqrt

/** An RGB colour with 0..255 channels, kept as doubles while it is being smoothed. */
data class Rgb(val r: Double, val g: Double, val b: Double) {
    constructor(r: Int, g: Int, b: Int) : this(r.toDouble(), g.toDouble(), b.toDouble())

    val peak: Double get() = maxOf(r, g, b)
    fun ints(): Triple<Int, Int, Int> = Triple(clip(r), clip(g), clip(b))

    /** Scaled so the brightest channel sits at [brightness] (0..1), as the desktop's LightService does it. */
    fun scaledTo(brightness: Double): Triple<Int, Int, Int> {
        if (peak <= 0 || brightness <= 0) return Triple(0, 0, 0)
        val k = brightness * 255.0 / peak
        return Triple(clip(r * k), clip(g * k), clip(b * k))
    }

    companion object {
        val BLACK = Rgb(0.0, 0.0, 0.0)
        private fun clip(v: Double) = Math.round(v).toInt().coerceIn(0, 255)
    }
}

/** Port of screensync/screen_sync/perceptual.py: OKLab distance and smoothing. */
object Perceptual {
    private fun linear(c: Double): Double {
        val v = c / 255.0
        return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }

    private fun srgb(c: Double): Double {
        val v = if (c <= 0.0031308) 12.92 * c else 1.055 * c.coerceAtLeast(0.0).pow(1 / 2.4) - 0.055
        return (v * 255.0).coerceIn(0.0, 255.0)
    }

    fun toOklab(c: Rgb): DoubleArray {
        val r = linear(c.r); val g = linear(c.g); val b = linear(c.b)
        val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
        val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
        val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
        return doubleArrayOf(
            0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
            1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
            0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s,
        )
    }

    fun fromOklab(lab: DoubleArray): Rgb {
        val l = (lab[0] + 0.3963377774 * lab[1] + 0.2158037573 * lab[2]).pow(3)
        val m = (lab[0] - 0.1055613458 * lab[1] - 0.0638541728 * lab[2]).pow(3)
        val s = (lab[0] - 0.0894841775 * lab[1] - 1.2914855480 * lab[2]).pow(3)
        return Rgb(
            srgb(4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s),
            srgb(-1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s),
            srgb(-0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s),
        )
    }

    fun distance(a: Rgb, b: Rgb): Double {
        val x = toOklab(a); val y = toOklab(b)
        val chroma = sqrt((x[1] - y[1]).pow(2) + (x[2] - y[2]).pow(2))
        val luminance = kotlin.math.abs(x[0] - y[0]) * 1.15
        return sqrt(chroma * chroma + luminance * luminance)
    }

    /** Moves [previous] toward [target] in OKLab, with time constant [tau] seconds over [dt] seconds. */
    fun smooth(previous: Rgb, target: Rgb, dt: Double, tau: Double): Rgb {
        val alpha = if (tau <= 0) 1.0 else 1.0 - exp(-dt / tau)
        val a = toOklab(previous); val b = toOklab(target)
        return fromOklab(DoubleArray(3) { a[it] + (b[it] - a[it]) * alpha })
    }

    fun smoothValue(previous: Double, target: Double, dt: Double, attack: Double, release: Double): Double {
        val tau = if (target > previous) attack else release
        val alpha = if (tau <= 0) 1.0 else 1.0 - exp(-dt / tau)
        return previous + (target - previous) * alpha
    }
}
