package app.tuyasync.core

/** Port of the desktop's extract_art_palette (screensync/modes/album_art.py) for artwork already scaled to ~48×48. */
object ArtPalette {
    /** Up to [limit] (1..3) well-separated colours from packed 0xRRGGBB [pixels], strongest first. */
    fun extract(pixels: IntArray, limit: Int = 3): List<Triple<Int, Int, Int>> {
        val want = limit.coerceIn(1, 3)
        // bin key -> weight, r, g, b sums
        val bins = LinkedHashMap<Int, DoubleArray>()
        var ar = 0.0; var ag = 0.0; var ab = 0.0
        for (p in pixels) {
            val r = (p shr 16) and 0xFF; val g = (p shr 8) and 0xFF; val b = p and 0xFF
            ar += r; ag += g; ab += b
            val max = maxOf(r, g, b); val min = minOf(r, g, b)
            val sat = if (max > 0) (max - min).toDouble() / max else 0.0
            val value = max / 255.0
            if (value <= 0.045 || (sat < 0.08 && value > 0.84)) continue
            val key = ((r / 24) shl 16) or ((g / 24) shl 8) or (b / 24)
            val weight = 0.35 + sat * 1.15 + value * 0.20
            val bucket = bins.getOrPut(key) { DoubleArray(4) }
            bucket[0] += weight; bucket[1] += r * weight; bucket[2] += g * weight; bucket[3] += b * weight
        }
        val candidates = bins.values
            .map { it[0] to Triple(Math.round(it[1] / it[0]).toInt(), Math.round(it[2] / it[0]).toInt(), Math.round(it[3] / it[0]).toInt()) }
            .sortedByDescending { it.first }
        val selected = ArrayList<Triple<Int, Int, Int>>()
        for ((_, colour) in candidates) {
            val c = Rgb(colour.first, colour.second, colour.third)
            if (selected.all { Perceptual.distance(c, Rgb(it.first, it.second, it.third)) >= 0.10 }) selected += colour
            if (selected.size >= want) break
        }
        if (selected.isEmpty()) {
            // Neutral or near-black covers still need a visible, usable result.
            if (pixels.isEmpty()) return listOf(Triple(128, 128, 128))
            val n = pixels.size
            fun clamp(v: Double) = Math.round(v / n).toInt().coerceIn(80, 190)
            return listOf(Triple(clamp(ar), clamp(ag), clamp(ab)))
        }
        return selected
    }
}
