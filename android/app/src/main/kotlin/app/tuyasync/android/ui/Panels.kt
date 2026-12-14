package app.tuyasync.android.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.tuyasync.core.Hsv
import app.tuyasync.core.ScenePreset
import app.tuyasync.core.SceneStop
import app.tuyasync.core.ScreenResponse
import app.tuyasync.core.ScreenStyle
import app.tuyasync.core.WorkMode
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------------------------------------- scenes

/** A scene being made or edited on the phone: colour stops as hue/saturation, and how long each blend takes. */
private data class Draft(val name: String, val stops: List<Pair<Float, Float>>, val seconds: Double, val editing: String?)

private val Speeds = listOf(9.0 to "Slow", 5.0 to "Calm", 2.0 to "Quick", 0.0 to "Snap")

private fun Pair<Float, Float>.colour() = Color.hsv(first.coerceIn(0f, 359.9f), second.coerceIn(0f, 1f), 1f)

private fun Draft.toScene(): ScenePreset = ScenePreset(name, stops.map { stop ->
    val c = stop.colour()
    SceneStop((c.red * 255).roundToInt(), (c.green * 255).roundToInt(), (c.blue * 255).roundToInt(), 1000, seconds, if (seconds == 0.0) 1.0 else 0.0)
})

private fun ScenePreset.toDraft(): Draft = Draft(name, stops.map { s ->
    val hsv = Hsv.fromRgb(s.r, s.g, s.b)
    hsv.hue.toFloat() to hsv.saturation / 1000f
}, stops.firstOrNull()?.transitionSeconds ?: 5.0, name)

@Composable
internal fun ScenesPanel(state: RemoteState, act: RemoteActions, startEditing: Boolean = false) {
    var draft by remember {
        mutableStateOf(if (startEditing) Draft(act.newSceneName(), listOf(330f to 1f, 270f to 1f, 190f to 1f), 5.0, null) else null)
    }
    val current = draft
    if (current != null) {
        SceneMaker(current, onChange = { draft = it }, onDone = { draft = null }, act = act)
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 8.dp),
    ) {
        items(state.scenes, key = { it.name }) { scene ->
            val preset = scene.preset
            SceneCard(
                scene.name, scene.colours, state.light.mode == WorkMode.SCENE && state.light.on && state.live.tab == null && scene.name == state.playingScene,
                { act.playScene(scene.name) },
                onEdit = if (preset != null) { { draft = preset.toDraft() } } else null,
            )
        }
        item(key = "+", span = { GridItemSpan(1) }) {
            Box(
                Modifier.height(107.dp).clip(RoundedCornerShape(20.dp)).border(1.5.dp, Ink.Line, RoundedCornerShape(20.dp))
                    .semantics { contentDescription = "New scene" }
                    .pressable(Role.Button, { draft = Draft(act.newSceneName(), listOf(330f to 1f, 270f to 1f, 190f to 1f), 5.0, null) }),
                contentAlignment = Alignment.Center,
            ) { Glyph(G.Plus, Ink.Text2, 26.dp) }
        }
    }
}

@Composable
private fun SceneMaker(draft: Draft, onChange: (Draft) -> Unit, onDone: () -> Unit, act: RemoteActions) {
    var selected by remember { mutableIntStateOf(0) }
    val index = selected.coerceIn(0, draft.stops.lastIndex)
    val stop = draft.stops[index]
    val colours = draft.stops.map { it.colour() }
    val period = ((if (draft.seconds == 0.0) 1.0 else draft.seconds) * draft.stops.size * 1000).toInt().coerceAtLeast(1200)
    val phase = rememberInfiniteTransition(label = "draft").animateFloat(0f, 1f, infiniteRepeatable(tween(period, easing = LinearEasing)), label = "p").value

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // The scene as it will play, at the chosen speed.
        Canvas(Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(14.dp))) {
            if (draft.seconds == 0.0) drawRect(colours[(phase * colours.size).toInt().coerceIn(0, colours.lastIndex)])
            else drawRect(Brush.horizontalGradient((0..16).map { colourAt(colours, it / 16f * 0.5f + phase) }))
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            draft.stops.forEachIndexed { i, s ->
                Swatch(s.colour(), i == index, { selected = i }, onLongClick = if (draft.stops.size > 1) {
                    { onChange(draft.copy(stops = draft.stops.filterIndexed { j, _ -> j != i })) }
                } else null, size = 50.dp, description = "Colour ${i + 1}")
            }
            if (draft.stops.size < 6) AddSwatch({
                onChange(draft.copy(stops = draft.stops + (((draft.stops.last().first + 50f) % 360f) to 1f)))
                selected = draft.stops.size
            }, size = 50.dp)
        }
        fun set(next: Pair<Float, Float>) = onChange(draft.copy(stops = draft.stops.mapIndexed { j, s -> if (j == index) next else s }))
        Track(
            value = stop.first / 360f,
            onChange = { set(it * 360f to stop.second) },
            gradient = hueBrush(),
            knobColour = { Color.hsv((it * 360f).coerceIn(0f, 359f), stop.second, 1f) },
            height = 52.dp,
            label = "Hue",
        )
        Track(
            value = stop.second,
            onChange = { set(stop.first to it) },
            gradient = Brush.horizontalGradient(listOf(Color.White, Color.hsv(stop.first.coerceIn(0f, 359f), 1f, 1f))),
            knobColour = { Color.hsv(stop.first.coerceIn(0f, 359f), it, 1f) },
            height = 52.dp,
            label = "Saturation",
        )
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Speeds.forEach { (seconds, label) -> Pill(label, draft.seconds == seconds, { onChange(draft.copy(seconds = seconds)) }) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RoundButton(G.Close, onDone, "Cancel", size = 52.dp)
            val editing = draft.editing
            if (editing != null) RoundButton(G.Trash, { act.deleteScene(editing); onDone() }, "Delete", size = 52.dp)
            LiveButton(false, G.Play, "Save", { act.saveScene(draft.toScene(), draft.editing); onDone() }, Modifier.weight(1f))
        }
    }
}

// ---------------------------------------------------------------------------------------------------------- screen

/** What each style would make of the same frame: a magenta scene, a cyan corner, grey UI and a subtitle. */
private fun styleResult(style: ScreenStyle): Color = when (style) {
    ScreenStyle.RICH -> Color(0xFFC03CC0)
    ScreenStyle.EDGES -> Color(0xFF9A5CE0)
    ScreenStyle.DOMINANT -> Color(0xFFE8309A)
    ScreenStyle.AVERAGE -> Color(0xFF9A6A9C)
}

@Composable
private fun StyleTile(style: ScreenStyle, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(if (selected) Ink.Raised else Ink.Surface)
            .then(if (selected) Modifier.border(2.dp, Ink.On, RoundedCornerShape(16.dp)) else Modifier)
            .semantics { contentDescription = style.label }
            .pressable(Role.RadioButton, onClick)
            .padding(7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(Modifier.fillMaxWidth().aspectRatio(1.35f).clip(RoundedCornerShape(9.dp))) {
            val w = size.width; val h = size.height
            val dim = if (style == ScreenStyle.EDGES) 0.35f else 1f
            drawRect(Color(0xFF0E0E12))
            drawRect(Color(0xFFE8309A).copy(alpha = dim), Offset(0f, 0f), Size(w * 0.56f, h))
            drawRect(Color(0xFF22C4E8).copy(alpha = dim), Offset(w * 0.56f, 0f), Size(w * 0.44f, h * 0.55f))
            drawRect(Color(0xFF3A3A42).copy(alpha = dim), Offset(w * 0.56f, h * 0.55f), Size(w * 0.44f, h * 0.45f))
            drawRoundRect(Color.White.copy(alpha = 0.85f * dim), Offset(w * 0.24f, h * 0.76f), Size(w * 0.52f, h * 0.08f), CornerRadius(2f))
            when (style) {
                ScreenStyle.EDGES -> {
                    // Only the outer band counts.
                    val band = w * 0.16f
                    drawRect(Color(0xFFE8309A), Offset(0f, 0f), Size(band, h))
                    drawRect(Color(0xFFE8309A), Offset(0f, 0f), Size(w * 0.56f, band * 0.7f))
                    drawRect(Color(0xFFE8309A), Offset(0f, h - band * 0.7f), Size(w * 0.56f, band * 0.7f))
                    drawRect(Color(0xFF22C4E8), Offset(w * 0.56f, 0f), Size(w * 0.44f, band * 0.7f))
                    drawRect(Color(0xFF22C4E8), Offset(w - band, 0f), Size(band, h * 0.55f))
                    drawRect(Color(0xFF3A3A42), Offset(w - band, h * 0.55f), Size(band, h * 0.45f))
                    drawRect(Color(0xFF3A3A42), Offset(w * 0.56f, h - band * 0.7f), Size(w * 0.44f, band * 0.7f))
                }
                ScreenStyle.DOMINANT -> drawRect(Color.White, Offset(1.5f, 1.5f), Size(w * 0.56f - 3f, h - 3f), style = Stroke(2.5f))
                ScreenStyle.AVERAGE -> drawRect(Color(0xFF9A6A9C).copy(alpha = 0.55f))
                ScreenStyle.RICH -> Unit
            }
        }
        // What the light would show.
        Canvas(Modifier.fillMaxWidth().padding(top = 7.dp).height(6.dp)) {
            drawRoundRect(styleResult(style), cornerRadius = CornerRadius(size.height / 2))
        }
        Text(style.label, style = MaterialTheme.typography.labelMedium, color = if (selected) Ink.Text else Ink.Text2, modifier = Modifier.padding(top = 6.dp), maxLines = 1)
    }
}

@Composable
private fun ResponseChip(response: ScreenResponse, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.height(60.dp).clip(RoundedCornerShape(18.dp)).background(if (selected) Ink.On else Ink.Surface2)
            .semantics { contentDescription = response.label }
            .pressable(Role.RadioButton, onClick).padding(horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val ink = if (selected) Ink.OnText else Ink.Text2
        // How the light moves from one colour to the next.
        Canvas(Modifier.size(22.dp, 16.dp)) {
            val w = size.width; val h = size.height
            val k = when (response) { ScreenResponse.FAST -> 9f; ScreenResponse.BALANCED -> 4f; ScreenResponse.SMOOTH -> 1.8f }
            val path = Path()
            for (i in 0..20) {
                val t = i / 20f
                val y = h - h * (1f - kotlin.math.exp(-k * t)) / (1f - kotlin.math.exp(-k))
                if (i == 0) path.moveTo(0f, y) else path.lineTo(t * w, y)
            }
            drawPath(path, ink, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
        }
        VSpace(4.dp)
        Text(response.label, style = MaterialTheme.typography.labelMedium, color = ink, maxLines = 1)
    }
}

@Composable
internal fun ScreenPanel(state: RemoteState, act: RemoteActions) {
    val screen = state.screen
    val live = state.live.tab == Tab.Screen
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ScreenStyle.entries.forEach { style -> StyleTile(style, style == screen.style, { act.screenStyle(style) }, Modifier.weight(1f)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            ScreenResponse.entries.forEach { r -> ResponseChip(r, r == screen.response, { act.screenResponse(r) }, Modifier.weight(1f)) }
            IconToggle(G.Bars, screen.bars, { act.screenBars(!screen.bars) }, "Skip black bars", size = 60.dp)
        }
        Spacer(Modifier.weight(1f))
        LiveButton(live, G.Screen, "Sync screen", { act.screen(!live) })
    }
}

// ---------------------------------------------------------------------------------------------------------- music

@Composable
internal fun MusicPanel(state: RemoteState, act: RemoteActions) {
    val music = state.music
    val listening = state.live.tab == Tab.Music
    val palette = music.palettes[music.palette] ?: listOf(Ink.On)
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.fillMaxWidth().height(92.dp).clip(RoundedCornerShape(22.dp)).background(Ink.Surface).padding(horizontal = 16.dp, vertical = 12.dp)) {
            Canvas(Modifier.fillMaxSize()) {
                val n = 24
                val gap = 4.dp.toPx()
                val bw = (size.width - gap * (n - 1)) / n
                for (i in 0 until n) {
                    val level = if (listening) state.live.levels.getOrElse(i) { 0f } else 0f
                    val h = maxOf(bw, level * size.height)
                    val colour = if (listening) colourAt(palette, i / n.toFloat()) else Ink.Raised
                    drawRoundRect(colour, Offset(i * (bw + gap), (size.height - h) / 2), Size(bw, h), CornerRadius(bw / 2))
                }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            music.palettes.forEach { (name, colours) ->
                val selected = name == music.palette
                Box(
                    Modifier.size(78.dp, 46.dp).clip(RoundedCornerShape(16.dp)).background(if (selected) Ink.On else Ink.Surface2)
                        .semantics { contentDescription = name }
                        .pressable(Role.Button, { act.palette(name) }).padding(5.dp),
                ) {
                    Canvas(Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp))) { drawRect(Brush.horizontalGradient(colours)) }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (music.phoneAudioSupported) {
                // Where the sound comes from: the room, or the phone itself.
                Row(Modifier.clip(RoundedCornerShape(30.dp)).background(Ink.Surface).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconToggle(G.Mic, !music.phoneAudio, { act.phoneAudio(false) }, "Microphone", size = 52.dp)
                    IconToggle(G.Phone, music.phoneAudio, { act.phoneAudio(true) }, "Phone audio", size = 52.dp)
                }
            }
            LiveButton(listening, if (music.phoneAudio) G.Phone else G.Mic, "Listen", { act.listen(!listening) }, Modifier.weight(1f))
        }
    }
}

// ---------------------------------------------------------------------------------------------------------- album

@Composable
private fun Artwork(album: AlbumUi, size: androidx.compose.ui.unit.Dp) {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        val glow = album.palette.firstOrNull()
        if (glow != null) Canvas(Modifier.fillMaxSize()) {
            drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = 0.55f), Color.Transparent)), radius = this.size.minDimension * 0.62f)
        }
        val art = album.art
        val shape = RoundedCornerShape(14.dp)
        if (art != null) {
            Image(art, album.title ?: "Artwork", Modifier.size(size * 0.82f).clip(shape), contentScale = ContentScale.Crop)
        } else {
            Box(Modifier.size(size * 0.82f).clip(shape).background(Ink.Surface2), contentAlignment = Alignment.Center) {
                Glyph(G.Disc, Ink.Text3, size * 0.34f)
            }
        }
    }
}

/** One, two or three dots, in the artwork's own colours. */
@Composable
private fun CountChip(count: Int, palette: List<Color>, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.height(52.dp).clip(RoundedCornerShape(18.dp)).background(if (selected) Ink.Raised else Ink.Surface2)
            .then(if (selected) Modifier.border(2.dp, Ink.On, RoundedCornerShape(18.dp)) else Modifier)
            .semantics { contentDescription = "$count colour" + if (count > 1) "s" else "" }
            .pressable(Role.RadioButton, onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
    ) {
        for (i in 0 until count) {
            val c = palette.getOrNull(i) ?: if (selected) Ink.Text else Ink.Text3
            Box(Modifier.size(14.dp).clip(CircleShape).background(c))
        }
    }
}

@Composable
internal fun AlbumPanel(state: RemoteState, act: RemoteActions) {
    val album = state.album
    val live = state.live.tab == Tab.Album
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Ink.Surface).padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(album, 112.dp)
            HSpace(8.dp)
            Column(Modifier.weight(1f)) {
                val title = album.title?.takeIf { it.isNotBlank() }
                Text(title ?: "—", style = MaterialTheme.typography.titleMedium, color = if (title != null) Ink.Text else Ink.Text3, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (album.artist.isNotBlank()) {
                    Text(album.artist, style = MaterialTheme.typography.bodyMedium, color = Ink.Text2, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                }
                if (title != null) {
                    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Glyph(if (album.playing) G.Play else G.Stop, Ink.Text3, 14.dp)
                        HSpace(8.dp)
                        album.palette.take(3).forEachIndexed { i, c ->
                            Box(Modifier.padding(end = 5.dp).size(12.dp).clip(CircleShape).background(if (i < album.colours) c else c.copy(alpha = 0.25f)))
                        }
                    }
                }
            }
        }
        if (!album.access) {
            Spacer(Modifier.weight(1f))
            LiveButton(false, G.Keys, "Allow access", act.artAccess)
            return@Column
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            (1..3).forEach { n -> CountChip(n, album.palette, album.colours == n, { act.artColours(n) }, Modifier.weight(1f)) }
            IconToggle(G.Wave, album.pulse, { act.pulse(!album.pulse) }, "Pulse to the music")
        }
        Spacer(Modifier.weight(1f))
        LiveButton(live, G.Disc, "Sync artwork", { act.album(!live) })
    }
}
