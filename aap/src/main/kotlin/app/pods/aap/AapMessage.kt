package app.pods.aap

enum class Component(val code: Int) {
    RIGHT(0x02), LEFT(0x04), CASE(0x08);
    companion object { fun of(code: Int) = entries.firstOrNull { it.code == code } }
}

enum class ChargeStatus { UNKNOWN, CHARGING, DISCHARGING, DISCONNECTED;
    companion object {
        fun of(code: Int) = when (code) {
            0x01 -> CHARGING
            0x02 -> DISCHARGING
            0x04 -> DISCONNECTED
            else -> UNKNOWN
        }
    }
}

data class BatteryLevel(val component: Component, val percent: Int, val status: ChargeStatus) {
    val available: Boolean get() = status != ChargeStatus.DISCONNECTED && percent in 0..100
    val charging: Boolean get() = status == ChargeStatus.CHARGING
}

enum class EarState { IN_EAR, OUT_OF_EAR, IN_CASE, UNKNOWN;
    companion object {
        fun of(code: Int) = when (code) {
            0x00 -> IN_EAR
            0x01 -> OUT_OF_EAR
            0x02 -> IN_CASE
            else -> UNKNOWN
        }
    }
}

/** Conversational awareness speech events: AirPods ask the host to duck media while the user talks. */
enum class SpeechLevel { STARTED_SPEAKING, STILL_SPEAKING, STOPPED_SPEAKING, NORMAL, UNKNOWN;
    companion object {
        fun of(code: Int) = when (code) {
            0x01 -> STARTED_SPEAKING
            0x02 -> STILL_SPEAKING
            0x03 -> STOPPED_SPEAKING
            in 0x04..0x09 -> NORMAL
            else -> UNKNOWN
        }
    }
}

sealed interface AapMessage {
    data class Battery(val levels: List<BatteryLevel>) : AapMessage {
        operator fun get(c: Component) = levels.firstOrNull { it.component == c }
    }
    data class EarDetection(val primary: EarState, val secondary: EarState) : AapMessage {
        val bothInEar get() = primary == EarState.IN_EAR && secondary == EarState.IN_EAR
        val anyInEar get() = primary == EarState.IN_EAR || secondary == EarState.IN_EAR
    }
    data class Control(val id: Int, val data: IntArray) : AapMessage {
        val command: ControlCommand? get() = ControlCommand.of(id)
        val value: Int get() = data.firstOrNull() ?: 0
        override fun equals(other: Any?) = other is Control && other.id == id && other.data.contentEquals(data)
        override fun hashCode() = 31 * id + data.contentHashCode()
    }
    data class Conversation(val level: SpeechLevel) : AapMessage
    data class Metadata(val strings: List<String>) : AapMessage {
        val modelNumber: String? get() = strings.firstOrNull { it.matches(Regex("A\\d{4}")) }
        /** The user-visible name is the first string before the model number. */
        val name: String? get() = modelNumber?.let { m -> strings.getOrNull(strings.indexOf(m) - 1) }
    }
    /** Keys by type (0x01 IRK, 0x04 ENC). */
    class ProximityKeys(val keys: Map<Int, ByteArray>) : AapMessage {
        override fun toString() = "ProximityKeys(${keys.keys.joinToString()})"
    }
    data object HandshakeAck : AapMessage
    class Unknown(val raw: ByteArray) : AapMessage {
        override fun toString() = "Unknown(${raw.toHex()})"
    }
}

fun ByteArray.toHex(): String = joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }
