package app.pods.state

import app.pods.aap.EarState
import app.pods.aap.NoiseMode
import app.pods.aap.PodsModel

/** Where a battery reading came from, so the UI never claims more precision than it has. */
enum class BatterySource { EXACT, NEARBY, CACHED }

data class Level(val percent: Int, val charging: Boolean)

data class Battery(
    val left: Level? = null,
    val right: Level? = null,
    val case: Level? = null,
    val source: BatterySource = BatterySource.CACHED,
    val updatedAt: Long = 0L,
) {
    val isEmpty get() = left == null && right == null && case == null
    /** Single headline number, iOS-style: the lower pod. */
    val headline: Int? get() = listOfNotNull(left?.percent, right?.percent).minOrNull() ?: case?.percent
}

enum class Link {
    /** No AirPods chosen yet. */
    NOT_SET_UP,
    /** Not connected and no recent adverts. */
    AWAY,
    /** Seen nearby (in case, or on another device) but not connected to this phone. */
    NEARBY,
    /** Opening the AAP channel / taking over. */
    CONNECTING,
    /** Audio connected to this phone. */
    CONNECTED,
}

/** Whether the AAP control channel works on this phone. */
enum class Capability { UNKNOWN, FULL, BLE_ONLY }

data class PodsState(
    val link: Link = Link.NOT_SET_UP,
    val capability: Capability = Capability.UNKNOWN,
    val aapReady: Boolean = false,
    val name: String = "AirPods",
    val model: PodsModel = PodsModel.UNKNOWN,
    val battery: Battery = Battery(),
    val primaryEar: EarState = EarState.UNKNOWN,
    val secondaryEar: EarState = EarState.UNKNOWN,
    val nearbyInEar: Boolean = false,
    val noiseMode: NoiseMode? = null,
    /** Last value the AirPods reported for each control command id. */
    val controls: Map<Int, Int> = emptyMap(),
    val firmware: String? = null,
) {
    val canControl get() = link == Link.CONNECTED && aapReady
    fun control(id: Int): Int? = controls[id]
}
