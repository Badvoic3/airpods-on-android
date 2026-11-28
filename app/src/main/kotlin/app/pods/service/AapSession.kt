package app.pods.service

import app.pods.aap.AapMessage
import app.pods.aap.AapPackets
import app.pods.aap.ControlCommand
import app.pods.aap.EarState
import app.pods.aap.NoiseMode
import app.pods.aap.ProximityAdvert
import app.pods.data.SettingsStore
import app.pods.media.ConversationDucker
import app.pods.media.EarDetectionController
import app.pods.media.Player
import app.pods.state.Link
import app.pods.state.PodsRepository

/**
 * What happens on an open AAP link, independent of Android: which packets to send when it opens and how each
 * message from the AirPods is acted on. [PodsService] owns the socket and lifecycle; this owns the behaviour,
 * so it can be exercised end to end in JVM tests with a fake AirPods.
 */
class AapSession(
    private val repo: PodsRepository,
    private val store: SettingsStore,
    player: Player,
    private val send: (ByteArray) -> Unit,
    private val showPopup: (PopupReason) -> Unit,
    now: () -> Long,
) {
    val ear = EarDetectionController(
        player, { store.current.earDetection }, { store.current.resumeOnInsert }, now = now, log = repo::log,
    )
    val ducker = ConversationDucker(player, { store.current.conversationDucking }, log = repo::log, now = now)
    private var shownPopup = false

    /**
     * The AirPods only stream battery and ear-detection events to the device that owns the connection.
     * When an Apple device was used last, it still owns it until we claim it.
     */
    fun onOpened(audioConnected: Boolean) {
        if (audioConnected) {
            send(AapPackets.control(ControlCommand.OWNS_CONNECTION, 0x01))
            send(AapPackets.REQUEST_NOTIFICATIONS)
        }
        if (store.irk == null || store.encKey == null) {
            send(AapPackets.requestProximityKey(AapPackets.KEY_IRK))
            send(AapPackets.requestProximityKey(AapPackets.KEY_ENC))
        }
        send(AapPackets.control(ControlCommand.LISTENING_MODE_CONFIGS, NoiseMode.maskOf(store.current.cycleModes)))
    }

    fun handle(msg: AapMessage) {
        repo.onAap(msg)
        when (msg) {
            is AapMessage.EarDetection -> ear.onEarState(msg.primary, msg.secondary)
            is AapMessage.Conversation -> ducker.onSpeech(msg.level)
            is AapMessage.Control -> if (msg.command == ControlCommand.LISTENING_MODE) ducker.onModeChange(msg.value)
            is AapMessage.ProximityKeys -> {
                msg.keys[AapPackets.KEY_IRK]?.let { store.irk = it }
                msg.keys[AapPackets.KEY_ENC]?.let { store.encKey = it }
                repo.log("Proximity keys stored: ${msg.keys.keys.joinToString { "%02X".format(it) }}")
            }
            is AapMessage.Battery -> if (!shownPopup && repo.state.value.link == Link.CONNECTED) {
                shownPopup = true
                showPopup(PopupReason.CONNECTED)
            }
            else -> Unit
        }
    }

    /** Link closed: give the user their volume back and forget a pending resume. */
    fun onClosed() {
        ducker.restore()
        ear.reset()
    }

    /** BLE-only fallback for phones without L2CAP: ear detection from adverts while audio is connected. */
    fun onAdvertWithoutAap(a: ProximityAdvert) {
        if (repo.state.value.link != Link.CONNECTED) return
        fun s(inEar: Boolean) = if (inEar) EarState.IN_EAR else EarState.OUT_OF_EAR
        ear.onEarState(s(a.leftInEar), s(a.rightInEar))
    }
}
