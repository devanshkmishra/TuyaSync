package app.tuyasync.android.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.tuyasync.core.ConnectionState
import app.tuyasync.core.Hsv
import app.tuyasync.core.LightState
import app.tuyasync.core.ScenePreset
import app.tuyasync.core.ScreenResponse
import app.tuyasync.core.ScreenStyle
import app.tuyasync.core.WorkMode
import kotlin.math.roundToInt

/** A scene card; [preset] is set for scenes made on the phone, which can be edited. */
data class SceneUi(val name: String, val colours: List<Color>, val preset: ScenePreset? = null)

/** A live mode streaming to the light: which tab drives it, the colour it shows, and its ceiling 0..1. */
data class LiveUi(
    val tab: Tab? = null,
    val colour: Color = Color.White,
    val levels: List<Float> = List(24) { 0f },
    val level: Float = 1f,
)

data class MusicUi(
    val palette: String = "Full Spectrum",
    val palettes: Map<String, List<Color>> = emptyMap(),
    /** Listen to what the phone plays instead of the microphone. */
    val phoneAudio: Boolean = false,
    val phoneAudioSupported: Boolean = true,
)

data class ScreenUi(
    val style: ScreenStyle = ScreenStyle.RICH,
    val response: ScreenResponse = ScreenResponse.BALANCED,
    val bars: Boolean = true,
)

data class AlbumUi(
    /** Android's notification access, needed to read what other apps are playing. */
    val access: Boolean = false,
    val title: String? = null,
    val artist: String = "",
    val playing: Boolean = false,
    val art: ImageBitmap? = null,
    val palette: List<Color> = emptyList(),
    val colours: Int = 2,
    val pulse: Boolean = false,
)

/** Everything the remote shows. Built from the light's data points plus the phone's own state. */
data class RemoteState(
    val name: String,
    val connection: ConnectionState,
    val light: LightState,
    val tab: Tab,
    val saved: List<Hsv> = emptyList(),
    val scenes: List<SceneUi> = emptyList(),
    val playingScene: String? = null,
    val sceneLevel: Int = 1000,
    val music: MusicUi = MusicUi(),
    val screen: ScreenUi = ScreenUi(),
    val album: AlbumUi = AlbumUi(),
    val live: LiveUi = LiveUi(),
    val timerMinutes: Int = 0,
    /** Opens the scene maker straight away (used by the screenshot previews). */
    val openSceneMaker: Boolean = false,
)

class RemoteActions(
    val power: (Boolean) -> Unit = {},
    val tab: (Tab) -> Unit = {},
    /** 0..1, `done` is true when the finger lifts. */
    val brightness: (Float, Boolean) -> Unit = { _, _ -> },
    val temperature: (Float) -> Unit = {},
    val colour: (Hsv) -> Unit = {},
    val saveColour: () -> Unit = {},
    val removeSaved: (Hsv) -> Unit = {},
    val playScene: (String) -> Unit = {},
    val listen: (Boolean) -> Unit = {},
    val palette: (String) -> Unit = {},
    val phoneAudio: (Boolean) -> Unit = {},
    val screen: (Boolean) -> Unit = {},
    val screenStyle: (ScreenStyle) -> Unit = {},
    val screenResponse: (ScreenResponse) -> Unit = {},
    val screenBars: (Boolean) -> Unit = {},
    val album: (Boolean) -> Unit = {},
    val artColours: (Int) -> Unit = {},
    val pulse: (Boolean) -> Unit = {},
    val artAccess: () -> Unit = {},
    /** Save a phone scene, replacing the one named [previous] when editing. */
    val saveScene: (ScenePreset, String?) -> Unit = { _, _ -> },
    val deleteScene: (String) -> Unit = {},
    val newSceneName: () -> String = { "Scene" },
    val timer: (Int) -> Unit = {},
    /** Dim warm white in one tap. */
    val night: () -> Unit = {},
    val settings: () -> Unit = {},
    val retry: () -> Unit = {},
)

val PresetHues = listOf(0, 28, 50, 130, 180, 212, 250, 285, 330)
val WhitePresets = listOf(0, 300, 600, 1000)

fun Hsv.colour(): Color = Color.hsv(hue.coerceIn(0, 359).toFloat(), (saturation / 1000f).coerceIn(0f, 1f), 1f)

/** What the batten looks like right now: colours, level 0..1, on, and whether the colours flow. */
fun RemoteState.picture(): Pair<List<Color>, Float> {
    val l = light
    return when {
        live.tab != null -> listOf(live.colour) to live.level
        l.mode == WorkMode.SCENE -> (scenes.firstOrNull { it.name == playingScene }?.colours ?: listOf(Ink.On)) to sceneLevel / 1000f
        l.mode == WorkMode.COLOUR -> listOf(l.colour.colour()) to l.colour.value / 1000f
        else -> listOf(kelvin(l.colourTemp / 1000f)) to l.brightness / 1000f
    }
}

fun RemoteState.level(): Float = when {
    live.tab != null -> live.level
    light.mode == WorkMode.SCENE -> sceneLevel / 1000f
    light.mode == WorkMode.COLOUR -> light.colour.value / 1000f
    else -> light.brightness / 1000f
}

@Composable
fun RemoteScreen(state: RemoteState, act: RemoteActions) {
    val (colours, level) = state.picture()
    val brightest = colours.maxByOrNull { it.red + it.green + it.blue + 0.5f * (maxOf(it.red, it.green, it.blue) - minOf(it.red, it.green, it.blue)) } ?: Ink.On
    val on = state.light.on
    var timerOpen by remember { mutableStateOf(false) }
    val connected = state.connection is ConnectionState.Connected
    val liveTab = when {
        !on -> null
        state.live.tab != null -> state.live.tab
        state.light.mode == WorkMode.SCENE -> Tab.Scenes
        state.light.mode == WorkMode.COLOUR -> Tab.Colour
        state.light.mode == WorkMode.WHITE -> Tab.White
        else -> null
    }

    Column(Modifier.fillMaxSize().background(Ink.Bg).windowInsetsPadding(WindowInsets.safeDrawing)) {
        // Top: which light, whether it's reachable, timer and settings.
        Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 14.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(state.name, style = MaterialTheme.typography.titleLarge, color = Ink.Text)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                    StatusDot(if (connected) Ink.Ok else if (state.connection is ConnectionState.Failed) Ink.Danger else Ink.Warn, 7.dp)
                    HSpace(6.dp)
                    Text(state.connection.short(), style = MaterialTheme.typography.labelMedium, color = Ink.Text2)
                    if (state.timerMinutes > 0) {
                        HSpace(10.dp)
                        Glyph(G.Timer, Ink.Text2, 14.dp)
                        HSpace(3.dp)
                        Text("${state.timerMinutes} min", style = MaterialTheme.typography.labelMedium, color = Ink.Text2)
                    }
                }
            }
            RoundButton(G.Timer, { timerOpen = !timerOpen }, "Timer", on = timerOpen)
            HSpace(8.dp)
            RoundButton(G.Gear, act.settings, "Settings")
        }
        AnimatedVisibility(timerOpen) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to "Off", 15 to "15m", 30 to "30m", 60 to "1h", 120 to "2h", 480 to "8h").forEach { (minutes, text) ->
                    val selected = if (minutes == 0) state.timerMinutes == 0 else state.timerMinutes in (minutes - 14)..minutes
                    Pill(text, selected, { act.timer(minutes); timerOpen = false }, leading = if (minutes == 0) null else { { Glyph(G.Moon, if (selected) Ink.OnText else Ink.Text2, 16.dp) } })
                }
            }
        }

        // The light. Tap it to switch it on or off.
        Box(
            Modifier.fillMaxWidth().height(150.dp).pressable(Role.Switch, { act.power(!on) }),
            contentAlignment = Alignment.Center,
        ) {
            Batten(colours, level, on, moving = state.light.mode == WorkMode.SCENE, modifier = Modifier.fillMaxSize())
            if (!connected) {
                Row(
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp).clip(RoundedCornerShape(16.dp)).background(Ink.Surface2)
                        .pressable(Role.Button, act.retry).padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Glyph(G.Refresh, Ink.Text2, 14.dp)
                    HSpace(6.dp)
                    Text(state.connection.short(), style = MaterialTheme.typography.labelMedium, color = Ink.Text2)
                }
            }
        }

        ModeTabs(state.tab, liveTab, brightest, act.tab, Modifier.padding(horizontal = 14.dp))

        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp).padding(top = 18.dp)) {
            when (state.tab) {
                Tab.White -> WhitePanel(state, act)
                Tab.Colour -> ColourPanel(state, act)
                Tab.Scenes -> ScenesPanel(state, act, state.openSceneMaker)
                Tab.Screen -> ScreenPanel(state, act)
                Tab.Music -> MusicPanel(state, act)
                Tab.Album -> AlbumPanel(state, act)
            }
        }

        // Thumb zone: power and brightness, always here.
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 16.dp, top = 8.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            PowerKnob(on, brightest, { act.power(!on) }, 72.dp)
            HSpace(10.dp)
            val bright = state.level()
            Track(
                value = bright,
                onChange = { act.brightness(it, false) },
                onRelease = { act.brightness(it, true) },
                glyph = G.Sun,
                text = "${(bright * 100).roundToInt().coerceAtLeast(1)}%",
                tint = if (on) brightest else Ink.Text3,
                height = 64.dp,
                label = "Brightness",
            )
        }
    }
}

fun ConnectionState.short(): String = when (this) {
    ConnectionState.Connected -> "Connected"
    ConnectionState.Connecting -> "Connecting"
    ConnectionState.Disconnected -> "Offline"
    is ConnectionState.Failed -> if (keyRejected) "Key rejected" else "Can't reach"
}

@Composable
private fun WhitePanel(state: RemoteState, act: RemoteActions) {
    val white = state.light.mode == WorkMode.WHITE
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Track(
            value = state.light.colourTemp / 1000f,
            onChange = act.temperature,
            glyph = G.Thermo,
            gradient = kelvinBrush(),
            knobColour = { kelvin(it) },
            label = "Colour temperature",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            WhitePresets.forEach { t ->
                Swatch(kelvin(t / 1000f), white && kotlin.math.abs(state.light.colourTemp - t) < 40, { act.temperature(t / 1000f) }, size = 52.dp, description = "White $t")
            }
        }
        val night = white && state.light.colourTemp < 40 && state.light.brightness <= 60
        Pill("Night", night, act.night, leading = { Glyph(G.Moon, if (night) Ink.OnText else Ink.Text2, 16.dp) })
    }
}

@Composable
private fun ColourPanel(state: RemoteState, act: RemoteActions) {
    val c = state.light.colour
    val colourMode = state.light.mode == WorkMode.COLOUR
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Track(
            value = c.hue / 360f,
            onChange = { act.colour(c.copy(hue = (it * 360).roundToInt(), saturation = if (c.saturation < 100) 1000 else c.saturation)) },
            gradient = hueBrush(),
            knobColour = { Color.hsv((it * 360f).coerceIn(0f, 359f), 1f, 1f) },
            label = "Hue",
        )
        Track(
            value = c.saturation / 1000f,
            onChange = { act.colour(c.copy(saturation = (it * 1000).roundToInt())) },
            gradient = Brush.horizontalGradient(listOf(Color.White, Color.hsv(c.hue.coerceIn(0, 359).toFloat(), 1f, 1f))),
            knobColour = { Color.hsv(c.hue.coerceIn(0, 359).toFloat(), it, 1f) },
            label = "Saturation",
        )
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            PresetHues.forEach { h ->
                Swatch(Color.hsv(h.toFloat(), 1f, 1f), colourMode && c.saturation > 900 && kotlin.math.abs(c.hue - h) < 4, { act.colour(Hsv(h, 1000, c.value)) }, description = "Hue $h")
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            AddSwatch(act.saveColour, fill = if (colourMode) c.colour() else null)
            state.saved.forEach { s ->
                Swatch(s.colour(), colourMode && s.hue == c.hue && s.saturation == c.saturation, { act.colour(s.copy(value = c.value)) }, onLongClick = { act.removeSaved(s) }, description = "Saved colour")
            }
        }
    }
}

