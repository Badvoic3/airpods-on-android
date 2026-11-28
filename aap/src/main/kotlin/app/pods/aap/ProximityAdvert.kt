package app.pods.aap

/** Apple BLE manufacturer ID. */
const val APPLE_COMPANY_ID = 0x004C

/**
 * Apple "Proximity Pairing" BLE advertisement (manufacturer data type 0x07), broadcast by AirPods
 * whether or not they're connected to this phone. Gives battery in 10% steps, charging, in-ear and lid state.
 *
 * Layout (index 0 = the 0x07 byte right after the company ID), following OpenPods' field-tested offsets:
 *  0  0x07 type        1  0x19 length       2  0x01 paired-mode prefix
 *  3-4 model (big-endian, e.g. 0x1420 AirPods Pro 2)
 *  5  status: high nibble bit 0x2 = left is primary (else values are flipped);
 *             low nibble = in-ear bits (0x2 primary-side pod, 0x8 other pod)
 *  6  battery: low nibble = primary pod, high nibble = secondary pod (0..10 => x10%, 15 => unknown)
 *  7  high nibble = charging flags (0x1 primary, 0x2 secondary, 0x4 case), low nibble = case battery
 *  8  lid: bit 0x08 set = lid closed on most firmware; low 3 bits = open/close counter
 *  9  colour
 */
data class ProximityAdvert(
    val model: PodsModel,
    val modelCode: Int,
    val left: Int?,          // percent, null when unknown
    val right: Int?,
    val case: Int?,
    val leftCharging: Boolean,
    val rightCharging: Boolean,
    val caseCharging: Boolean,
    val leftInEar: Boolean,
    val rightInEar: Boolean,
    val lidOpen: Boolean,
    val lidCounter: Int,
    val color: Int,
    val raw: ByteArray,
) {
    val anyInEar get() = leftInEar || rightInEar

    /** Coarse fingerprint used to recognise the user's own AirPods among nearby ones. */
    val fingerprint: String get() = "%04X:%02X".format(modelCode, color)

    override fun equals(other: Any?) = other is ProximityAdvert && other.raw.contentEquals(raw)
    override fun hashCode() = raw.contentHashCode()

    companion object {
        /** [data] = manufacturer-specific data for company 0x004C (without the 2-byte company ID). */
        fun parse(data: ByteArray?): ProximityAdvert? {
            if (data == null || data.size < 10) return null
            val b = IntArray(data.size) { data[it].toInt() and 0xFF }
            if (b[0] != 0x07 || b[1] < 0x09 || b[2] != 0x01) return null

            val modelCode = (b[3] shl 8) or b[4]
            val leftPrimary = (b[5] shr 4) and 0x02 != 0
            val flipped = !leftPrimary

            val primaryBattery = b[6] and 0x0F
            val secondaryBattery = (b[6] shr 4) and 0x0F
            val charge = (b[7] shr 4) and 0x0F
            val caseBattery = b[7] and 0x0F
            val inEar = b[5] and 0x0F

            val leftRaw = if (flipped) secondaryBattery else primaryBattery
            val rightRaw = if (flipped) primaryBattery else secondaryBattery

            return ProximityAdvert(
                model = PodsModel.of(modelCode),
                modelCode = modelCode,
                left = nibblePercent(leftRaw),
                right = nibblePercent(rightRaw),
                case = nibblePercent(caseBattery),
                leftCharging = charge and (if (flipped) 0x02 else 0x01) != 0,
                rightCharging = charge and (if (flipped) 0x01 else 0x02) != 0,
                caseCharging = charge and 0x04 != 0,
                leftInEar = inEar and (if (flipped) 0x08 else 0x02) != 0,
                rightInEar = inEar and (if (flipped) 0x02 else 0x08) != 0,
                lidOpen = b[8] and 0x08 == 0,
                lidCounter = b[8] and 0x07,
                color = b[9],
                raw = data.copyOf(),
            )
        }

        private fun nibblePercent(n: Int): Int? = if (n in 0..10) n * 10 else null
    }
}

enum class PodsModel(val code: Int, val displayName: String, val hasAnc: Boolean, val hasAdaptive: Boolean) {
    AIRPODS_1(0x0220, "AirPods", false, false),
    AIRPODS_2(0x0F20, "AirPods (2nd gen)", false, false),
    AIRPODS_3(0x1320, "AirPods (3rd gen)", false, false),
    AIRPODS_4(0x1920, "AirPods 4", false, false),
    AIRPODS_4_ANC(0x1B20, "AirPods 4", true, true),
    AIRPODS_PRO(0x0E20, "AirPods Pro", true, false),
    AIRPODS_PRO_2(0x1420, "AirPods Pro 2", true, true),
    AIRPODS_PRO_2_USBC(0x2420, "AirPods Pro 2", true, true),
    AIRPODS_PRO_3(0x2720, "AirPods Pro 3", true, true),
    AIRPODS_MAX(0x0A20, "AirPods Max", true, false),
    UNKNOWN(-1, "AirPods", true, true);

    val isHeadphones get() = this == AIRPODS_MAX

    companion object {
        fun of(code: Int) = entries.firstOrNull { it.code == code } ?: UNKNOWN

        /** Apple model numbers (A####) reported over AAP metadata. */
        fun ofModelNumber(n: String?): PodsModel = when (n) {
            "A3063", "A3064", "A3065" -> AIRPODS_PRO_3
            "A3047", "A3048", "A3049" -> AIRPODS_PRO_2_USBC
            "A2698", "A2699", "A2931" -> AIRPODS_PRO_2
            else -> UNKNOWN
        }
    }
}
