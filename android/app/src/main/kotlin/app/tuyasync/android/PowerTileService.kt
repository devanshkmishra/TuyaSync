package app.tuyasync.android

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import app.tuyasync.core.Dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.serialization.json.booleanOrNull

/** A Quick Settings tile: one tap turns the light on or off without opening the app. */
class PowerTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val app get() = application as TuyaSyncApp

    override fun onStartListening() {
        super.onStartListening()
        val on = app.repository.dps.value[Dp.SWITCH]?.booleanOrNull
        show(on)
    }

    override fun onClick() {
        super.onClick()
        qsTile?.let { it.state = Tile.STATE_UNAVAILABLE; it.updateTile() }
        scope.launch { show(Quick.run(app, Quick.TOGGLE)) }
    }

    private fun show(on: Boolean?) {
        val tile = qsTile ?: return
        tile.label = app.repository.profile.value?.name ?: getString(R.string.app_name)
        tile.state = when {
            app.repository.profile.value == null -> Tile.STATE_UNAVAILABLE
            on == true -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        tile.updateTile()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
