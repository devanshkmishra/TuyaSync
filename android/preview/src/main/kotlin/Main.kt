package app.tuyasync.preview

import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.LayoutDirection
import app.tuyasync.android.ui.AlbumUi
import app.tuyasync.android.ui.LiveUi
import app.tuyasync.android.ui.MusicUi
import app.tuyasync.android.ui.ScreenUi
import app.tuyasync.android.ui.RemoteActions
import app.tuyasync.android.ui.RemoteScreen
import app.tuyasync.android.ui.RemoteState
import app.tuyasync.android.ui.SceneUi
import app.tuyasync.android.ui.SettingsActions
import app.tuyasync.android.ui.SettingsScreen
import app.tuyasync.android.ui.SetupActions
import app.tuyasync.android.ui.SetupScreen
import app.tuyasync.android.ui.SetupState
import app.tuyasync.android.ui.Tab
import app.tuyasync.android.ui.TuyaSyncTheme
import app.tuyasync.android.ui.rgb
import app.tuyasync.core.ConnectionState
import app.tuyasync.core.DiscoveredDevice
import app.tuyasync.core.Hsv
import app.tuyasync.core.LightProfile
import app.tuyasync.core.LightState
import app.tuyasync.core.MusicPalettes
import app.tuyasync.core.ScenePreset
import app.tuyasync.core.SceneStop
import app.tuyasync.core.Scenes
import app.tuyasync.core.ScreenResponse
import app.tuyasync.core.ScreenStyle
import app.tuyasync.core.WorkMode
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.math.abs
import kotlin.math.sin

private const val W = 412
private const val H = 892
private const val SCALE = 2.5f

fun shot(dir: File, name: String, content: @Composable () -> Unit) {
    val scene = ImageComposeScene((W * SCALE).toInt(), (H * SCALE).toInt(), Density(SCALE)) { TuyaSyncTheme(content) }
    scene.render(0)
    val image = scene.render(2_000_000_000L)
    File(dir, "$name.png").writeBytes(image.encodeToData(EncodedImageFormat.PNG)!!.bytes)
    scene.close()
    println("wrote $name")
}

fun main(args: Array<String>) {
    val dir = File(args.firstOrNull() ?: "build/shots").apply { mkdirs() }
    val scenes = Scenes.BUILTIN.map { s -> SceneUi(s.name, s.stops.map { rgb(it.r, it.g, it.b) }) }
    val palettes = MusicPalettes.ALL.mapValues { (_, c) -> c.map { rgb(it.first, it.second, it.third) } }
    val base = RemoteState(
        name = "Desk batten",
        connection = ConnectionState.Connected,
        light = LightState(on = true, mode = WorkMode.WHITE, brightness = 780, colourTemp = 280),
        tab = Tab.White,
        saved = listOf(Hsv(172, 760, 1000), Hsv(32, 800, 1000), Hsv(330, 640, 1000)),
        scenes = scenes,
        playingScene = "Aurora",
        sceneLevel = 820,
        music = MusicUi(palette = "Vaporwave", palettes = palettes),
    )
    val actions = RemoteActions()
    shot(dir, "android-white") { RemoteScreen(base, actions) }
    shot(dir, "android-colour") { RemoteScreen(base.copy(tab = Tab.Colour, light = base.light.copy(mode = WorkMode.COLOUR, colour = Hsv(330, 640, 860))), actions) }
    val levels = List(24) { i -> (0.25f + 0.75f * abs(sin(i * 0.55f))).coerceIn(0f, 1f) }
    shot(dir, "android-music") {
        RemoteScreen(base.copy(tab = Tab.Music, light = base.light.copy(mode = WorkMode.COLOUR), live = LiveUi(Tab.Music, rgb(142, 45, 255), levels, 0.9f)), actions)
    }
    shot(dir, "android-screen") {
        RemoteScreen(base.copy(tab = Tab.Screen, light = base.light.copy(mode = WorkMode.COLOUR), live = LiveUi(Tab.Screen, rgb(232, 60, 150), level = 0.85f)), actions)
    }
    shot(dir, "android-screen-idle") { RemoteScreen(base.copy(tab = Tab.Screen, screen = ScreenUi(ScreenStyle.EDGES, ScreenResponse.SMOOTH, bars = false)), actions) }
    val art = artwork()
    val album = AlbumUi(access = true, title = "Midnight Drive", artist = "Neon Coast", playing = true, art = art, palette = listOf(rgb(236, 72, 120), rgb(70, 60, 200), rgb(255, 170, 60)), colours = 2)
    shot(dir, "android-album") {
        RemoteScreen(base.copy(tab = Tab.Album, light = base.light.copy(mode = WorkMode.COLOUR), album = album, live = LiveUi(Tab.Album, rgb(236, 72, 120), level = 0.8f)), actions)
    }
    shot(dir, "android-album-access") { RemoteScreen(base.copy(tab = Tab.Album, album = AlbumUi()), actions) }
    val mine = ScenePreset("Scene 1", listOf(SceneStop(255, 60, 120), SceneStop(255, 160, 40), SceneStop(120, 60, 255)))
    val withMine = base.copy(scenes = scenes + SceneUi(mine.name, mine.stops.map { rgb(it.r, it.g, it.b) }, preset = mine))
    shot(dir, "android-scenes") { RemoteScreen(withMine.copy(tab = Tab.Scenes, light = base.light.copy(mode = WorkMode.SCENE)), actions) }
    shot(dir, "android-scene-maker") { RemoteScreen(withMine.copy(tab = Tab.Scenes, openSceneMaker = true), actions) }
    shot(dir, "android-off") { RemoteScreen(base.copy(light = base.light.copy(on = false), timerMinutes = 0), actions) }
    shot(dir, "android-offline") { RemoteScreen(base.copy(connection = ConnectionState.Failed("timeout"), timerMinutes = 30), actions) }
    shot(dir, "android-setup") {
        SetupScreen(SetupState(nearby = listOf(DiscoveredDevice("bf0123456789abcdef", "192.168.1.3", "3.5", null))), SetupActions(), startWithKeys = true)
    }
    shot(dir, "android-settings") {
        SettingsScreen(
            LightProfile("Desk batten", "bf0123456789abcdef", "0123456789abcdef", "192.168.1.3", "3.5"),
            ConnectionState.Connected,
            mapOf("20" to "true", "21" to "white", "22" to "780", "23" to "280", "24" to "014a02800320", "26" to "0"),
            SettingsActions(addTile = {}),
        )
    }
}

/** A made-up cover for the Album Art preview. */
private fun artwork(): ImageBitmap {
    val image = ImageBitmap(256, 256)
    val canvas = androidx.compose.ui.graphics.Canvas(image)
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, canvas, androidx.compose.ui.geometry.Size(256f, 256f)) {
        drawRect(Brush.linearGradient(listOf(rgb(70, 60, 200), rgb(236, 72, 120)), Offset(0f, 256f), Offset(256f, 0f)))
        drawCircle(rgb(255, 170, 60), 54f, Offset(170f, 92f))
        drawRect(rgb(20, 16, 40), Offset(0f, 190f), androidx.compose.ui.geometry.Size(256f, 66f))
    }
    return image
}
