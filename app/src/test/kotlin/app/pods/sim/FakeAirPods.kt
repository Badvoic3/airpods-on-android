package app.pods.sim

import app.pods.aap.AapParser
import app.pods.aap.toHex
import app.pods.data.AppSettings
import app.pods.presence.NearbyBatteryTracker
import app.pods.service.AapSession
import app.pods.service.PopupReason
import app.pods.state.Link
import app.pods.state.PodsRepository

/**
 * Simulated AirPods Pro 3 on the far end of the AAP link. Reacts to what the phone sends the way the real
 * firmware was observed to (echoes settings, answers key requests, only streams events after the phone asks
 * for notifications and owns the connection), and lets a test act like a person wearing them.
 */
class FakeAirPods(
    val irk: ByteArray = ByteArray(16) { (0x10 + it).toByte() },
    val enc: ByteArray = ByteArray(16) { (0x40 + it).toByte() },
) {
    companion object {
        const val IN_EAR = 0x00
        const val OUT = 0x01
        const val IN_CASE = 0x02
        const val RIGHT = 0x02
        const val LEFT = 0x04
        const val CASE = 0x08
    }

    var left = 80; var right = 78; var case = 100
    var leftCharging = false; var rightCharging = false; var caseCharging = false
    var leftEar = IN_CASE; var rightEar = IN_CASE
    var mode = 0x02
    var cycleMask = 0x0E
    var conversationAwareness = true
    var ownsConnection = false
    var notificationsOn = false

    /** Everything the phone sent, as hex, in order. */
    val received = mutableListOf<String>()
    private val outbox = ArrayDeque<ByteArray>()
    var deliver: (ByteArray) -> Unit = {}

    // ---- Protocol side ----

    fun fromPhone(p: ByteArray) {
        received += p.toHex()
        val u = IntArray(p.size) { p[it].toInt() and 0xFF }
        if (u.size >= 2 && u[0] == 0x00 && u[1] == 0x00) { outbox += Incoming.handshakeAck; return }
        if (u.size < 7 || u[0] != 0x04) return
        when (u[4]) {
            0x0F -> { notificationsOn = true; if (ownsConnection) sendState() }
            0x09 -> when (u[6]) {
                0x06 -> { ownsConnection = u[7] == 0x01; if (ownsConnection && notificationsOn) sendState() }
                0x0D -> { mode = u[7]; outbox += Incoming.control(0x0D, mode) }
                0x1A -> { cycleMask = u[7]; outbox += Incoming.control(0x1A, cycleMask) }
                0x28 -> { conversationAwareness = u[7] == 0x01; outbox += Incoming.control(0x28, u[7]) }
                else -> outbox += Incoming.control(u[6], u[7])
            }
            0x30 -> outbox += Incoming.proximityKey(u[6], if (u[6] == 0x01) irk else enc)
        }
    }

    /** Delivers everything queued, including replies to what the phone sends meanwhile. */
    fun pump() { while (outbox.isNotEmpty()) deliver(outbox.removeFirst()) }

    private fun streaming() = ownsConnection && notificationsOn
    private fun emit(p: ByteArray) { if (streaming()) outbox += p; pump() }

    private fun sendState() {
        outbox += batteryPacket()
        outbox += Incoming.ear(leftEar, rightEar)
        outbox += Incoming.control(0x0D, mode)
    }

    fun batteryPacket(): ByteArray {
        fun st(inCase: Boolean, chg: Boolean) = if (chg) Incoming.CHARGING else Incoming.DISCHARGING
        val caseStatus = if (leftEar == IN_CASE || rightEar == IN_CASE) (if (caseCharging) Incoming.CHARGING else Incoming.DISCHARGING) else Incoming.DISCONNECTED
        return Incoming.battery(
            RIGHT to (right to st(rightEar == IN_CASE, rightCharging)),
            LEFT to (left to st(leftEar == IN_CASE, leftCharging)),
            CASE to (case to caseStatus),
        )
    }

    // ---- Person side ----

    fun takeOutOfCase() { leftEar = OUT; rightEar = OUT; leftCharging = false; rightCharging = false; emit(Incoming.ear(leftEar, rightEar)); emit(batteryPacket()) }
    fun putIn(leftBud: Boolean = true, rightBud: Boolean = true) {
        if (leftBud) leftEar = IN_EAR
        if (rightBud) rightEar = IN_EAR
        emit(Incoming.ear(leftEar, rightEar))
    }
    fun takeOut(leftBud: Boolean = false, rightBud: Boolean = false) {
        if (leftBud) leftEar = OUT
        if (rightBud) rightEar = OUT
        emit(Incoming.ear(leftEar, rightEar))
    }
    fun putBackInCase(leftBud: Boolean = true, rightBud: Boolean = true) {
        if (leftBud) { leftEar = IN_CASE; leftCharging = true }
        if (rightBud) { rightEar = IN_CASE; rightCharging = true }
        emit(Incoming.ear(leftEar, rightEar)); emit(batteryPacket())
    }
    fun drain(by: Int) { left -= by; right -= by; emit(batteryPacket()) }

    /** Press and hold the stem: next mode in the press-and-hold set, as the firmware does. No 0x4B is sent. */
    fun pressAndHoldStem() {
        val order = listOf(0x01, 0x03, 0x04, 0x02).filter { cycleMask and bit(it) != 0 }
        mode = order[(order.indexOf(mode) + 1).mod(order.size)]
        emit(Incoming.control(0x0D, mode))
    }
    private fun bit(m: Int) = when (m) { 0x01 -> 1; 0x02 -> 2; 0x03 -> 4; else -> 8 }

    private var modeBeforeTalking = mode
    /** Pro 3 behaviour seen on device: 4B "normal" level, switch to Transparency, 4B again. */
    fun startTalking() {
        if (!conversationAwareness) return
        modeBeforeTalking = mode
        emit(Incoming.conversation(0x08)); mode = 0x03; emit(Incoming.control(0x0D, mode)); emit(Incoming.conversation(0x09))
    }
    fun stopTalking() {
        if (!conversationAwareness) return
        emit(Incoming.conversation(0x08)); mode = modeBeforeTalking; emit(Incoming.control(0x0D, mode)); emit(Incoming.conversation(0x09))
    }
    /** Pro 2-style speech levels, for firmware that sends them. */
    fun speechLevel(level: Int) = emit(Incoming.conversation(level))

    /** What the AirPods broadcast over BLE right now (encrypted, so only the key holder can read it). */
    fun advert(): ByteArray {
        fun v(p: Int, chg: Boolean) = if (chg) charging(p) else p
        val status = if (leftEar == IN_EAR || rightEar == IN_EAR) 0x0B else 0x04
        return encryptedAdvert(enc, v(left, leftCharging), v(right, rightCharging), v(case, caseCharging), status)
    }
}

/**
 * The app's real logic (repository, session, nearby tracker) wired to fakes: a phone with a media player,
 * a clock, and a pair of [FakeAirPods]. Mirrors what PodsService and PodsApp do on a device.
 */
class Phone(settings: AppSettings? = null) {
    val clock = FakeClock()
    val store = if (settings != null) MemoryStore(settings) else MemoryStore()
    val repo = PodsRepository(store, now = clock.fn, logcat = {})
    val player = FakePlayer()
    val popups = mutableListOf<PopupReason>()
    var screenOn = true
    val pods = FakeAirPods()
    var session: AapSession? = null; private set
    val nearby = NearbyBatteryTracker(
        store, repo, onAdvertForService = {},
        showPopup = { popups += it }, isInteractive = { screenOn }, now = clock.fn,
    )
    val log get() = repo.log.value

    /** Android reports the AirPods' audio as connected to this phone; the service opens AAP. */
    fun audioConnects() {
        repo.setLink(Link.CONNECTED)
        openAap(audioConnected = true)
    }

    /** User taps Connect while the AirPods are on another device. */
    fun tapConnect() {
        repo.setLink(Link.CONNECTING)
        openAap(audioConnected = false)
        // The service claims ownership, then Android brings audio over.
        pods.fromPhone(app.pods.aap.AapPackets.control(app.pods.aap.ControlCommand.OWNS_CONNECTION, 0x01))
        pods.fromPhone(app.pods.aap.AapPackets.REQUEST_NOTIFICATIONS)
        repo.setLink(Link.CONNECTED)
        pods.pump()
    }

    private fun openAap(audioConnected: Boolean) {
        val s = AapSession(repo, store, player, send = pods::fromPhone, showPopup = { popups += it }, now = clock.fn)
        session = s
        pods.deliver = { s.handle(AapParser.parse(it)) }
        pods.fromPhone(app.pods.aap.AapPackets.HANDSHAKE)
        pods.fromPhone(app.pods.aap.AapPackets.SET_FEATURE_FLAGS)
        pods.fromPhone(app.pods.aap.AapPackets.REQUEST_NOTIFICATIONS)
        repo.setCapability(app.pods.state.Capability.FULL)
        repo.setAapReady(true)
        s.onOpened(audioConnected)
        pods.pump()
    }

    /** Another device takes the AirPods / they go out of range. */
    fun audioDisconnects() {
        session?.onClosed()
        session = null
        pods.ownsConnection = false
        repo.setLink(Link.NEARBY)
        repo.persistSnapshot()
    }

    /** The phone's BLE scan picks up one advert. */
    fun hearsAdvert(rssi: Int = -50, address: String = "C0:11:22:33:44:55") = nearby.onRaw(pods.advert(), address, rssi)

    fun userSetsMode(code: Int) {
        repo.optimisticControl(app.pods.aap.ControlCommand.LISTENING_MODE, code)
        pods.fromPhone(app.pods.aap.AapPackets.control(app.pods.aap.ControlCommand.LISTENING_MODE, code))
        pods.pump()
    }
}
