package app.tuyasync.android

import android.content.Context
import app.tuyasync.core.Hsv
import app.tuyasync.core.MusicPalettes
import app.tuyasync.core.ScenePreset
import app.tuyasync.core.SceneStop
import app.tuyasync.core.ScreenResponse
import app.tuyasync.core.ScreenStyle
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** The phone's own choices: saved colours, scenes, and how each live mode behaves. */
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
        get() = prefs.getString("palette", MusicPalettes.DEFAULT)?.takeIf { it in MusicPalettes.ALL } ?: MusicPalettes.DEFAULT
        set(value) = prefs.edit().putString("palette", value).apply()

    /** When the light's countdown should end, in wall-clock millis (the light only reports seconds left). */
    var timerEndsAt: Long
        get() = prefs.getLong("timerEnds", 0L)
        set(value) = prefs.edit().putLong("timerEnds", value).apply()

    var live: LiveSettings
        get() = LiveSettings(
            style = enumOr(prefs.getString("screenStyle", null), ScreenStyle.RICH),
            response = enumOr(prefs.getString("screenResponse", null), ScreenResponse.BALANCED),
            bars = prefs.getBoolean("screenBars", true),
            level = prefs.getInt("liveLevel", 1000),
            palette = palette,
            source = enumOr(prefs.getString("musicSource", null), AudioSource.MIC),
            artColours = prefs.getInt("artColours", 2).coerceIn(1, 3),
            pulse = prefs.getBoolean("artPulse", false),
        )
        set(value) = prefs.edit()
            .putString("screenStyle", value.style.name).putString("screenResponse", value.response.name)
            .putBoolean("screenBars", value.bars).putInt("liveLevel", value.level).putString("palette", value.palette)
            .putString("musicSource", value.source.name).putInt("artColours", value.artColours).putBoolean("artPulse", value.pulse)
            .apply()

    /** Scenes made on the phone. */
    var customScenes: List<ScenePreset>
        get() = runCatching {
            Json.parseToJsonElement(prefs.getString("customScenes", "[]") ?: "[]").jsonArray.map { item ->
                val o = item.jsonObject
                ScenePreset(o.getValue("name").jsonPrimitive.content, o.getValue("stops").jsonArray.map { s ->
                    val stop = s.jsonArray
                    SceneStop(
                        stop[0].jsonPrimitive.content.toInt(), stop[1].jsonPrimitive.content.toInt(), stop[2].jsonPrimitive.content.toInt(),
                        stop[3].jsonPrimitive.content.toInt(), stop[4].jsonPrimitive.double,
                    )
                })
            }
        }.getOrDefault(emptyList())
        set(value) {
            val json = buildJsonArray {
                value.forEach { scene ->
                    add(buildJsonObject {
                        put("name", scene.name)
                        put("stops", JsonArray(scene.stops.map { JsonArray(listOf(JsonPrimitive(it.r), JsonPrimitive(it.g), JsonPrimitive(it.b), JsonPrimitive(it.brightness), JsonPrimitive(it.transitionSeconds))) }))
                    })
                }
            }
            prefs.edit().putString("customScenes", json.toString()).apply()
        }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        runCatching { enumValueOf<E>(name ?: "") }.getOrDefault(default)

    companion object {
        const val MAX_SAVED = 16
    }
}

