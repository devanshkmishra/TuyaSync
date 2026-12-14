package app.tuyasync.android

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import app.tuyasync.core.MusicEngine
import app.tuyasync.core.MusicFrame
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Listens through the phone's microphone and reports one [MusicFrame] per ~40 ms of audio. Nothing is recorded. */
class MicMusic(private val scope: CoroutineScope, private val engine: MusicEngine, private val onFrame: (MusicFrame) -> Unit) {
    private var job: Job? = null

    val running: Boolean get() = job?.isActive == true

    @SuppressLint("MissingPermission") // The caller asks for RECORD_AUDIO before starting.
    fun start(): Boolean {
        if (running) return true
        val rate = 22_050
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) return false
        val record = runCatching {
            AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 4096))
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
