package app.tuyasync.preview

import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import app.tuyasync.android.ui.MusicUi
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
import app.tuyasync.core.Scenes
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
    shot(dir, "android-scenes") { RemoteScreen(base.copy(tab = Tab.Scenes, light = base.light.copy(mode = WorkMode.SCENE)), actions) }
    val levels = List(24) { i -> (0.25f + 0.75f * abs(sin(i * 0.55f))).coerceIn(0f, 1f) }
    shot(dir, "android-music") {
        RemoteScreen(base.copy(tab = Tab.Music, light = base.light.copy(mode = WorkMode.COLOUR), music = base.music.copy(listening = true, levels = levels, colour = rgb(142, 45, 255))), actions)
    }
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
