package app.tuyasync.android.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Line icons on a 24-unit grid, drawn the same way as the desktop app's glyphs. */
enum class G { Power, Sun, Thermo, Drop, Bulb, Sparkle, Wave, Gear, Plus, Timer, Back, Qr, File, Keys, Wifi, Trash, Refresh, Check, Close, Play, Stop, Mic, Moon, Screen, Disc, Phone, Bars, Pencil }

@Composable
fun Glyph(glyph: G, tint: Color, size: Dp = 22.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) { drawGlyph(glyph, tint) }
}

fun DrawScope.drawGlyph(glyph: G, c: Color, strokeWidth: Float = 1.8f) {
    val k = size.minDimension / 24f
    scale(k, k, pivot = Offset.Zero) {
        val st = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float, w: Float = strokeWidth) =
            drawLine(c, Offset(x1, y1), Offset(x2, y2), w, StrokeCap.Round)
        fun poly(vararg p: Float, close: Boolean = false) {
            val path = Path().apply {
                moveTo(p[0], p[1]); var i = 2
                while (i < p.size) { lineTo(p[i], p[i + 1]); i += 2 }
                if (close) close()
            }
            drawPath(path, c, style = st)
        }
        fun circle(x: Float, y: Float, r: Float, fill: Boolean = false) =
            drawCircle(c, r, Offset(x, y), style = if (fill) Fill else st)
        when (glyph) {
            G.Power -> {
                drawArc(c, -55f, 290f, false, Offset(5f, 5.5f), Size(14f, 14f), style = Stroke(2f, cap = StrokeCap.Round))
                line(12f, 3.5f, 12f, 11f, 2f)
            }
            G.Sun -> {
                circle(12f, 12f, 3.6f)
                for (i in 0 until 8) {
                    val a = i * PI / 4
                    line((12 + 6.4 * cos(a)).toFloat(), (12 + 6.4 * sin(a)).toFloat(), (12 + 8.4 * cos(a)).toFloat(), (12 + 8.4 * sin(a)).toFloat())
                }
            }
            G.Moon -> {
                val p = Path().apply {
                    moveTo(15.5f, 4f)
                    cubicTo(9f, 4.5f, 4.5f, 9f, 4.5f, 13f)
                    cubicTo(4.5f, 17.5f, 8f, 20f, 12f, 20f)
                    cubicTo(16f, 20f, 19f, 17f, 20f, 14f)
                    cubicTo(13f, 16f, 10f, 9f, 15.5f, 4f)
                }
                drawPath(p, c, style = st)
            }
            G.Thermo -> {
                val p = Path().apply {
                    moveTo(10f, 14f); lineTo(10f, 5.5f)
                    cubicTo(10f, 3f, 14f, 3f, 14f, 5.5f); lineTo(14f, 14f)
                    cubicTo(17.5f, 16f, 16f, 20.5f, 12f, 20.5f); cubicTo(8f, 20.5f, 6.5f, 16f, 10f, 14f)
                }
                drawPath(p, c, style = st)
                circle(12f, 16.5f, 1.6f, fill = true)
            }
            G.Drop -> {
                val p = Path().apply {
                    moveTo(12f, 3.5f)
                    cubicTo(12f, 3.5f, 5.5f, 10.5f, 5.5f, 14.5f)
                    cubicTo(5.5f, 18.2f, 8.4f, 20.5f, 12f, 20.5f)
                    cubicTo(15.6f, 20.5f, 18.5f, 18.2f, 18.5f, 14.5f)
                    cubicTo(18.5f, 10.5f, 12f, 3.5f, 12f, 3.5f)
                }
                drawPath(p, c, style = st)
            }
            G.Bulb -> {
                circle(12f, 10f, 5.4f)
                line(9.5f, 18f, 14.5f, 18f); line(10.5f, 20.5f, 13.5f, 20.5f)
                line(10f, 15.2f, 10f, 18f); line(14f, 15.2f, 14f, 18f)
            }
            G.Sparkle -> {
                val p = Path().apply {
                    moveTo(11f, 3.5f)
                    cubicTo(11.6f, 8.6f, 13.2f, 10.4f, 18.5f, 11f)
                    cubicTo(13.2f, 11.6f, 11.6f, 13.4f, 11f, 18.5f)
                    cubicTo(10.4f, 13.4f, 8.8f, 11.6f, 3.5f, 11f)
                    cubicTo(8.8f, 10.4f, 10.4f, 8.6f, 11f, 3.5f)
                }
                drawPath(p, c, style = st)
                line(18.5f, 16.5f, 18.5f, 21f); line(16.25f, 18.75f, 20.75f, 18.75f)
            }
            G.Wave -> listOf(4.5f to 4f, 8.25f to 10f, 12f to 15f, 15.75f to 8f, 19.5f to 5f).forEach { (x, h) -> line(x, 12 - h / 2, x, 12 + h / 2, 2f) }
            G.Mic -> {
                drawRoundRect(c, Offset(9f, 3.5f), Size(6f, 11f), CornerRadius(3f), style = st)
                drawArc(c, 0f, 180f, false, Offset(5.5f, 6f), Size(13f, 12f), style = st)
                line(12f, 18f, 12f, 20.5f)
            }
            G.Gear -> {
                circle(12f, 12f, 3f)
                val p = Path()
                for (i in 0..16) {
                    val a = i * PI / 8 - PI / 2
                    val r = if (i % 2 == 0) 8.6 else 6.6
                    val x = (12 + r * cos(a)).toFloat(); val y = (12 + r * sin(a)).toFloat()
                    if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                }
                drawPath(p, c, style = st)
            }
            G.Plus -> { line(12f, 5.5f, 12f, 18.5f, 2f); line(5.5f, 12f, 18.5f, 12f, 2f) }
            G.Close -> { line(6.5f, 6.5f, 17.5f, 17.5f, 2f); line(17.5f, 6.5f, 6.5f, 17.5f, 2f) }
            G.Check -> poly(5.5f, 12.5f, 10f, 17f, 18.5f, 7.5f)
            G.Timer -> { circle(12f, 13f, 7.5f); line(12f, 13f, 12f, 9f); line(10f, 3.5f, 14f, 3.5f) }
            G.Back -> poly(14.5f, 6.5f, 9f, 12f, 14.5f, 17.5f)
            G.Qr -> {
                listOf(Offset(4f, 4f), Offset(14f, 4f), Offset(4f, 14f)).forEach { drawRoundRect(c, it, Size(6f, 6f), CornerRadius(1.2f), style = st) }
                drawRect(c, Offset(14f, 14f), Size(2.5f, 2.5f)); drawRect(c, Offset(17.5f, 17.5f), Size(2.5f, 2.5f))
                drawRect(c, Offset(17.5f, 14f), Size(2.5f, 2.5f)); drawRect(c, Offset(14f, 17.5f), Size(2.5f, 2.5f))
            }
            G.File -> {
                poly(6f, 3.5f, 14f, 3.5f, 18.5f, 8f, 18.5f, 20.5f, 6f, 20.5f, close = true)
                poly(13.5f, 3.5f, 13.5f, 8.5f, 18.5f, 8.5f)
            }
            G.Keys -> {
                circle(8f, 12f, 4f)
                line(12f, 12f, 20.5f, 12f); line(17.5f, 12f, 17.5f, 15.5f); line(20.5f, 12f, 20.5f, 14.5f)
            }
            G.Wifi -> {
                drawArc(c, 225f, 90f, false, Offset(2.5f, 5f), Size(19f, 19f), style = st)
                drawArc(c, 225f, 90f, false, Offset(6f, 8.5f), Size(12f, 12f), style = st)
                circle(12f, 18f, 1.3f, fill = true)
            }
            G.Trash -> {
                line(4.5f, 6.5f, 19.5f, 6.5f)
                poly(9.5f, 6.5f, 9.5f, 4f, 14.5f, 4f, 14.5f, 6.5f)
                poly(6.5f, 6.5f, 7.5f, 20f, 16.5f, 20f, 17.5f, 6.5f)
            }
            G.Refresh -> {
                drawArc(c, -30f, 300f, false, Offset(5f, 5f), Size(14f, 14f), style = st)
                poly(19f, 4.5f, 18.6f, 9f, 14.2f, 8.4f)
            }
            G.Play -> drawPath(Path().apply { moveTo(8.5f, 5.5f); lineTo(18.5f, 12f); lineTo(8.5f, 18.5f); close() }, c)
            G.Stop -> drawRoundRect(c, Offset(6.5f, 6.5f), Size(11f, 11f), CornerRadius(2.2f))
            G.Screen -> {
                drawRoundRect(c, Offset(3.5f, 5f), Size(17f, 11.5f), CornerRadius(2.2f), style = st)
                line(9f, 20f, 15f, 20f); line(12f, 16.5f, 12f, 20f)
            }
            G.Disc -> {
                circle(12f, 12f, 8.5f)
                circle(12f, 12f, 2.4f)
                drawArc(c, 200f, 70f, false, Offset(6.5f, 6.5f), Size(11f, 11f), style = st)
            }
            G.Phone -> {
                drawRoundRect(c, Offset(7f, 3.5f), Size(10f, 17f), CornerRadius(2.4f), style = st)
                line(10.5f, 17.5f, 13.5f, 17.5f)
            }
            G.Bars -> {
                drawRoundRect(c, Offset(3.5f, 5f), Size(17f, 14f), CornerRadius(2.2f), style = st)
                drawRect(c, Offset(3.5f, 5f), Size(17f, 3f)); drawRect(c, Offset(3.5f, 16f), Size(17f, 3f))
            }
            G.Pencil -> {
                poly(5f, 19f, 5.6f, 15.4f, 15.6f, 5.4f, 18.6f, 8.4f, 8.6f, 18.4f, close = true)
                line(13.6f, 7.4f, 16.6f, 10.4f)
            }
        }
    }
}
