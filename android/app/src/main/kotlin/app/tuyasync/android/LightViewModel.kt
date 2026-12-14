package app.tuyasync.android

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.tuyasync.android.ui.Tab
import app.tuyasync.core.ConnectionState
import app.tuyasync.core.DiscoveredDevice
import app.tuyasync.core.Ds22000
import app.tuyasync.core.Hsv
import app.tuyasync.core.LightProfile
import app.tuyasync.core.LightState
import app.tuyasync.core.MusicEngine
import app.tuyasync.core.MusicPalettes
import app.tuyasync.core.ScenePreset
import app.tuyasync.core.Scenes
import app.tuyasync.core.ShareCode
import app.tuyasync.core.WorkMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.roundToInt

/** The phone's music state, shown on the Music tab. */
data class MusicState(
    val listening: Boolean = false,
    val palette: String = MusicPalettes.DEFAULT,
    val levels: List<Float> = List(24) { 0f },
    val colour: Triple<Int, Int, Int> = Triple(255, 255, 255),
)

class LightViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as TuyaSyncApp
    private val repository = app.repository
    private val prefs = app.prefs

    val profile: StateFlow<LightProfile?> = repository.profile
    val connection: StateFlow<ConnectionState> = repository.connection
    val dps: StateFlow<Map<String, JsonPrimitive>> = repository.dps

    private val _light = MutableStateFlow(LightState())
    /** The light as shown: the device's state, with the user's latest moves applied immediately. */
    val light: StateFlow<LightState> = _light.asStateFlow()

    private val _tab = MutableStateFlow<Tab?>(null)
    val tab: StateFlow<Tab?> = _tab.asStateFlow()

    private val _saved = MutableStateFlow(prefs.savedColours)
    val saved: StateFlow<List<Hsv>> = _saved.asStateFlow()

    private val _scene = MutableStateFlow(prefs.lastScene)
    val scene: StateFlow<String?> = _scene.asStateFlow()
    private val _sceneLevel = MutableStateFlow(prefs.sceneLevel)
    val sceneLevel: StateFlow<Int> = _sceneLevel.asStateFlow()
    val scenes: List<ScenePreset> = Scenes.BUILTIN

    private val engine = MusicEngine(MusicPalettes.ALL.getValue(prefs.palette.takeIf { it in MusicPalettes.ALL } ?: MusicPalettes.DEFAULT))
    private val _music = MutableStateFlow(MusicState(palette = prefs.palette.takeIf { it in MusicPalettes.ALL } ?: MusicPalettes.DEFAULT))
    val music: StateFlow<MusicState> = _music.asStateFlow()
    private val mic = MicMusic(viewModelScope, engine, ::onMusicFrame)
    private var lastLiveSent = 0L

    private val _nearby = MutableStateFlow<List<DiscoveredDevice>>(emptyList())
    val nearby: StateFlow<List<DiscoveredDevice>> = _nearby.asStateFlow()
    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()
    private var scanJob: Job? = null

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    /** Slider writes: only the latest is kept, and at most one goes out every 90 ms. */
    private val outbox = Channel<Map<String, JsonElement>>(Channel.CONFLATED)
    private var lastTouch = 0L

    init {
        viewModelScope.launch {
            repository.dps.collect { dps ->
                // Ignore echoes for a moment after the user touches a control, so sliders don't jump back.
                if (SystemClock.elapsedRealtime() - lastTouch > 800) _light.value = LightState.from(dps)
                if (_tab.value == null && dps.isNotEmpty()) _tab.value = tabFor(_light.value.mode)
            }
        }
        viewModelScope.launch {
            for (write in outbox) {
                repository.set(write)
                delay(90)
            }
        }
    }

    private fun tabFor(mode: WorkMode?): Tab = when (mode) {
        WorkMode.COLOUR -> Tab.Colour
        WorkMode.SCENE -> Tab.Scenes
        WorkMode.MUSIC -> Tab.Music
        else -> Tab.White
    }

    fun onScreen() = repository.acquire()
    fun offScreen() {
        stopMusic()
        repository.release(5_000)
    }
    fun retry() = repository.retry()
    fun dismissMessage() { _message.value = null }
    fun selectTab(tab: Tab) { _tab.value = tab }

    private fun touch() {
        lastTouch = SystemClock.elapsedRealtime()
    }

    fun setPower(on: Boolean) {
        touch()
        if (!on) stopMusic()
        _light.update { it.copy(on = on) }
        repository.send(Ds22000.power(on))
    }

    /** Brightness for whatever the light is doing: white level, colour value, or the scene's ceiling. */
    fun setBrightness(fraction: Float, done: Boolean) {
        val level = (fraction * 1000).roundToInt().coerceIn(Ds22000.MIN_BRIGHTNESS, 1000)
        val state = _light.value
        when (state.mode) {
            WorkMode.SCENE -> {
                _sceneLevel.value = level
                if (done) {
                    prefs.sceneLevel = level
                    _scene.value?.let { playScene(it) }
                }
            }
            WorkMode.COLOUR -> setColour(state.colour.copy(value = level))
            else -> setWhite(level, state.colourTemp)
        }
    }

    fun setTemperature(fraction: Float) = setWhite(_light.value.brightness, (fraction * 1000).roundToInt())

    fun setWhite(brightness: Int, colourTemp: Int) {
        touch()
        stopMusic()
        _light.update { it.copy(on = true, mode = WorkMode.WHITE, brightness = brightness, colourTemp = colourTemp) }
        outbox.trySend(Ds22000.power(true) + Ds22000.white(brightness, colourTemp))
    }

    fun setColour(hsv: Hsv) {
        touch()
        stopMusic()
        _light.update { it.copy(on = true, mode = WorkMode.COLOUR, colour = hsv) }
        outbox.trySend(Ds22000.power(true) + Ds22000.colour(hsv))
    }

    fun saveColour() {
        val c = _light.value.colour.copy(value = 1000)
        val list = listOf(c) + _saved.value.filterNot { it.hue == c.hue && it.saturation == c.saturation }
        _saved.value = list.take(Prefs.MAX_SAVED)
        prefs.savedColours = _saved.value
        if (_light.value.mode != WorkMode.COLOUR) _message.value = null
    }

    fun removeSaved(hsv: Hsv) {
        _saved.value = _saved.value.filterNot { it == hsv }
        prefs.savedColours = _saved.value
    }

    fun playScene(name: String) {
        val scene = scenes.firstOrNull { it.name == name } ?: return
        touch()
        stopMusic()
        _scene.value = name
        prefs.lastScene = name
        _light.update { it.copy(on = true, mode = WorkMode.SCENE) }
        repository.send(*Ds22000.playScene(scene, _sceneLevel.value).toTypedArray())
    }

    fun setTimer(minutes: Int) {
        val seconds = minutes * 60
        _light.update { it.copy(countdownSeconds = seconds) }
        prefs.timerEndsAt = if (seconds > 0) System.currentTimeMillis() + seconds * 1000L else 0L
        repository.send(Ds22000.countdown(seconds))
    }

    // ------------------------------------------------------------------ music

    /** Starts listening; the caller must already hold RECORD_AUDIO. */
    fun startMusic() {
        if (mic.running) return
        repository.send(Ds22000.power(true), Ds22000.workMode(WorkMode.COLOUR))
        if (mic.start()) {
            _music.update { it.copy(listening = true) }
            _light.update { it.copy(on = true) }
        } else {
            _message.value = "The microphone is busy"
        }
    }

    fun stopMusic() {
        if (!mic.running) return
        mic.stop()
        _music.update { it.copy(listening = false, levels = List(24) { 0f }) }
    }

    fun setPalette(name: String) {
        val palette = MusicPalettes.ALL[name] ?: return
        engine.palette = palette
        prefs.palette = name
        _music.update { it.copy(palette = name) }
    }

    private fun onMusicFrame(frame: app.tuyasync.core.MusicFrame) {
        _music.update { state -> state.copy(levels = state.levels.drop(1) + frame.energy.toFloat(), colour = Triple(frame.r, frame.g, frame.b)) }
        val now = SystemClock.elapsedRealtime()
        if (now - lastLiveSent >= 100 || frame.beat) {
            lastLiveSent = now
            val (r, g, b) = engine.scaled(frame)
            outbox.trySend(Ds22000.live(r, g, b, gradient = !frame.beat))
        }
    }

    // ------------------------------------------------------------------ setup

    fun importShareText(text: String): Boolean = try {
        repository.save(ShareCode.parse(text))
        true
    } catch (error: IllegalArgumentException) {
        _message.value = error.message ?: "That isn't a TuyaSync light"
        false
    }

    fun saveManual(name: String, deviceId: String, localKey: String, ip: String, protocol: String): Boolean = try {
        repository.save(LightProfile(name.ifBlank { "My light" }, deviceId.trim(), localKey, ip.trim(), protocol.trim().ifBlank { "3.5" }))
        true
    } catch (error: IllegalArgumentException) {
        _message.value = error.message
        false
    }

    fun forget() {
        stopScan()
        stopMusic()
        repository.forget()
        _light.value = LightState()
        _tab.value = null
    }

    fun scanNearby() {
        if (scanJob?.isActive == true) return
        _nearby.value = emptyList()
        _scanning.value = true
        scanJob = viewModelScope.launch {
            try {
                withTimeoutOrNull(15_000) {
                    repository.nearby().collect { device ->
                        _nearby.update { list -> if (list.any { it.deviceId == device.deviceId }) list else list + device }
                    }
                }
            } catch (error: Exception) {
                _message.value = "Couldn't listen for lights: ${error.message}"
            } finally {
                _scanning.value = false
            }
        }
    }

    fun stopScan() {
        scanJob?.cancel()
        _scanning.value = false
    }

    override fun onCleared() {
        mic.stop()
        super.onCleared()
    }
}
