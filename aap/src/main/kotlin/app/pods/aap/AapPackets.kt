package app.pods.aap

/**
 * Outgoing AAP (Apple Accessory Protocol) packets.
 *
 * AAP runs over a classic Bluetooth L2CAP channel (PSM 0x1001). Every L2CAP SDU is one packet.
 * Byte layouts follow the community reverse-engineering documented by the LibrePods project;
 * this file is an independent implementation of those published facts.
 */
object AapPackets {
    const val PSM = 0x1001

    /** Service UUID AirPods expose over SDP for AAP. Also used to recognise bonded AirPods. */
    const val SERVICE_UUID = "74ec2172-0bad-4d01-8f77-997b2be0722a"

    /** Must be sent first; AirPods ignore everything else until they receive it. */
    val HANDSHAKE = bytes(0x00, 0x00, 0x04, 0x00, 0x01, 0x00, 0x02, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00)

    /**
     * Enables conversational awareness while audio plays, plus adaptive features. D7 is what LibrePods ships
     * (FF, from an old Mac capture, left the AirPods only reporting "normal volume" during speech).
     */
    val SET_FEATURE_FLAGS = bytes(0x04, 0x00, 0x04, 0x00, 0x4D, 0x00, 0xD7, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00)

    /** Subscribes to battery, ear detection, control and metadata notifications. */
    val REQUEST_NOTIFICATIONS = bytes(0x04, 0x00, 0x04, 0x00, 0x0F, 0x00, 0xFF, 0xFF, 0xFF, 0xFF)

    internal val HEADER = bytes(0x04, 0x00, 0x04, 0x00)

    /** `04 00 04 00 09 00 [id] [d1] [d2] [d3] [d4]` */
    fun control(command: Int, vararg data: Int): ByteArray {
        require(data.size <= 4) { "control payload is at most 4 bytes" }
        val payload = IntArray(4) { i -> data.getOrElse(i) { 0 } }
        return HEADER + bytes(Opcode.CONTROL, 0x00, command) + bytes(*payload)
    }

    fun control(command: ControlCommand, vararg data: Int): ByteArray = control(command.id, *data)

    fun setNoiseMode(mode: NoiseMode): ByteArray = control(ControlCommand.LISTENING_MODE, mode.code)

    fun setBool(command: ControlCommand, on: Boolean): ByteArray =
        control(command, if (on) ControlCommand.ON else ControlCommand.OFF)

    /** `04 00 04 00 1A 00 01 [len] 00 [utf-8 name]` — AirPods need re-pairing to show the new name everywhere. */
    fun rename(name: String): ByteArray {
        val utf8 = name.trim().toByteArray(Charsets.UTF_8)
        require(utf8.isNotEmpty() && utf8.size <= 32) { "name must be 1..32 bytes" }
        return HEADER + bytes(Opcode.RENAME, 0x00, 0x01, utf8.size, 0x00) + utf8
    }

    /** `04 00 04 00 30 00 [type] 00` — type 0x01 = IRK, 0x04 = ENC key. Answered with opcode 0x31. */
    fun requestProximityKey(type: Int): ByteArray = HEADER + bytes(Opcode.PROXIMITY_KEYS_REQUEST, 0x00, type, 0x00)

    const val KEY_IRK = 0x01
    const val KEY_ENC = 0x04

    internal fun bytes(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }
}

object Opcode {
    const val BATTERY = 0x04
    const val EAR_DETECTION = 0x06
    const val CONTROL = 0x09
    const val NOTIFICATION_REQUEST = 0x0F
    const val RENAME = 0x1A
    const val METADATA = 0x1D
    const val CONVERSATION = 0x4B
    const val FEATURE_FLAGS = 0x4D
    const val PROXIMITY_KEYS_REQUEST = 0x30
    const val PROXIMITY_KEYS = 0x31
}
