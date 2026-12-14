package app.tuyasync.android

import android.graphics.Bitmap
import app.tuyasync.core.MusicPalettes
import app.tuyasync.core.ScreenResponse
import app.tuyasync.core.ScreenSettings
import app.tuyasync.core.ScreenStyle
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow

/** The modes that stream colour to the light from the phone, as the desktop's Screen, Music and Album Art modes do. */
enum class LiveMode { SCREEN, MUSIC, ALBUM }

enum class AudioSource { MIC, PHONE }

/** How the live modes behave; saved in [Prefs]. */
data class LiveSettings(
    val style: ScreenStyle = ScreenStyle.RICH,
    val response: ScreenResponse = ScreenResponse.BALANCED,
    val bars: Boolean = true,
    /** The ceiling for every live mode, 10..1000; the brightness track sets it. */
    val level: Int = 1000,
    val palette: String = MusicPalettes.DEFAULT,
    val source: AudioSource = AudioSource.MIC,
    val artColours: Int = 2,
    val pulse: Boolean = false,
) {
    fun screen(): ScreenSettings = ScreenSettings(style = style, response = response, ignoreBlackBars = bars, maxBrightness = level / 1000.0, minBrightness = minOf(0.08, level / 1000.0))
}

data class LiveStatus(
    val mode: LiveMode? = null,
    /** What the light is showing, at full strength (for the app's picture of it). */
    val colour: Triple<Int, Int, Int> = Triple(255, 255, 255),
    val levels: List<Float> = List(24) { 0f },
)

/** What the phone is playing, from its media sessions. [palette] holds up to three colours from the artwork. */
data class NowPlaying(
    val key: String,
    val title: String,
    val artist: String,
    val playing: Boolean,
    val art: Bitmap?,
    val palette: List<Triple<Int, Int, Int>>,
)

/** Shared between the app's screens and [LiveService]. */
object Live {
    val status = MutableStateFlow(LiveStatus())
    val settings = MutableStateFlow(LiveSettings())
    val nowPlaying = MutableStateFlow<NowPlaying?>(null)
    val errors = MutableSharedFlow<String>(extraBufferCapacity = 4)
}
