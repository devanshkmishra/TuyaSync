package app.tuyasync.core

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Palettes the phone's music mode moves through; the same colours as the desktop app's music palettes. */
object MusicPalettes {
    val ALL: Map<String, List<Triple<Int, Int, Int>>> = linkedMapOf(
        "Full Spectrum" to listOf(Triple(255, 25, 45), Triple(255, 175, 20), Triple(35, 225, 95), Triple(20, 180, 255), Triple(125, 55, 255), Triple(255, 35, 185)),
        "Vaporwave" to listOf(Triple(255, 35, 165), Triple(142, 45, 255), Triple(38, 215, 255), Triple(95, 35, 210)),
        "Aurora" to listOf(Triple(5, 95, 105), Triple(15, 210, 125), Triple(30, 225, 225), Triple(125, 75, 235)),
        "Sunset" to listOf(Triple(255, 170, 35), Triple(255, 90, 35), Triple(245, 65, 105), Triple(150, 35, 180)),
        "Cyberpunk" to listOf(Triple(15, 50, 225), Triple(130, 35, 255), Triple(255, 25, 155), Triple(25, 210, 255)),
    )
    const val DEFAULT = "Full Spectrum"
}

/** What one audio frame turns into: the colour to show at full strength, its level 0..1, and whether it was a beat. */
data class MusicFrame(val r: Int, val g: Int, val b: Int, val level: Double, val beat: Boolean, val energy: Double)

/**
 * Turns microphone audio into light: an adaptive loudness envelope drives brightness, and each beat steps to the next
 * palette colour. Pure Kotlin so it can be tested without a phone.
 */
class MusicEngine(var palette: List<Triple<Int, Int, Int>> = MusicPalettes.ALL.getValue(MusicPalettes.DEFAULT)) {
    var minLevel = 0.12
    var maxLevel = 1.0

    private var average = 0.0
    private var peak = 1e-4
    private var envelope = 0.0
    private var index = 0
    private var lastBeatMs = 0L

    fun process(samples: ShortArray, count: Int, nowMs: Long): MusicFrame {
        var sum = 0.0
        for (i in 0 until count) {
            val v = samples[i] / 32768.0
            sum += v * v
        }
        val rms = if (count > 0) sqrt(sum / count) else 0.0
        // Adaptive normalisation: the loudest recent level maps to full brightness.
        peak = max(rms, peak * 0.995)
        average = average * 0.9 + rms * 0.1
        val normal = if (peak > 1e-4) min(1.0, rms / peak) else 0.0
        envelope = if (normal > envelope) envelope + (normal - envelope) * 0.6 else envelope + (normal - envelope) * 0.15
        val beat = rms > average * 1.35 && rms > 0.01 && nowMs - lastBeatMs > 180
        if (beat) {
            lastBeatMs = nowMs
            index = (index + 1) % palette.size.coerceAtLeast(1)
        }
        val colour = palette.getOrElse(index) { Triple(255, 255, 255) }
        val silent = peak < 0.003
        val level = if (silent) minLevel else minLevel + (maxLevel - minLevel) * envelope
        return MusicFrame(colour.first, colour.second, colour.third, level.coerceIn(0.0, 1.0), beat, envelope)
    }

    /** Colour scaled to [frame]'s level, ready for [Ds22000.live]. */
    fun scaled(frame: MusicFrame): Triple<Int, Int, Int> {
        val l = frame.level
        return Triple((frame.r * l).toInt(), (frame.g * l).toInt(), (frame.b * l).toInt())
    }
}
