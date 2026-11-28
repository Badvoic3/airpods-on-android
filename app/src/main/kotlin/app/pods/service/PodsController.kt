package app.pods.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.pods.PodsApp
import app.pods.aap.AapPackets
import app.pods.aap.ControlCommand
import app.pods.aap.NoiseMode
import app.pods.aap.ProximityAdvert
import app.pods.app

/** The one entry point UI, widgets, tile and notification use to act on the AirPods. */
class PodsController(private val appRef: PodsApp) {
    @Volatile private var service: PodsService? = null

    internal fun attach(s: PodsService) { service = s }
    internal fun detach(s: PodsService) { if (service === s) service = null }
    val serviceRunning: Boolean get() = service != null

    private val repo get() = appRef.repository

    /** Connect / take over from another device. */
    fun connect() = PodsService.start(appRef, PodsService.ACTION_TAKEOVER)

    fun setNoiseMode(mode: NoiseMode): Boolean {
        if (!repo.state.value.canControl) { connect(); return false }
        repo.optimisticControl(ControlCommand.LISTENING_MODE, mode.code)
        return send(AapPackets.setNoiseMode(mode))
    }

    /** Cycles through the modes the user picked (same set the stem press-and-hold uses). */
    fun cycleNoiseMode() {
        val s = repo.state.value
        val cycle = cycleOrder(appRef.prefs.current.cycleModes)
        val next = cycle[(cycle.indexOf(s.noiseMode) + 1).mod(cycle.size)]
        setNoiseMode(next)
    }

    /** Saves the modes to switch between and applies them to the AirPods' press-and-hold too. */
    fun setCycleModes(modes: Set<NoiseMode>) {
        if (modes.size < 2) return
        appRef.prefs.update { it.copy(cycleModes = modes) }
        setValue(ControlCommand.LISTENING_MODE_CONFIGS, NoiseMode.maskOf(modes))
    }

    fun setBool(command: ControlCommand, on: Boolean): Boolean {
        repo.optimisticControl(command, if (on) ControlCommand.ON else ControlCommand.OFF)
        return send(AapPackets.setBool(command, on))
    }

    fun setValue(command: ControlCommand, value: Int): Boolean {
        repo.optimisticControl(command, value)
        return send(AapPackets.control(command, value))
    }

    fun rename(name: String): Boolean {
        val ok = send(AapPackets.rename(name))
        if (ok) appRef.prefs.update { it.copy(deviceName = name.trim()) }
        return ok
    }

    internal fun onAdvert(a: ProximityAdvert) { service?.onAdvert(a) }

    private fun send(packet: ByteArray): Boolean = service?.send(packet) == true
}

/** Display order used everywhere modes are listed or cycled. */
fun cycleOrder(modes: Set<NoiseMode>): List<NoiseMode> =
    listOf(NoiseMode.OFF, NoiseMode.TRANSPARENCY, NoiseMode.ADAPTIVE, NoiseMode.NOISE_CANCELLATION).filter { it in modes }

/** Notification / popup actions. */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val c = context.app.controller
        when (intent.action) {
            ACTION_CYCLE -> c.cycleNoiseMode()
            ACTION_CONNECT -> c.connect()
        }
    }

    companion object {
        const val ACTION_CYCLE = "app.pods.action.CYCLE"
        const val ACTION_CONNECT = "app.pods.action.CONNECT"
    }
}
