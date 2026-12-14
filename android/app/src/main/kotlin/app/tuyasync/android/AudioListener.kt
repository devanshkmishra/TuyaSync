package app.tuyasync.android

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.os.Build
import android.os.SystemClock
import app.tuyasync.core.MusicEngine
import app.tuyasync.core.MusicFrame
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Listens to the microphone, or to what the phone itself is playing (Android 10+, through a screen-capture grant),
 * and reports one [MusicFrame] per 40 ms of audio. Nothing is recorded or stored.
 */
class AudioListener(private val scope: CoroutineScope, private val engine: MusicEngine, private val onFrame: (MusicFrame) -> Unit) {
    private var job: Job? = null

    val running: Boolean get() = job?.isActive == true

    @SuppressLint("MissingPermission") // The app asks for RECORD_AUDIO before starting.
    fun start(projection: MediaProjection? = null): Boolean {
        if (running) return true
        val rate = 22_050
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) return false
        val format = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build()
        val record = runCatching {
            if (projection != null && Build.VERSION.SDK_INT >= 29) {
                val capture = AudioPlaybackCaptureConfiguration.Builder(projection)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_GAME)
                    .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                    .build()
                AudioRecord.Builder().setAudioFormat(format).setBufferSizeInBytes(maxOf(min, 4096)).setAudioPlaybackCaptureConfig(capture).build()
            } else {
                AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 4096))
            }
        }.getOrNull() ?: return false
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            return false
        }
        job = scope.launch(Dispatchers.Default) {
            val buffer = ShortArray(882) // 40 ms
            record.startRecording()
            try {
                while (isActive) {
                    val count = record.read(buffer, 0, buffer.size)
                    if (count > 0) onFrame(engine.process(buffer, count, SystemClock.elapsedRealtime()))
                    else if (count < 0) break
                }
            } finally {
                runCatching { record.stop() }
                record.release()
            }
        }
        return true
    }

    fun stop() {
        job?.cancel()
        job = null
    }
}
