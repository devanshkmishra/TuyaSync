package app.tuyasync.android

import android.Manifest
import android.app.Activity
import android.media.projection.MediaProjectionManager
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
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
    val customScenes by viewModel.customScenes.collectAsStateWithLifecycle()
    val live by viewModel.live.collectAsStateWithLifecycle()
    val liveSettings by viewModel.liveSettings.collectAsStateWithLifecycle()
    val nowPlaying by viewModel.nowPlaying.collectAsStateWithLifecycle()
    val artAccess by viewModel.artAccess.collectAsStateWithLifecycle()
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

    LaunchedEffect(Unit) { Live.errors.collect { viewModel.showMessage(it) } }

    // Live modes: what to start once Android has said yes.
    var pending by rememberSaveable { mutableStateOf<LiveMode?>(null) }
    val projection = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val mode = pending
        pending = null
        if (mode != null && result.resultCode == Activity.RESULT_OK && result.data != null) viewModel.startLive(mode, result.resultCode, result.data)
    }
    fun begin(mode: LiveMode) {
        val s = Live.settings.value
        if (mode == LiveMode.SCREEN || (mode == LiveMode.MUSIC && s.source == AudioSource.PHONE)) {
            pending = mode
            projection.launch(context.getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
        } else {
            viewModel.startLive(mode)
        }
    }
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val mode = pending
        pending = null
        if (granted && mode != null) begin(mode) else if (!granted) viewModel.showMessage("TuyaSync needs the microphone for this")
    }
    // Once a live mode is running, ask (once) to show its Stop notification.
    LaunchedEffect(live.mode) {
        if (live.mode != null && Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notify.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    fun startLive(mode: LiveMode) {
        val s = Live.settings.value
        val needsMic = mode == LiveMode.MUSIC || (mode == LiveMode.ALBUM && s.pulse)
        if (needsMic && ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pending = mode
            mic.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            begin(mode)
        }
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
        else -> {
            val art = nowPlaying?.art
            val artImage = remember(art) { art?.asImageBitmap() }
            val liveTab = when (live.mode) {
                LiveMode.SCREEN -> Tab.Screen
                LiveMode.MUSIC -> Tab.Music
                LiveMode.ALBUM -> Tab.Album
                null -> null
            }
            RemoteScreen(
            RemoteState(
                name = current.name,
                connection = connection,
                light = light,
                tab = tab ?: Tab.White,
                saved = saved,
                scenes = viewModel.builtinScenes.map { s -> SceneUi(s.name, s.stops.map { rgb(it.r, it.g, it.b) }) } +
                    customScenes.map { s -> SceneUi(s.name, s.stops.map { rgb(it.r, it.g, it.b) }, preset = s) },
                playingScene = scene,
                sceneLevel = sceneLevel,
                music = MusicUi(
                    palette = liveSettings.palette,
                    palettes = MusicPalettes.ALL.mapValues { (_, colours) -> colours.map { rgb(it.first, it.second, it.third) } },
                    phoneAudio = liveSettings.source == AudioSource.PHONE,
                    phoneAudioSupported = Build.VERSION.SDK_INT >= 29,
                ),
                screen = ScreenUi(liveSettings.style, liveSettings.response, liveSettings.bars),
                album = AlbumUi(
                    access = artAccess,
                    title = nowPlaying?.title,
                    artist = nowPlaying?.artist.orEmpty(),
                    playing = nowPlaying?.playing == true,
                    art = artImage,
                    palette = nowPlaying?.palette.orEmpty().map { rgb(it.first, it.second, it.third) },
                    colours = liveSettings.artColours,
                    pulse = liveSettings.pulse,
                ),
                live = LiveUi(
                    tab = liveTab,
                    colour = rgb(live.colour.first, live.colour.second, live.colour.third),
                    levels = live.levels,
                    level = liveSettings.level / 1000f,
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
                listen = { on -> if (on) startLive(LiveMode.MUSIC) else viewModel.stopLive() },
                palette = viewModel::setPalette,
                phoneAudio = { phone -> viewModel.updateLive { it.copy(source = if (phone) AudioSource.PHONE else AudioSource.MIC) } },
                screen = { on -> if (on) startLive(LiveMode.SCREEN) else viewModel.stopLive() },
                screenStyle = { style -> viewModel.updateLive { it.copy(style = style) } },
                screenResponse = { response -> viewModel.updateLive { it.copy(response = response) } },
                screenBars = { bars -> viewModel.updateLive { it.copy(bars = bars) } },
                album = { on -> if (on) startLive(LiveMode.ALBUM) else viewModel.stopLive() },
                artColours = { n -> viewModel.updateLive { it.copy(artColours = n) } },
                pulse = { on -> viewModel.updateLive { it.copy(pulse = on) } },
                artAccess = {
                    val watcher = (context.applicationContext as TuyaSyncApp).nowPlaying
                    runCatching { context.startActivity(watcher.accessIntent()) }.recoverCatching { context.startActivity(watcher.fallbackAccessIntent()) }
                },
                saveScene = viewModel::saveScene,
                deleteScene = viewModel::deleteScene,
                newSceneName = viewModel::newSceneName,
                timer = viewModel::setTimer,
                night = { viewModel.setWhite(40, 0) },
                settings = { settings = true },
                retry = viewModel::retry,
            ),
            )
        }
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
