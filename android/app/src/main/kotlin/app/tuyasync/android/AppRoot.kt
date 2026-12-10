package app.tuyasync.android

import android.Manifest
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import app.tuyasync.android.ui.rgb
import app.tuyasync.core.MusicPalettes
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

/** Wires the view model to the screens, and handles what needs Android: scanning, files, the microphone. */
@Composable
fun AppRoot(viewModel: LightViewModel) {
    val context = LocalContext.current
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val light by viewModel.light.collectAsStateWithLifecycle()
    val tab by viewModel.tab.collectAsStateWithLifecycle()
    val saved by viewModel.saved.collectAsStateWithLifecycle()
    val scene by viewModel.scene.collectAsStateWithLifecycle()
    val sceneLevel by viewModel.sceneLevel.collectAsStateWithLifecycle()
    val music by viewModel.music.collectAsStateWithLifecycle()
    val dps by viewModel.dps.collectAsStateWithLifecycle()
    val nearby by viewModel.nearby.collectAsStateWithLifecycle()
    val scanning by viewModel.scanning.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    var settings by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(message, profile) {
        if (profile != null && message != null) {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            viewModel.dismissMessage()
        }
    }

    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.startMusic()
    }
    val scanner = rememberLauncherForActivityResult(ScanContract()) { result -> result.contents?.let { viewModel.importShareText(it) } }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
            viewModel.importShareText(text.orEmpty())
        }
    }

    val current = profile
    when {
        current == null -> SetupScreen(
            SetupState(nearby, scanning, message),
            SetupActions(
                scanQr = {
                    scanner.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setPrompt("").setBeepEnabled(false).setOrientationLocked(false))
                },
                openFile = { filePicker.launch(arrayOf("application/json", "text/plain", "*/*")) },
                findNearby = viewModel::scanNearby,
                save = { n, id, key, ip, p -> viewModel.saveManual(n, id, key, ip, p) },
            ),
        )
        settings -> {
            BackHandler { settings = false }
            SettingsScreen(
                current, connection, dps.mapValues { it.value.content },
                SettingsActions(
                    back = { settings = false },
                    reconnect = viewModel::retry,
                    forget = { settings = false; viewModel.forget() },
                    addTile = if (Build.VERSION.SDK_INT >= 33) { { requestTile(context) } } else null,
                ),
            )
        }
        else -> RemoteScreen(
            RemoteState(
                name = current.name,
                connection = connection,
                light = light,
                tab = tab ?: Tab.White,
                saved = saved,
                scenes = viewModel.scenes.map { s -> SceneUi(s.name, s.stops.map { rgb(it.r, it.g, it.b) }) },
                playingScene = scene,
                sceneLevel = sceneLevel,
                music = MusicUi(
                    listening = music.listening,
                    palette = music.palette,
                    palettes = MusicPalettes.ALL.mapValues { (_, colours) -> colours.map { rgb(it.first, it.second, it.third) } },
                    levels = music.levels,
                    colour = rgb(music.colour.first, music.colour.second, music.colour.third),
                ),
                timerMinutes = (light.countdownSeconds + 59) / 60,
            ),
            RemoteActions(
                power = viewModel::setPower,
                tab = viewModel::selectTab,
                brightness = viewModel::setBrightness,
                temperature = viewModel::setTemperature,
                colour = viewModel::setColour,
                saveColour = viewModel::saveColour,
                removeSaved = viewModel::removeSaved,
                playScene = viewModel::playScene,
                listen = { on ->
                    if (!on) viewModel.stopMusic()
                    else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) viewModel.startMusic()
                    else mic.launch(Manifest.permission.RECORD_AUDIO)
                },
                palette = viewModel::setPalette,
                timer = viewModel::setTimer,
                night = { viewModel.setWhite(40, 0) },
                settings = { settings = true },
                retry = viewModel::retry,
            ),
        )
    }
}

private fun requestTile(context: android.content.Context) {
    if (Build.VERSION.SDK_INT < 33) return
    val manager = context.getSystemService(StatusBarManager::class.java) ?: return
    manager.requestAddTileService(
        ComponentName(context, PowerTileService::class.java),
        context.getString(R.string.app_name),
        Icon.createWithResource(context, R.drawable.ic_tile),
        ContextCompat.getMainExecutor(context),
    ) { }
}
