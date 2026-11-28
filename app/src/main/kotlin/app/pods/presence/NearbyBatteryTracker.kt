package app.pods.presence

import android.os.PowerManager
import app.pods.PodsApp
import app.pods.aap.ProximityAdvert
import app.pods.service.PopupReason
import app.pods.state.BatterySource
import app.pods.state.Link
import kotlin.math.abs

/**
 * Reads battery/lid/in-ear from AirPods adverts without connecting to them, so battery is visible
 * even while the AirPods are on your iPhone or Mac.
 *
 * Matching "your" AirPods: adverts use rotating random addresses, so we learn a fingerprint (model + colour)
 * the first time a strong advert agrees with what we know, then require that fingerprint plus a sane RSSI.
 */
class NearbyBatteryTracker(private val app: PodsApp) {
    private var lastLidOpen = false
    private var lastLidCounter = -1
    private var lastPopupAt = 0L
    private var lastRaw: ByteArray? = null
    var lastAdvert: ProximityAdvert? = null; private set
    var lastRssi: Int = 0; private set

    fun onAdvert(a: ProximityAdvert, rssi: Int) {
        val prefs = app.prefs
        val settings = prefs.current
        if (settings.deviceAddress == null) return

        val known = settings.fingerprint
        if (known == null) {
            if (!shouldLearn(a, rssi)) return
            prefs.update { it.copy(fingerprint = a.fingerprint) }
            app.repository.log("Learned AirPods fingerprint ${a.fingerprint} (rssi $rssi)")
        } else if (a.fingerprint != known || rssi < MIN_RSSI) {
            return
        }

        lastAdvert = a
        lastRssi = rssi
        // Identical payloads repeat many times per second: ignore them.
        if (lastRaw?.contentEquals(a.raw) == true) return
        lastRaw = a.raw
        app.repository.onAdvert(a)
        app.controller.onAdvert(a)
        maybePopup(a)
    }

    /** Learn only from a strong signal (phone right next to the case) or one matching our exact battery numbers. */
    private fun shouldLearn(a: ProximityAdvert, rssi: Int): Boolean {
        if (rssi >= -55) return true
        val b = app.repository.state.value.battery
        if (b.source != BatterySource.EXACT || rssi < -70) return false
        fun close(x: Int?, y: Int?) = x != null && y != null && abs(x - y) <= 10
        return close(a.left, b.left?.percent) && close(a.right, b.right?.percent)
    }

    private fun maybePopup(a: ProximityAdvert) {
        val opened = a.lidOpen && (!lastLidOpen || (lastLidCounter >= 0 && a.lidCounter != lastLidCounter))
        lastLidOpen = a.lidOpen
        lastLidCounter = a.lidCounter
        if (!opened || a.anyInEar) return
        val now = System.currentTimeMillis()
        if (now - lastPopupAt < 15_000) return
        if (!app.getSystemService(PowerManager::class.java).isInteractive) return
        lastPopupAt = now
        val reason = if (app.repository.state.value.link == Link.CONNECTED) PopupReason.CONNECTED else PopupReason.LID_OPENED
        app.popup.show(reason)
    }

    fun forgetFingerprint() {
        app.prefs.update { it.copy(fingerprint = null) }
        lastRaw = null
    }

    private companion object {
        const val MIN_RSSI = -85
    }
}
