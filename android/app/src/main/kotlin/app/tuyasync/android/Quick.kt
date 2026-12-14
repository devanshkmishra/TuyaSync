package app.tuyasync.android

import app.tuyasync.core.ConnectionState
import app.tuyasync.core.Dp
import app.tuyasync.core.Ds22000
import app.tuyasync.core.Scenes
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.booleanOrNull

/** One-touch actions shared by the Quick Settings tile and the launcher shortcuts. */
object Quick {
    const val ACTION = "app.tuyasync.android.QUICK"
    const val EXTRA = "do"

    const val TOGGLE = "toggle"
    const val OFF = "off"
    const val WARM = "warm"
    const val NIGHT = "night"
    const val SCENE = "scene"

    /** Runs [what] against the saved light, connecting briefly if needed. Returns the light's power afterwards. */
    suspend fun run(app: TuyaSyncApp, what: String): Boolean? {
        val repository = app.repository
        if (repository.profile.value == null) return null
        repository.acquire()
        try {
            return when (what) {
                TOGGLE -> {
                    withTimeoutOrNull(6_000) { repository.connection.first { it is ConnectionState.Connected } } ?: return null
                    val known = withTimeoutOrNull(3_000) { repository.dps.first { it.containsKey(Dp.SWITCH) } }
                    val on = known?.get(Dp.SWITCH)?.booleanOrNull ?: false
                    if (on) LiveService.stop(app)
                    repository.set(Ds22000.power(!on))
                    !on
                }
                OFF -> { LiveService.stop(app); repository.send(Ds22000.power(false)); false }
                WARM -> {
                    LiveService.stop(app); repository.send(Ds22000.power(true) + Ds22000.white(1000, 0)); true }
                NIGHT -> {
                    LiveService.stop(app); repository.send(Ds22000.power(true) + Ds22000.white(40, 0)); true }
                SCENE -> {
                    LiveService.stop(app)
                    val all = Scenes.BUILTIN + app.prefs.customScenes
                    val scene = all.firstOrNull { it.name == app.prefs.lastScene } ?: Scenes.BUILTIN.first()
                    repository.send(*Ds22000.playScene(scene, app.prefs.sceneLevel).toTypedArray())
                    true
                }
                else -> null
            }
        } finally {
            repository.release()
        }
    }
}
