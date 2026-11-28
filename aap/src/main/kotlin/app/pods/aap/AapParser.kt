package app.pods.aap

/** Decodes one incoming AAP packet (one L2CAP SDU). Never throws: malformed input becomes [AapMessage.Unknown]. */
object AapParser {

    fun parse(packet: ByteArray): AapMessage {
        val p = packet.toUnsigned()
        if (p.size >= 2 && p[0] == 0x01 && p[1] == 0x00) return AapMessage.HandshakeAck
        if (p.size < 6 || p[0] != 0x04 || p[1] != 0x00 || p[2] != 0x04 || p[3] != 0x00) {
            return AapMessage.Unknown(packet)
        }
        return runCatching {
            when (p[4]) {
                Opcode.BATTERY -> battery(p)
                Opcode.EAR_DETECTION -> ear(p)
                Opcode.CONTROL -> control(p)
                Opcode.CONVERSATION -> conversation(p)
                Opcode.METADATA -> metadata(p)
                Opcode.PROXIMITY_KEYS -> proximityKeys(p)
                else -> null
            }
        }.getOrNull() ?: AapMessage.Unknown(packet)
    }

    /** `04 00 04 00 04 00 [count] ([component] 01 [level] [status] 01) × count` */
    private fun battery(p: IntArray): AapMessage.Battery? {
        val count = p.getOrNull(6) ?: return null
        val levels = (0 until count).mapNotNull { i ->
            val o = 7 + i * 5
            if (o + 3 >= p.size) return@mapNotNull null
            val component = Component.of(p[o]) ?: return@mapNotNull null
            BatteryLevel(component, p[o + 2], ChargeStatus.of(p[o + 3]))
        }
        return if (levels.isEmpty()) null else AapMessage.Battery(levels)
    }

    /** `04 00 04 00 06 00 [primary] [secondary]` */
    private fun ear(p: IntArray): AapMessage.EarDetection? {
        if (p.size < 8) return null
        return AapMessage.EarDetection(EarState.of(p[6]), EarState.of(p[7]))
    }

    /** `04 00 04 00 09 00 [id] [d1..d4]` */
    private fun control(p: IntArray): AapMessage.Control? {
        if (p.size < 8) return null
        return AapMessage.Control(p[6], p.copyOfRange(7, minOf(p.size, 11)))
    }

    /** `04 00 04 00 4B 00 02 00 01 [level]` */
    private fun conversation(p: IntArray): AapMessage.Conversation? {
        val level = p.getOrNull(9) ?: return null
        return AapMessage.Conversation(SpeechLevel.of(level))
    }

    /** Metadata carries NUL-separated UTF-8 strings (name, model number, manufacturer, serials, versions). */
    private fun metadata(p: IntArray): AapMessage.Metadata {
        val bytes = ByteArray(p.size - 6) { p[it + 6].toByte() }
        val out = mutableListOf<String>()
        var start = 0
        for (i in 0..bytes.size) {
            if (i == bytes.size || bytes[i].toInt() == 0) {
                if (i > start) {
                    val s = String(bytes, start, i - start, Charsets.UTF_8).trimStart { it.code < 0x20 || it == '\uFFFD' }
                    if (s.length >= 2 && s.none { it.code < 0x20 || it == '\uFFFD' }) out += s
                }
                start = i + 1
            }
        }
        return AapMessage.Metadata(out)
    }

    /** `04 00 04 00 31 00 [count] ([type] ?? [len] ?? [key…]) × count` */
    private fun proximityKeys(p: IntArray): AapMessage.ProximityKeys? {
        val count = p.getOrNull(6) ?: return null
        val keys = mutableMapOf<Int, ByteArray>()
        var o = 7
        repeat(count) {
            if (o + 3 >= p.size) return@repeat
            val type = p[o]
            val len = p[o + 2]
            if (o + 4 + len > p.size) return@repeat
            keys[type] = ByteArray(len) { p[o + 4 + it].toByte() }
            o += 4 + len
        }
        return if (keys.isEmpty()) null else AapMessage.ProximityKeys(keys)
    }

    private fun ByteArray.toUnsigned() = IntArray(size) { this[it].toInt() and 0xFF }
}
