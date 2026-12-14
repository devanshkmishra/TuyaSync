package app.tuyasync.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Vectors produced by the desktop code (ambient.py and album_art.py) for the same synthetic images. */
class LiveColourTest {
    private fun packed(r: Int, g: Int, b: Int) = (r shl 16) or (g shl 8) or b

    private fun letterboxedFrame(): IntArray {
        val w = 96; val h = 54
        val px = IntArray(w * h)
        for (y in 7 until h - 7) for (x in 0 until w) {
            px[y * w + x] = if (x < 10 && y < 20) packed(20, 200, 60) else if (x < w / 2) packed(200, 40, 30) else packed(30, 60, 200)
        }
        for (y in 38 until 42) for (x in 30 until 66) px[y * w + x] = packed(240, 240, 240)
        return px
    }

    private fun near(expected: Triple<Int, Int, Int>, actual: Triple<Int, Int, Int>) {
        assertTrue(
            kotlin.math.abs(expected.first - actual.first) <= 1 && kotlin.math.abs(expected.second - actual.second) <= 1 &&
                kotlin.math.abs(expected.third - actual.third) <= 1,
            "expected $expected, got $actual",
        )
    }

    @Test
    fun `finds letterbox bars like the desktop`() {
        assertEquals(listOf(0, 7, 96, 47), ScreenAnalyzer.cropBlackBars(letterboxedFrame(), 96, 54, 14.0).toList())
    }

    @Test
    fun `each style picks the desktop's colour`() {
        val px = letterboxedFrame()
        val region = intArrayOf(0, 7, 96, 47)
        val expected = mapOf(
            ScreenStyle.RICH to Triple(105, 40, 116),
            ScreenStyle.EDGES to Triple(97, 48, 116),
            ScreenStyle.DOMINANT to Triple(0, 34, 208),
            ScreenStyle.AVERAGE to Triple(105, 40, 116),
        )
        for ((style, colour) in expected) {
            val s = ScreenSettings(style = style)
            val weights = ScreenAnalyzer.contentWeights(px, 96, region, null, s, legacy = style == ScreenStyle.AVERAGE)
            near(colour, ScreenAnalyzer.boostSaturation(ScreenAnalyzer.representative(px, 96, region, weights, style), 1.25))
        }
    }

    @Test
    fun `settles on the screen colour and dims for black`() {
        val analyzer = ScreenAnalyzer(ScreenSettings(response = ScreenResponse.FAST))
        val red = IntArray(64 * 36) { packed(220, 20, 20) }
        var out = analyzer.process(red, 64, 36, 0.1)
        repeat(30) { out = analyzer.process(red, 64, 36, 0.1) }
        assertTrue(out.light.first > 200 && out.light.second < 20 && out.light.third < 20, "got ${out.light}")
        assertTrue(out.brightness > 0.8)
        val black = IntArray(64 * 36)
        repeat(30) { out = analyzer.process(black, 64, 36, 0.1) }
        assertTrue(out.black)
        assertTrue(out.brightness < 0.15, "brightness ${out.brightness}")
    }

    @Test
    fun `album art palette matches the desktop`() {
        val px = IntArray(48 * 48) { i ->
            val y = i / 48; val x = i % 48
            when {
                y < 30 -> packed(220, 30, 60)
                y < 40 && x < 24 -> packed(20, 40, 160)
                y < 40 -> packed(225, 35, 65)
                else -> packed(10, 10, 10)
            }
        }
        val palette = ArtPalette.extract(px, 3)
        assertEquals(2, palette.size)
        near(Triple(221, 31, 61), palette[0])
        near(Triple(20, 40, 160), palette[1])
        // A grey cover still gives a usable colour.
        assertEquals(listOf(Triple(128, 128, 128)), ArtPalette.extract(IntArray(100) { packed(128, 128, 128) }, 2))
    }
}
