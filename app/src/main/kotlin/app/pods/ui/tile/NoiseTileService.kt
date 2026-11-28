package app.pods.ui.tile

import android.graphics.drawable.Icon
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import app.pods.R
import app.pods.app
import app.pods.notify.Notifications
import app.pods.state.Link
import app.pods.state.PodsState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Quick Settings tile: tap cycles noise control, or connects when the AirPods are elsewhere. */
class NoiseTileService : TileService() {
    private var scope: CoroutineScope? = null
    private var job: Job? = null

    override fun onStartListening() {
        val s = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).also { scope = it }
        job = s.launch { app.repository.state.collect { render(it) } }
    }

    override fun onStopListening() {
        scope?.cancel()
        scope = null
    }

    override fun onClick() {
        val st = app.repository.state.value
        if (st.canControl) app.controller.cycleNoiseMode() else app.controller.connect()
    }

    private fun render(s: PodsState) {
        val tile = qsTile ?: return
        tile.label = s.name
        when {
            s.canControl -> {
                tile.state = Tile.STATE_ACTIVE
                tile.subtitle = listOfNotNull(s.noiseMode?.label, s.battery.headline?.let { "$it%" }).joinToString(" · ")
                tile.icon = Icon.createWithResource(this, Notifications.modeIcon(s.noiseMode))
            }
            s.link == Link.NEARBY -> {
                tile.state = Tile.STATE_INACTIVE
                tile.subtitle = getString(R.string.tile_tap_connect)
                tile.icon = Icon.createWithResource(this, R.drawable.ic_stat_pods)
            }
            else -> {
                tile.state = Tile.STATE_INACTIVE
                tile.subtitle = getString(R.string.tile_not_connected)
                tile.icon = Icon.createWithResource(this, R.drawable.ic_stat_pods)
            }
        }
        tile.updateTile()
    }
}
