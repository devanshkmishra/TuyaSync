package app.tuyasync.android

import android.content.Context
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import app.tuyasync.core.ScreenAnalyzer
import app.tuyasync.core.ScreenOutput
import kotlin.math.roundToInt

/**
 * Mirrors the phone's screen into a tiny (about 96 px wide) image and reduces each frame to one colour, the way the
 * desktop's ScreenProcessor does. The full-size screen is never stored or sent anywhere.
 */
class ScreenCapture(
    private val context: Context,
    private val projection: MediaProjection,
    private val onFrame: (ScreenOutput) -> Unit,
) {
    val analyzer = ScreenAnalyzer()
    private val thread = HandlerThread("tuyasync-screen").apply { start() }
    private val handler = Handler(thread.looper)
    private var reader: ImageReader? = null
    private var display: VirtualDisplay? = null
    private var size = 0 to 0
    private var pixels = IntArray(0)
    private var frameW = 0
    private var frameH = 0
    private var lastProcessed = 0L
    private var lastFrame = 0L

    /** Re-runs the last frame while the screen is still, so smoothing finishes instead of freezing mid-fade. */
    private val settle = object : Runnable {
        override fun run() {
            val now = SystemClock.elapsedRealtime()
            if (frameW == 0 || now - lastFrame > 3_000) return
            if (now - lastProcessed >= 100) process(now)
            handler.postDelayed(this, 120)
        }
    }

    fun start() {
        size = targetSize()
        val (w, h) = size
        val r = newReader(w, h)
        reader = r
        display = projection.createVirtualDisplay("TuyaSync", w, h, DPI, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.surface, null, handler)
    }

    /** Call when the phone rotates: the mirror keeps the screen's shape so letterbox detection still works. */
    fun resize() = handler.post {
        val next = targetSize()
        if (next == size) return@post
        size = next
        val old = reader
        val r = newReader(next.first, next.second)
        reader = r
        display?.resize(next.first, next.second, DPI)
        display?.surface = r.surface
        old?.close()
        analyzer.reset()
    }

    fun stop() {
        handler.removeCallbacksAndMessages(null)
        handler.post {
            display?.release()
            reader?.close()
            display = null
            reader = null
            thread.quitSafely()
        }
    }

    private fun newReader(w: Int, h: Int) = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2).apply {
        setOnImageAvailableListener({ read(it) }, handler)
    }

    private fun read(r: ImageReader) {
        val image = runCatching { r.acquireLatestImage() }.getOrNull() ?: return
        try {
            val now = SystemClock.elapsedRealtime()
            lastFrame = now
            if (now - lastProcessed < 66) return // ~15 analyses a second is plenty for a 10 Hz light
            val plane = image.planes[0]
            val buffer = plane.buffer
            val rowStride = plane.rowStride
            val pixelStride = plane.pixelStride
            val w = image.width
            val h = image.height
            if (pixels.size != w * h) pixels = IntArray(w * h)
            for (y in 0 until h) {
                var o = y * rowStride
                val row = y * w
                for (x in 0 until w) {
                    pixels[row + x] = ((buffer.get(o).toInt() and 0xFF) shl 16) or ((buffer.get(o + 1).toInt() and 0xFF) shl 8) or (buffer.get(o + 2).toInt() and 0xFF)
                    o += pixelStride
                }
            }
            frameW = w
            frameH = h
            process(now)
            handler.removeCallbacks(settle)
            handler.postDelayed(settle, 120)
        } finally {
            image.close()
        }
    }

    private fun process(now: Long) {
        val dt = if (lastProcessed == 0L) 0.066 else ((now - lastProcessed) / 1000.0).coerceAtMost(0.5)
        lastProcessed = now
        onFrame(analyzer.process(pixels, frameW, frameH, dt))
    }

    private fun targetSize(): Pair<Int, Int> {
        val metrics = context.resources.displayMetrics
        val w = metrics.widthPixels.coerceAtLeast(1)
        val h = metrics.heightPixels.coerceAtLeast(1)
        val scale = LONG_SIDE.toDouble() / maxOf(w, h)
        return (w * scale).roundToInt().coerceAtLeast(16) to (h * scale).roundToInt().coerceAtLeast(16)
    }

    companion object {
        private const val LONG_SIDE = 96
        private const val DPI = 120
    }
}
