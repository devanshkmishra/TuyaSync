package app.tuyasync.android

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import app.tuyasync.core.Ds22000
import app.tuyasync.core.MusicEngine
import app.tuyasync.core.MusicFrame
import app.tuyasync.core.MusicPalettes
import app.tuyasync.core.WorkMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Runs Screen sync, Music and Album Art in the foreground so they keep going with the app closed or the screen
 * locked, streaming colour on DP 28 like the desktop app. A notification shows while it runs, with Stop.
 */
class LiveService : Service() {
    private data class Frame(val r: Int, val g: Int, val b: Int, val gradient: Boolean)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val main = Handler(Looper.getMainLooper())
    private val app get() = application as TuyaSyncApp
    private val out = Channel<Frame>(Channel.CONFLATED)

    private var mode: LiveMode? = null
    private var holding = false
    private var watching = false
    private var projection: MediaProjection? = null
    private var screen: ScreenCapture? = null
    private var audio: AudioListener? = null
    private var engine: MusicEngine? = null
    private var work: Job? = null
    private var lastLevels = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        scope.launch { send() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val next = runCatching { LiveMode.valueOf(intent.getStringExtra(EXTRA_MODE).orEmpty()) }.getOrNull()
                if (next == null) stopAll() else begin(next, intent)
            }
            else -> stopAll()
        }
        return START_NOT_STICKY
    }

    private fun begin(next: LiveMode, intent: Intent) {
        teardown()
        val settings = Live.settings.value
        val grant = IntentCompat.getParcelableExtra(intent, EXTRA_DATA, Intent::class.java)
        val code = intent.getIntExtra(EXTRA_CODE, 0)
        val wantsProjection = next == LiveMode.SCREEN || (next == LiveMode.MUSIC && settings.source == AudioSource.PHONE)
        val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val wantsMic = next == LiveMode.MUSIC || (next == LiveMode.ALBUM && settings.pulse)
        if (wantsProjection && grant == null) return failEarly(next, "Screen capture wasn't allowed")
        if (wantsMic && !hasMic) return failEarly(next, "TuyaSync needs the microphone for this")

        var type = 0
        if (Build.VERSION.SDK_INT >= 29 && wantsProjection) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        if (Build.VERSION.SDK_INT >= 30 && wantsMic) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        if (Build.VERSION.SDK_INT >= 29 && type == 0) type = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        try {
            ServiceCompat.startForeground(this, NOTE_ID, notification(next), type)
        } catch (error: Exception) {
            return fail("Android didn't allow it: ${error.message}")
        }

        if (wantsProjection) {
            val manager = getSystemService(MediaProjectionManager::class.java)
            val granted = runCatching { manager.getMediaProjection(code, grant!!) }.getOrNull() ?: return fail("Screen capture wasn't allowed")
            granted.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    if (projection === granted) main.post { stopAll() }
                }
            }, main)
            projection = granted
        }

        mode = next
        if (!holding) { app.repository.acquire(); holding = true }
        app.repository.send(Ds22000.power(true), Ds22000.workMode(WorkMode.COLOUR))
        Live.status.value = LiveStatus(mode = next)

        val ok = when (next) {
            LiveMode.SCREEN -> startScreen()
            LiveMode.MUSIC -> startMusic(projection)
            LiveMode.ALBUM -> startAlbum()
        }
        if (!ok) return
        work = scope.launch {
            Live.settings.collect { s ->
                screen?.analyzer?.settings = s.screen()
                engine?.let { e ->
                    e.maxLevel = s.level / 1000.0
                    e.minLevel = 0.12 * e.maxLevel
                    if (mode == LiveMode.MUSIC) e.palette = MusicPalettes.ALL[s.palette] ?: e.palette
                }
            }
        }
    }

    private fun startScreen(): Boolean {
        val p = projection ?: return false
        val capture = ScreenCapture(this, p) { frame ->
            val (r, g, b) = frame.smoothed.ints()
            Live.status.update { it.copy(colour = Triple(r, g, b)) }
            val (lr, lg, lb) = frame.light
            out.trySend(Frame(lr, lg, lb, gradient = true))
        }
        capture.analyzer.settings = Live.settings.value.screen()
        return try {
            capture.start()
            screen = capture
            true
        } catch (error: Exception) {
            capture.stop()
            fail("Couldn't capture the screen: ${error.message}")
            false
        }
    }

    private fun musicEngine(palette: List<Triple<Int, Int, Int>>): MusicEngine = MusicEngine(palette).also {
        it.maxLevel = Live.settings.value.level / 1000.0
        it.minLevel = 0.12 * it.maxLevel
        engine = it
    }

    private fun startMusic(projection: MediaProjection?): Boolean {
        val s = Live.settings.value
        val e = musicEngine(MusicPalettes.ALL[s.palette] ?: MusicPalettes.ALL.getValue(MusicPalettes.DEFAULT))
        val listener = AudioListener(scope, e) { frame -> onMusic(frame, e) }
        if (!listener.start(projection)) {
            fail(if (projection != null) "Couldn't listen to the phone's audio" else "The microphone is busy")
            return false
        }
        audio = listener
        return true
    }

    private fun onMusic(frame: MusicFrame, e: MusicEngine) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastLevels >= 40) {
            lastLevels = now
            Live.status.update { it.copy(colour = Triple(frame.r, frame.g, frame.b), levels = it.levels.drop(1) + frame.energy.toFloat()) }
        }
        val (r, g, b) = e.scaled(frame)
        out.trySend(Frame(r, g, b, gradient = !frame.beat))
    }

    private fun startAlbum(): Boolean {
        app.nowPlaying.acquire()
        watching = true
        val s = Live.settings.value
        if (s.pulse) {
            val e = musicEngine(listOf(Triple(255, 255, 255)))
            val listener = AudioListener(scope, e) { frame -> if (Live.nowPlaying.value?.playing == true) onMusic(frame, e) }
            if (listener.start()) audio = listener
        }
        scope.launch {
            // Without Pulse, the light glides through the artwork's colours, dimmed while paused.
            var t = 0.0
            var palette: List<Triple<Int, Int, Int>> = emptyList()
            var playing = false
            launch {
                combine(Live.nowPlaying, Live.settings) { now, settings -> now to settings }.collect { (now, settings) ->
                    if (now != null && now.palette.isNotEmpty()) {
                        val next = now.palette.take(settings.artColours)
                        if (next != palette) t = 0.0
                        palette = next
                        engine?.palette = next
                    }
                    playing = now?.playing == true
                }
            }
            while (isActive && mode == LiveMode.ALBUM) {
                delay(100)
                if (palette.isEmpty()) continue
                t += 0.1
                val colour = glide(palette, t / 8.0)
                if (audio?.running == true && playing) continue
                Live.status.update { it.copy(colour = colour) }
                val settings = Live.settings.value
                val level = settings.level / 1000.0 * (if (playing) 0.85 else 0.32)
                val peak = maxOf(colour.first, colour.second, colour.third).coerceAtLeast(1)
                val k = level * 255.0 / peak
                out.trySend(Frame((colour.first * k).toInt(), (colour.second * k).toInt(), (colour.third * k).toInt(), gradient = true))
            }
        }
        return true
    }

    /** Sends at most one frame every 100 ms, and skips repeats of what the light already shows. */
    private suspend fun send() {
        var last: Frame? = null
        var lastAt = 0L
        for (frame in out) {
            val now = SystemClock.elapsedRealtime()
            val same = last?.let { abs(it.r - frame.r) + abs(it.g - frame.g) + abs(it.b - frame.b) <= 3 } == true
            if (same && frame.gradient && now - lastAt < 2_000) continue
            app.repository.set(Ds22000.live(frame.r, frame.g, frame.b, frame.gradient))
            last = frame
            lastAt = now
            delay(100)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        screen?.resize()
    }

    /** Android requires startForeground after startForegroundService, even when there is nothing to run. */
    private fun failEarly(mode: LiveMode, message: String) {
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0
        runCatching { ServiceCompat.startForeground(this, NOTE_ID, notification(mode), type) }
        fail(message)
    }

    private fun fail(message: String) {
        Live.errors.tryEmit(message)
        stopAll()
    }

    private fun teardown() {
        work?.cancel()
        work = null
        screen?.stop()
        screen = null
        audio?.stop()
        audio = null
        engine = null
        if (watching) { app.nowPlaying.release(); watching = false }
        projection?.let { p -> projection = null; runCatching { p.stop() } }
        mode = null
    }

    private fun stopAll() {
        teardown()
        Live.status.value = LiveStatus()
        if (holding) { app.repository.release(5_000); holding = false }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        teardown()
        Live.status.value = LiveStatus()
        if (holding) { app.repository.release(5_000); holding = false }
        scope.cancel()
        super.onDestroy()
    }

    private fun notification(mode: LiveMode): android.app.Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "Live modes", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        }
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, LiveService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        val title = when (mode) {
            LiveMode.SCREEN -> "Screen sync"
            LiveMode.MUSIC -> "Music"
            LiveMode.ALBUM -> "Album Art"
        }
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle(title)
            .setContentText(app.repository.profile.value?.name ?: getString(R.string.app_name))
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(0, "Stop", stop)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        private const val ACTION_START = "app.tuyasync.android.live.START"
        private const val ACTION_STOP = "app.tuyasync.android.live.STOP"
        private const val EXTRA_MODE = "mode"
        private const val EXTRA_CODE = "code"
        private const val EXTRA_DATA = "data"
        private const val CHANNEL = "live"
        private const val NOTE_ID = 7

        /** [code] and [grant] are the screen-capture consent result, for Screen sync and phone-audio Music. */
        fun start(context: Context, mode: LiveMode, code: Int = 0, grant: Intent? = null) {
            val intent = Intent(context, LiveService::class.java).setAction(ACTION_START).putExtra(EXTRA_MODE, mode.name)
            if (grant != null) intent.putExtra(EXTRA_CODE, code).putExtra(EXTRA_DATA, grant)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            if (Live.status.value.mode == null) return
            runCatching { context.startService(Intent(context, LiveService::class.java).setAction(ACTION_STOP)) }
        }

        private fun glide(palette: List<Triple<Int, Int, Int>>, t: Double): Triple<Int, Int, Int> {
            if (palette.size == 1) return palette[0]
            val pos = ((t % 1.0) + 1.0) % 1.0 * palette.size
            val i = pos.toInt() % palette.size
            val j = (i + 1) % palette.size
            var f = pos - pos.toInt()
            // Hold each colour, then blend to the next.
            f = ((f - 0.6) / 0.4).coerceIn(0.0, 1.0)
            f = f * f * (3 - 2 * f)
            val a = palette[i]; val b = palette[j]
            return Triple((a.first + (b.first - a.first) * f).toInt(), (a.second + (b.second - a.second) * f).toInt(), (a.third + (b.third - a.third) * f).toInt())
        }
    }
}
