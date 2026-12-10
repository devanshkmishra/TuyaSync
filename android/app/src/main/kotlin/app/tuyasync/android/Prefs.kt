package app.tuyasync.android

import android.content.Context
import app.tuyasync.core.Hsv
import app.tuyasync.core.MusicPalettes

/** The phone's own choices: saved colours, the last scene, scene brightness and the music palette. */
class Prefs(context: Context) {
    private val prefs = context.getSharedPreferences("tuyasync", Context.MODE_PRIVATE)

    var savedColours: List<Hsv>
        get() = prefs.getString("saved", "").orEmpty().split(",").mapNotNull { Hsv.decode(it.trim()) }
        set(value) = prefs.edit().putString("saved", value.take(MAX_SAVED).joinToString(",") { it.encode() }).apply()

    var lastScene: String?
        get() = prefs.getString("scene", null)
        set(value) = prefs.edit().putString("scene", value).apply()

    var sceneLevel: Int
        get() = prefs.getInt("sceneLevel", 1000)
        set(value) = prefs.edit().putInt("sceneLevel", value).apply()

    var palette: String
        get() = prefs.getString("palette", MusicPalettes.DEFAULT) ?: MusicPalettes.DEFAULT
        set(value) = prefs.edit().putString("palette", value).apply()

    /** When the light's countdown should end, in wall-clock millis (the light only reports seconds left). */
    var timerEndsAt: Long
        get() = prefs.getLong("timerEnds", 0L)
        set(value) = prefs.edit().putLong("timerEnds", value).apply()

    companion object {
        const val MAX_SAVED = 16
    }
}
