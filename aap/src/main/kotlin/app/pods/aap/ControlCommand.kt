package app.pods.aap

/** AAP control command identifiers (`04 00 04 00 09 00 [id] …`). */
enum class ControlCommand(val id: Int) {
    MIC_MODE(0x01),
    OWNS_CONNECTION(0x06),
    EAR_DETECTION(0x0A),
    LISTENING_MODE(0x0D),
    DOUBLE_CLICK_INTERVAL(0x17),
    CLICK_HOLD_INTERVAL(0x18),
    LISTENING_MODE_CONFIGS(0x1A),
    ONE_BUD_ANC(0x1B),
    CHIME_VOLUME(0x1F),
    VOLUME_SWIPE_INTERVAL(0x23),
    VOLUME_SWIPE(0x25),
    ADAPTIVE_VOLUME(0x26),
    CONVERSATION_DETECT(0x28),
    ADAPTIVE_STRENGTH(0x2E),
    IN_CASE_TONE(0x31),
    ALLOW_OFF_MODE(0x34),
    SLEEP_DETECTION(0x35);

    companion object {
        /** Apple's boolean convention for most toggles. */
        const val ON = 0x01
        const val OFF = 0x02

        private val byId = entries.associateBy { it.id }
        fun of(id: Int): ControlCommand? = byId[id]
    }
}

enum class NoiseMode(val code: Int, val label: String) {
    OFF(0x01, "Off"),
    NOISE_CANCELLATION(0x02, "Noise Cancellation"),
    TRANSPARENCY(0x03, "Transparency"),
    ADAPTIVE(0x04, "Adaptive");

    /** Bit used by [ControlCommand.LISTENING_MODE_CONFIGS] (modes press-and-hold cycles through). */
    val cycleBit: Int get() = when (this) {
        OFF -> 0x01
        NOISE_CANCELLATION -> 0x02
        TRANSPARENCY -> 0x04
        ADAPTIVE -> 0x08
    }

    companion object {
        fun of(code: Int): NoiseMode? = entries.firstOrNull { it.code == code }
        fun cycleFromMask(mask: Int): Set<NoiseMode> = entries.filter { mask and it.cycleBit != 0 }.toSet()
        fun maskOf(modes: Set<NoiseMode>): Int = modes.fold(0) { acc, m -> acc or m.cycleBit }
    }
}

/** Shared three-step option used by press speed, press-and-hold duration and volume swipe interval. */
enum class Step(val code: Int) { DEFAULT(0x00), SLOWER(0x01), SLOWEST(0x02);
    companion object { fun of(code: Int) = entries.firstOrNull { it.code == code } ?: DEFAULT }
}

enum class MicMode(val code: Int, val label: String) {
    AUTOMATIC(0x00, "Automatic"), ALWAYS_RIGHT(0x01, "Always Right"), ALWAYS_LEFT(0x02, "Always Left");
    companion object { fun of(code: Int) = entries.firstOrNull { it.code == code } ?: AUTOMATIC }
}
