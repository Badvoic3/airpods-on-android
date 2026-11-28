package app.pods.presence

import app.pods.aap.DecryptedAdvert
import app.pods.aap.ProximityAdvert
import app.pods.aap.ProximityCrypto
import app.pods.aap.toHex
import app.pods.data.SettingsStore
import app.pods.service.PopupReason
import app.pods.state.BatterySource
import app.pods.state.Link
import app.pods.state.PodsRepository
import kotlin.math.abs

/**
 * Reads battery/lid/in-ear from AirPods adverts without connecting to them, so battery is visible
 * even while the AirPods are on your iPhone or Mac.
 *
 * Matching "your" AirPods: adverts use rotating random addresses, so we learn a fingerprint (model + colour)
 * the first time a strong advert agrees with what we know, then require that fingerprint plus a sane RSSI.
 */
class NearbyBatteryTracker(
    private val prefs: SettingsStore,
    private val repository: PodsRepository,
    /** Forwards cleartext adverts to the running service (BLE-only ear detection). */
    private val onAdvertForService: (ProximityAdvert) -> Unit,
    private val showPopup: (PopupReason) -> Unit,
    private val isInteractive: () -> Boolean,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private var lastLidOpen = false
    private var lastLidCounter = -1
    private var lastPopupAt = 0L
    private var lastRaw: ByteArray? = null
    var lastAdvert: ProximityAdvert? = null; private set
    var lastRssi: Int = 0; private set

    private var lastMatchAt = 0L
    private var lastPlain: ByteArray? = null
    var lastDecrypted: DecryptedAdvert? = null; private set

    /** Entry point for every Apple proximity advert (type 0x07). */
    fun onRaw(data: ByteArray, address: String, rssi: Int) {
        if (data.isEmpty() || data[0].toInt() != 0x07) return
        val irk = prefs.irk
        val enc = prefs.encKey
        if (irk != null && enc != null) {
            val plain = ProximityCrypto.decryptPayload(data, enc) ?: return
            // Pro 3 uses a static random address the IRK can't resolve, so a clean decrypt is the real proof.
            if (!DecryptedAdvert.looksValid(plain) && !ProximityCrypto.matchesIrk(address, irk)) return
            onDecrypted(plain, rssi)
            return
        }
        // Older AirPods: cleartext layout.
        ProximityAdvert.parse(data)?.let { onAdvert(it, rssi) }
    }

    private fun onDecrypted(plain: ByteArray, rssi: Int) {
        val now = now()
        val gap = now - lastMatchAt
        lastMatchAt = now
        lastRssi = rssi
        val d = DecryptedAdvert.parse(plain) ?: return
        lastDecrypted = d
        if (lastPlain?.contentEquals(plain) != true) {
            lastPlain = plain
            repository.log("Nearby decrypted: ${plain.toHex()} rssi=$rssi")
            repository.onNearbyBattery(d.budA, d.budB, d.case)
        }
        // AirPods start broadcasting when the lid opens; a fresh appearance after a quiet spell ≈ lid opened.
        if (gap > 20_000) maybePopupOnAppear()
    }

    private fun maybePopupOnAppear() {
        if (repository.state.value.link == Link.CONNECTED) return
        if (!isInteractive()) return
        val now = now()
        if (now - lastPopupAt < 15_000) return
        lastPopupAt = now
        showPopup(PopupReason.LID_OPENED)
    }

    fun onAdvert(a: ProximityAdvert, rssi: Int) {
        val settings = prefs.current
        if (settings.deviceAddress == null) return

        val known = settings.fingerprint
        if (known == null) {
            if (!shouldLearn(a, rssi)) return
            prefs.update { it.copy(fingerprint = a.fingerprint) }
            repository.log("Learned AirPods fingerprint ${a.fingerprint} (rssi $rssi)")
        } else if (a.fingerprint != known || rssi < MIN_RSSI) {
            return
        }

        lastAdvert = a
        lastRssi = rssi
        // Identical payloads repeat many times per second: ignore them.
        if (lastRaw?.contentEquals(a.raw) == true) return
        lastRaw = a.raw
        repository.onAdvert(a)
        onAdvertForService(a)
        maybePopup(a)
    }

    /** Learn only from a strong signal (phone right next to the case) or one matching our exact battery numbers. */
    private fun shouldLearn(a: ProximityAdvert, rssi: Int): Boolean {
        if (rssi >= -55) return true
        val b = repository.state.value.battery
        if (b.source != BatterySource.EXACT || rssi < -70) return false
        fun close(x: Int?, y: Int?) = x != null && y != null && abs(x - y) <= 10
        return close(a.left, b.left?.percent) && close(a.right, b.right?.percent)
    }

    private fun maybePopup(a: ProximityAdvert) {
        val opened = a.lidOpen && (!lastLidOpen || (lastLidCounter >= 0 && a.lidCounter != lastLidCounter))
        lastLidOpen = a.lidOpen
        lastLidCounter = a.lidCounter
        if (!opened || a.anyInEar) return
        val now = now()
        if (now - lastPopupAt < 15_000) return
        if (!isInteractive()) return
        lastPopupAt = now
        val reason = if (repository.state.value.link == Link.CONNECTED) PopupReason.CONNECTED else PopupReason.LID_OPENED
        showPopup(reason)
    }

    fun forgetFingerprint() {
        prefs.update { it.copy(fingerprint = null) }
        lastRaw = null
    }

    private companion object {
        const val MIN_RSSI = -85
    }
}
