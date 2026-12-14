package app.tuyasync.android.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.sin

fun rgb(r: Int, g: Int, b: Int): Color = Color(r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))

/** Warm (0) to cool (1) white, as the DS22000's colour temperature runs. */
fun kelvin(t: Float): Color {
    val warm = Color(0xFFFFA757); val mid = Color(0xFFFFF1E0); val cool = Color(0xFFCEE2FF)
    return if (t < 0.5f) lerp(warm, mid, t / 0.5f) else lerp(mid, cool, (t - 0.5f) / 0.5f)
}

fun hueBrush(): Brush = Brush.horizontalGradient((0..12).map { Color.hsv(it * 30f % 360f, 1f, 1f) })
fun kelvinBrush(): Brush = Brush.horizontalGradient((0..8).map { kelvin(it / 8f) })

/** A colour along a list, cycling, with smooth blending; used for scenes and palettes. */
fun colourAt(colours: List<Color>, t: Float): Color {
    if (colours.size == 1) return colours[0]
    val pos = ((t % 1f + 1f) % 1f) * colours.size
    val i = pos.toInt() % colours.size
    val j = (i + 1) % colours.size
    var f = pos - pos.toInt()
    f = f * f * (3 - 2 * f)
    return lerp(colours[i], colours[j], f)
}

/** The batten itself: a glowing bar that shows what the light is doing. */
@Composable
fun Batten(colours: List<Color>, level: Float, on: Boolean, moving: Boolean, modifier: Modifier = Modifier) {
    val shown by animateFloatAsState(if (on) level.coerceIn(0f, 1f) else 0f, tween(450), label = "level")
    val phase = if (moving && colours.size > 1) {
        val transition = rememberInfiniteTransition(label = "flow")
        transition.animateFloat(0f, 1f, infiniteRepeatable(tween(14_000, easing = LinearEasing), RepeatMode.Restart), label = "phase").value
    } else 0f
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val barW = w * 0.86f; val barH = 22.dp.toPx()
        val left = (w - barW) / 2; val top = h / 2 - barH / 2
        val samples = if (colours.size > 1) 10 else 1
        if (shown > 0.01f) {
            for (s in 0 until samples) {
                val t = if (samples == 1) 0.5f else (s + 0.5f) / samples
                val c = colourAt(colours, t + phase)
                val cx = left + barW * t
                val radius = h * 0.5f
                val strength = (if (samples == 1) 0.34f else 0.16f) * shown
                val stretch = if (samples == 1) (barW / 2 + radius * 0.6f) / radius else 1.5f
                drawContext.transform.scale(stretch, 1f, Offset(cx, h / 2))
                drawCircle(
                    Brush.radialGradient(
                        0f to c.copy(alpha = strength), 0.4f to c.copy(alpha = strength * 0.5f), 0.75f to c.copy(alpha = strength * 0.12f), 1f to c.copy(alpha = 0f),
                        center = Offset(cx, h / 2), radius = radius,
                    ),
                    radius, Offset(cx, h / 2),
                )
                drawContext.transform.scale(1f / stretch, 1f, Offset(cx, h / 2))
            }
        }
        val housing = 5.dp.toPx()
        drawRoundRect(Color(0xFF151519), Offset(left - housing, top - housing), Size(barW + housing * 2, barH + housing * 2), CornerRadius((barH + housing * 2) / 2))
        if (shown > 0.01f) {
            val brush = if (samples == 1) Brush.horizontalGradient(listOf(colours[0], colours[0]))
            else Brush.horizontalGradient((0..20).map { colourAt(colours, it / 20f + phase) }, startX = left, endX = left + barW)
            drawRoundRect(brush, Offset(left, top), Size(barW, barH), CornerRadius(barH / 2), alpha = 0.2f + 0.8f * shown)
            drawRoundRect(
                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.45f * shown), Color.White.copy(alpha = 0f)), startY = top, endY = top + barH / 2),
                Offset(left + 4, top + 2), Size(barW - 8, barH / 2), CornerRadius(barH / 4),
            )
            drawRoundRect(brush, Offset(left + 24, top + barH + 22.dp.toPx()), Size(barW - 48, 3.dp.toPx()), CornerRadius(2f), alpha = 0.3f * shown)
        } else {
            drawRoundRect(Color(0xFF1E1E24), Offset(left, top), Size(barW, barH), CornerRadius(barH / 2))
        }
    }
}

/**
 * A thick track you drag anywhere. Either filled in white (or [tint]) up to the value, or a full [gradient] with a
 * ring knob, so the track itself says what it changes.
 */
@Composable
fun Track(
    value: Float,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    glyph: G? = null,
    text: String? = null,
    gradient: Brush? = null,
    knobColour: (Float) -> Color = { Color.White },
    tint: Color? = null,
    height: Dp = 56.dp,
    enabled: Boolean = true,
    onRelease: (Float) -> Unit = {},
    label: String = "",
) {
    var drag by remember { mutableFloatStateOf(-1f) }
    val shown = if (drag >= 0f) drag else value.coerceIn(0f, 1f)
    val change by rememberUpdatedState(onChange)
    val release by rememberUpdatedState(onRelease)
    val radius = height / 2
    Box(
        modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(radius))
            .semantics { contentDescription = "$label ${text ?: ""}" }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val inset = size.height / 2f
                fun at(x: Float) = ((x - inset) / (size.width - inset * 2)).coerceIn(0f, 1f)
                detectTapGestures { o -> val v = at(o.x); change(v); release(v) }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val inset = size.height / 2f
                fun at(x: Float) = ((x - inset) / (size.width - inset * 2)).coerceIn(0f, 1f)
                detectHorizontalDragGestures(
                    onDragStart = { o -> drag = at(o.x); change(drag) },
                    onDragEnd = { val v = drag; drag = -1f; release(v) },
                    onDragCancel = { val v = drag; drag = -1f; release(v) },
                ) { change, _ -> drag = at(change.position.x); change(drag) }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.height / 2
            val knobX = r + (size.width - r * 2) * shown
            val alpha = if (enabled) 1f else 0.35f
            if (gradient != null) {
                drawRoundRect(gradient, cornerRadius = CornerRadius(r), alpha = alpha)
                drawCircle(Color.Black.copy(alpha = 0.25f), r - 2.dp.toPx(), Offset(knobX, r))
                drawCircle(knobColour(shown), r - 6.dp.toPx(), Offset(knobX, r))
                drawCircle(Color.White, r - 6.dp.toPx(), Offset(knobX, r), style = Stroke(3.dp.toPx()))
            } else {
                drawRoundRect(Ink.Raised, cornerRadius = CornerRadius(r))
                val fill = tint ?: Ink.On
                val brush = if (tint != null) Brush.horizontalGradient(listOf(tint.copy(alpha = 0.45f), tint), endX = knobX + r) else Brush.horizontalGradient(listOf(fill, fill))
                drawRoundRect(brush, size = Size(maxOf(size.height, knobX + r), size.height), cornerRadius = CornerRadius(r), alpha = alpha)
            }
        }
        val darkInk = gradient != null || (tint == null || tint.luminanceish() > 0.5f)
        val glyphInk = if (gradient != null) Color.Black.copy(alpha = 0.6f) else if (shown > 0.02f && darkInk) Ink.OnText else Ink.Text
        if (glyph != null) Glyph(glyph, glyphInk, 24.dp, Modifier.align(Alignment.CenterStart).padding(start = radius - 12.dp))
        if (text != null) {
            // The value sits at the end of the track; where the fill passes under it, it flips to dark ink.
            val dimInk = if (gradient != null) Color.Black.copy(alpha = 0.65f) else Ink.Text2
            val fillInk = if (gradient != null) dimInk else if (darkInk) Ink.OnText else Ink.Text
            Text(
                text, style = MaterialTheme.typography.labelLarge, color = dimInk,
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = radius * 0.8f),
            )
            if (gradient == null) {
                Box(
                    Modifier.fillMaxSize().drawWithContent {
                        val r = size.height / 2
                        val fillRight = maxOf(size.height, r + (size.width - r * 2) * shown + r)
                        clipRect(right = fillRight) { this@drawWithContent.drawContent() }
                    },
                ) {
                    Text(
                        text, style = MaterialTheme.typography.labelLarge, color = fillInk,
                        modifier = Modifier.align(Alignment.CenterEnd).padding(end = radius * 0.8f),
                    )
                }
            }
        }
    }
}

private fun Color.luminanceish(): Float = 0.299f * red + 0.587f * green + 0.114f * blue

/** The light's power: a big round button, white and glowing when the light is on. */
@Composable
fun PowerKnob(on: Boolean, glow: Color, onClick: () -> Unit, size: Dp = 64.dp) {
    val fill by animateColorAsState(if (on) Ink.On else Ink.Raised, label = "power")
    Box(
        Modifier.size(size)
            .semantics { contentDescription = if (on) "Turn off" else "Turn on" }
            .pressable(Role.Button, onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            if (on) drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = 0.45f), Color.Transparent)), radius = this.size.minDimension * 0.62f)
            drawCircle(fill, radius = this.size.minDimension / 2 - 4.dp.toPx())
        }
        Glyph(G.Power, if (on) Ink.OnText else Ink.Text, size * 0.42f)
    }
}

/** A round icon button. */
@Composable
fun RoundButton(glyph: G, onClick: () -> Unit, description: String, size: Dp = 44.dp, on: Boolean = false, enabled: Boolean = true) {
    Box(
        Modifier.size(size).clip(CircleShape).background(if (on) Ink.On else Ink.Surface2)
            .semantics { contentDescription = description }
            .pressable(Role.Button, onClick, enabled),
        contentAlignment = Alignment.Center,
    ) { Glyph(glyph, if (!enabled) Ink.Text3 else if (on) Ink.OnText else Ink.Text, size * 0.46f) }
}

@OptIn(ExperimentalFoundationApi::class)
fun Modifier.pressable(role: Role, onClick: () -> Unit, enabled: Boolean = true, onLongClick: (() -> Unit)? = null): Modifier =
    this.combinedClickable(
        interactionSource = MutableInteractionSource(),
        indication = null,
        enabled = enabled,
        role = role,
        onLongClick = onLongClick,
        onClick = onClick,
    )

enum class Tab(val label: String, val glyph: G) {
    White("White", G.Bulb), Colour("Colour", G.Drop), Scenes("Scenes", G.Sparkle),
    Screen("Screen", G.Screen), Music("Music", G.Wave), Album("Album", G.Disc),
}

/** The six ways to drive the light, as thumb-sized tabs. The live one carries the light's colour. */
@Composable
fun ModeTabs(selected: Tab, live: Tab?, liveColour: Color, onSelect: (Tab) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Ink.Surface).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        Tab.entries.forEach { tab ->
            val isSelected = tab == selected
            val bg by animateColorAsState(if (isSelected) Ink.Raised else Color.Transparent, label = "tab")
            Column(
                Modifier.weight(1f).height(60.dp).clip(RoundedCornerShape(18.dp)).background(bg)
                    .semantics { contentDescription = tab.label }
                    .pressable(Role.Tab, { onSelect(tab) }),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                val ink = when {
                    tab == live -> liveColour.takeIf { it.luminanceish() > 0.15f } ?: Ink.On
                    isSelected -> Ink.Text
                    else -> Ink.Text2
                }
                Glyph(tab.glyph, ink, 22.dp)
                Spacer(Modifier.height(4.dp))
                Text(tab.label, style = MaterialTheme.typography.labelMedium, color = if (isSelected || tab == live) Ink.Text else Ink.Text2, maxLines = 1)
            }
        }
    }
}

/** A colour you tap; long-press removes a saved one. */
@Composable
fun Swatch(colour: Color, selected: Boolean, onClick: () -> Unit, onLongClick: (() -> Unit)? = null, size: Dp = 46.dp, white: Boolean = false, description: String = "") {
    Box(
        Modifier.size(size).semantics { contentDescription = description }
            .pressable(Role.Button, onClick, onLongClick = onLongClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val r = this.size.minDimension / 2
            if (selected) drawCircle(Ink.On, r - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
            val inner = r - 5.dp.toPx()
            if (white) drawCircle(Brush.linearGradient(listOf(kelvin(0.1f), kelvin(0.9f)), Offset(center.x - inner, center.y - inner), Offset(center.x + inner, center.y + inner)), inner)
            else drawCircle(colour, inner)
        }
    }
}

@Composable
fun AddSwatch(onClick: () -> Unit, size: Dp = 46.dp, fill: Color? = null) {
    Box(
        Modifier.size(size).semantics { contentDescription = "Save this colour" }.pressable(Role.Button, onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val r = this.size.minDimension / 2 - 5.dp.toPx()
            if (fill != null) drawCircle(fill.copy(alpha = 0.35f), r)
            drawCircle(Ink.Text3, r, style = Stroke(1.5.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(6f, 6f))))
        }
        Glyph(G.Plus, Ink.Text2, 20.dp)
    }
}

/** A scene shown as its colours, flowing while it plays. [onEdit] adds a pencil for scenes made on the phone. */
@Composable
fun SceneCard(name: String, colours: List<Color>, playing: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, onEdit: (() -> Unit)? = null) {
    val phase = if (playing) {
        val transition = rememberInfiniteTransition(label = "scene")
        transition.animateFloat(0f, 1f, infiniteRepeatable(tween(9_000, easing = LinearEasing)), label = "p").value
    } else 0f
    Column(
        modifier.clip(RoundedCornerShape(20.dp)).background(Ink.Surface)
            .then(if (playing) Modifier.border(2.dp, Ink.On, RoundedCornerShape(20.dp)) else Modifier)
            .semantics { contentDescription = name }
            .pressable(Role.Button, onClick, onLongClick = onEdit)
            .padding(10.dp),
    ) {
        Canvas(Modifier.fillMaxWidth().height(58.dp).clip(RoundedCornerShape(14.dp))) {
            drawRect(Brush.horizontalGradient((0..12).map { colourAt(colours, it / 12f + phase) }))
        }
        Row(Modifier.fillMaxWidth().padding(top = 9.dp, start = 4.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(name, style = MaterialTheme.typography.labelLarge, color = if (playing) Ink.Text else Ink.Text2, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (playing) Bars(Modifier.size(16.dp, 14.dp), Ink.On, phase)
            if (onEdit != null) {
                HSpace(6.dp)
                Box(Modifier.size(20.dp).clip(CircleShape).background(Ink.Surface2).semantics { contentDescription = "Edit $name" }.pressable(Role.Button, onEdit), contentAlignment = Alignment.Center) {
                    Glyph(G.Pencil, Ink.Text2, 13.dp)
                }
            }
        }
    }
}

@Composable
fun Bars(modifier: Modifier, colour: Color, phase: Float) {
    Canvas(modifier) {
        val w = size.width / 5
        for (k in 0 until 3) {
            val h = size.height * (0.35f + 0.65f * abs(sin((phase * 40 + k * 0.33f) * Math.PI.toFloat())))
            drawRoundRect(colour, Offset(k * w * 2, (size.height - h) / 2), Size(w, h), CornerRadius(w / 2))
        }
    }
}

/** A small pill that toggles one option. */
@Composable
fun Pill(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, leading: (@Composable () -> Unit)? = null) {
    Row(
        modifier.height(40.dp).clip(RoundedCornerShape(20.dp)).background(if (selected) Ink.On else Ink.Surface2)
            .pressable(Role.Button, onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        leading?.invoke()
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (selected) Ink.OnText else Ink.Text2, textAlign = TextAlign.Center)
    }
}

@Composable
fun Caption(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelSmall, color = Ink.Text3, modifier = modifier)
}

@Composable
fun StatusDot(colour: Color, size: Dp = 8.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(colour))
}

/** A big tappable tile with an icon and a word or two. */
@Composable
fun BigChoice(glyph: G, text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Column(
        modifier.height(112.dp).clip(RoundedCornerShape(22.dp)).background(Ink.Surface)
            .semantics { contentDescription = text }
            .pressable(Role.Button, onClick, enabled),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Glyph(glyph, if (enabled) Ink.Text else Ink.Text3, 30.dp)
        Spacer(Modifier.height(10.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (enabled) Ink.Text else Ink.Text3)
    }
}

/** The one big action of a live mode: start it, or stop it while it runs. */
@Composable
fun LiveButton(live: Boolean, glyph: G, text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val bg by animateColorAsState(if (live) Ink.Raised else Ink.On, label = "live")
    Row(
        modifier.fillMaxWidth().height(60.dp).clip(RoundedCornerShape(30.dp)).background(bg)
            .semantics { contentDescription = if (live) "Stop" else text }
            .pressable(Role.Button, onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Glyph(if (live) G.Stop else glyph, if (live) Ink.Text else Ink.OnText, 22.dp)
        HSpace(8.dp)
        Text(if (live) "Stop" else text, style = MaterialTheme.typography.titleMedium, color = if (live) Ink.Text else Ink.OnText)
    }
}

/** A round toggle showing only an icon. */
@Composable
fun IconToggle(glyph: G, on: Boolean, onClick: () -> Unit, description: String, size: Dp = 52.dp) {
    val bg by animateColorAsState(if (on) Ink.On else Ink.Surface2, label = "toggle")
    Box(
        Modifier.size(size).clip(CircleShape).background(bg).semantics { contentDescription = description }.pressable(Role.Switch, onClick),
        contentAlignment = Alignment.Center,
    ) { Glyph(glyph, if (on) Ink.OnText else Ink.Text2, size * 0.44f) }
}

@Composable
fun HSpace(w: Dp) = Spacer(Modifier.width(w))

@Composable
fun VSpace(h: Dp) = Spacer(Modifier.height(h))
