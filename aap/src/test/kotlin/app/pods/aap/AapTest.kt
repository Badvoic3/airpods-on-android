package app.pods.aap

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AapTest {

    private fun hex(s: String) = s.split(" ").filter { it.isNotBlank() }.map { it.toInt(16).toByte() }.toByteArray()

    @Test fun handshakeMatchesDocumentedBytes() {
        assertArrayEquals(hex("00 00 04 00 01 00 02 00 00 00 00 00 00 00 00 00"), AapPackets.HANDSHAKE)
    }

    @Test fun noiseModeCommand() {
        assertArrayEquals(hex("04 00 04 00 09 00 0D 02 00 00 00"), AapPackets.setNoiseMode(NoiseMode.NOISE_CANCELLATION))
        assertArrayEquals(hex("04 00 04 00 09 00 0D 04 00 00 00"), AapPackets.setNoiseMode(NoiseMode.ADAPTIVE))
    }

    @Test fun boolCommandUsesAppleConvention() {
        assertArrayEquals(hex("04 00 04 00 09 00 28 01 00 00 00"), AapPackets.setBool(ControlCommand.CONVERSATION_DETECT, true))
        assertArrayEquals(hex("04 00 04 00 09 00 28 02 00 00 00"), AapPackets.setBool(ControlCommand.CONVERSATION_DETECT, false))
    }

    @Test fun renamePacket() {
        assertArrayEquals(hex("04 00 04 00 1A 00 01 03 00 41 42 43"), AapPackets.rename("ABC"))
    }

    @Test fun parsesBattery() {
        val msg = AapParser.parse(hex("04 00 04 00 04 00 03 02 01 64 02 01 04 01 5A 01 01 08 01 2D 02 01"))
        msg as AapMessage.Battery
        assertEquals(100, msg[Component.RIGHT]!!.percent)
        assertEquals(90, msg[Component.LEFT]!!.percent)
        assertTrue(msg[Component.LEFT]!!.charging)
        assertEquals(45, msg[Component.CASE]!!.percent)
        assertEquals(ChargeStatus.DISCHARGING, msg[Component.CASE]!!.status)
    }

    @Test fun parsesDisconnectedCase() {
        val msg = AapParser.parse(hex("04 00 04 00 04 00 01 08 01 00 04 01")) as AapMessage.Battery
        assertFalse(msg[Component.CASE]!!.available)
    }

    @Test fun parsesEarDetection() {
        val msg = AapParser.parse(hex("04 00 04 00 06 00 00 01")) as AapMessage.EarDetection
        assertEquals(EarState.IN_EAR, msg.primary)
        assertEquals(EarState.OUT_OF_EAR, msg.secondary)
        assertTrue(msg.anyInEar)
        assertFalse(msg.bothInEar)
    }

    @Test fun parsesControlEcho() {
        val msg = AapParser.parse(hex("04 00 04 00 09 00 0D 03 00 00 00")) as AapMessage.Control
        assertEquals(ControlCommand.LISTENING_MODE, msg.command)
        assertEquals(NoiseMode.TRANSPARENCY, NoiseMode.of(msg.value))
    }

    @Test fun parsesConversation() {
        val msg = AapParser.parse(hex("04 00 04 00 4B 00 02 00 01 01")) as AapMessage.Conversation
        assertEquals(SpeechLevel.STARTED_SPEAKING, msg.level)
    }

    @Test fun garbageIsUnknownNotCrash() {
        assertTrue(AapParser.parse(hex("FF")) is AapMessage.Unknown)
        assertTrue(AapParser.parse(hex("04 00 04 00 04 00 05 02")) is AapMessage.Unknown)
        assertTrue(AapParser.parse(ByteArray(0)) is AapMessage.Unknown)
    }

    @Test fun parsesMetadataFromRealPro3() {
        // Captured from AirPods Pro 3 (A3064); "Bad’s" contains a UTF-8 apostrophe.
        val m = AapParser.parse(hex("04 00 04 00 1D 00 02 EF 00 04 00 42 61 64 E2 80 99 73 20 41 69 72 50 6F 64 73 20 50 72 6F 00 41 33 30 36 34 00 41 70 70 6C 65 20 49 6E 63 2E 00")) as AapMessage.Metadata
        assertEquals("A3064", m.modelNumber)
        assertEquals("Bad\u2019s AirPods Pro", m.name)
        assertEquals(PodsModel.AIRPODS_PRO_3, PodsModel.ofModelNumber(m.modelNumber))
    }

    @Test fun proximityKeyRequestAndResponse() {
        assertArrayEquals(hex("04 00 04 00 30 00 01 00"), AapPackets.requestProximityKey(AapPackets.KEY_IRK))
        val key = (1..16).joinToString(" ") { "%02X".format(it) }
        val msg = AapParser.parse(hex("04 00 04 00 31 00 01 04 00 10 00 $key")) as AapMessage.ProximityKeys
        assertEquals(16, msg.keys[AapPackets.KEY_ENC]!!.size)
        assertEquals(16, msg.keys[AapPackets.KEY_ENC]!![15].toInt())
    }

    @Test fun ahMatchesBluetoothSpecVector() {
        // Bluetooth Core spec, sample data for ah: IRK ec0234a357c8ad05341010a60a397d9b, prand 708194 → 0dfbaa
        val irk = hex("EC 02 34 A3 57 C8 AD 05 34 10 10 A6 0A 39 7D 9B")
        assertArrayEquals(hex("0D FB AA"), ProximityCrypto.ah(irk, hex("70 81 94")))
        assertTrue(ProximityCrypto.matchesIrk("70:81:94:0D:FB:AA", irk))
        assertTrue(ProximityCrypto.matchesIrk("70:81:94:0D:FB:AA", irk.reversedArray()))
        assertFalse(ProximityCrypto.matchesIrk("70:81:94:0D:FB:AB", irk))
    }

    @Test fun decryptsAndParsesBattery() {
        val key = ByteArray(16) { it.toByte() }
        // Shape captured from AirPods Pro 3; buds at [4], [5]: A 64%, B 61% charging, case 100%.
        val plain = hex("29 20 09 64 40 BD 5B 02 00 00 00 00 98 3C 00 00")
        val c = javax.crypto.Cipher.getInstance("AES/ECB/NoPadding").apply { init(javax.crypto.Cipher.ENCRYPT_MODE, javax.crypto.spec.SecretKeySpec(key, "AES")) }
        val advert = hex("07 11 06") + c.doFinal(plain)
        val d = DecryptedAdvert.parse(ProximityCrypto.decryptPayload(advert, key)!!)!!
        assertEquals(BatteryReading(64, false), d.budA)
        assertEquals(BatteryReading(61, true), d.budB)
        assertEquals(BatteryReading(100, false), d.case)
        assertTrue(DecryptedAdvert.looksValid(d.plain))
    }

    @Test fun budsInEarsAreUnreported() {
        val key = ByteArray(16) { (0xA0 + it).toByte() }
        // In ears, the buds report 0xFF; the case keeps its level.
        val plain = hex("29 20 0B 64 FF FF 5B 02 00 00 00 00 98 3C 00 00")
        val c = javax.crypto.Cipher.getInstance("AES/ECB/NoPadding").apply { init(javax.crypto.Cipher.ENCRYPT_MODE, javax.crypto.spec.SecretKeySpec(key, "AES")) }
        val advert = hex("07 11 06") + c.doFinal(plain)
        val d = DecryptedAdvert.parse(ProximityCrypto.decryptPayload(advert, key)!!)!!
        assertTrue(DecryptedAdvert.looksValid(d.plain))
        assertEquals(100, d.case!!.percent)
        assertNull(d.budA)
    }

    @Test fun listeningModeMask() {
        val modes = setOf(NoiseMode.NOISE_CANCELLATION, NoiseMode.TRANSPARENCY, NoiseMode.ADAPTIVE)
        assertEquals(0x0E, NoiseMode.maskOf(modes))
        assertEquals(modes, NoiseMode.cycleFromMask(0x0E))
    }
}

class ProximityAdvertTest {
    private fun hex(s: String) = s.split(" ").filter { it.isNotBlank() }.map { it.toInt(16).toByte() }.toByteArray()

    // Pro 3 model 0x2720, left primary (0x2_ high nibble), both in ear (0x2|0x8),
    // left 80 / right 70 (byte6 = 0x78), case charging (0x4) at 100% (0xA), lid closed (0x08).
    private val pro3 = "07 19 01 27 20 2A 78 4A 08 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00"

    @Test fun parsesPro3Advert() {
        val a = ProximityAdvert.parse(hex(pro3))!!
        assertEquals(PodsModel.AIRPODS_PRO_3, a.model)
        assertEquals(80, a.left)
        assertEquals(70, a.right)
        assertEquals(100, a.case)
        assertTrue(a.caseCharging)
        assertFalse(a.leftCharging)
        assertTrue(a.leftInEar && a.rightInEar)
        assertFalse(a.lidOpen)
    }

    @Test fun flipsWhenRightIsPrimary() {
        val a = ProximityAdvert.parse(hex(pro3.replaceRange(15, 17, "02")))!!
        assertEquals(70, a.left)
        assertEquals(80, a.right)
        assertFalse(a.leftInEar)
        assertTrue(a.rightInEar)
    }

    @Test fun unknownBatteryIsNull() {
        val a = ProximityAdvert.parse(hex(pro3.replaceRange(18, 20, "F8")))!!
        assertNull(a.right)
        assertEquals(80, a.left)
    }

    @Test fun rejectsOtherAppleMessages() {
        assertNull(ProximityAdvert.parse(hex("10 05 01 18 00 00 00 00 00 00")))
        assertNull(ProximityAdvert.parse(null))
    }
}
