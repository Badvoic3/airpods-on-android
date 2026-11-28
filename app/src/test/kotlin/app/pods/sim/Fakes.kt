package app.pods.sim

import app.pods.data.AppSettings
import app.pods.data.SettingsStore
import app.pods.media.Player
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

fun b(vararg v: Int): ByteArray = ByteArray(v.size) { v[it].toByte() }

fun hex(s: String): ByteArray = s.split(" ").filter { it.isNotBlank() }.map { it.toInt(16).toByte() }.toByteArray()

/** A media player you can watch: records play/pause and volume changes. */
class FakePlayer(var playing: Boolean = false, override var volume: Int = 12) : Player {
    val events = mutableListOf<String>()
    override val isPlaying: Boolean get() = playing
    override fun play() { playing = true; events += "play" }
    override fun pause() { playing = false; events += "pause" }
}

/** Manually advanced clock (milliseconds). */
class FakeClock(var t: Long = 1_700_000_000_000L) {
    fun advance(ms: Long) { t += ms }
    val fn: () -> Long = { t }
}

class MemoryStore(
    initial: AppSettings = AppSettings(deviceAddress = "AA:BB:CC:DD:EE:FF", deviceName = "Test AirPods", onboarded = true),
) : SettingsStore {
    private val flow = MutableStateFlow(initial)
    override val settings: StateFlow<AppSettings> = flow
    override fun update(block: (AppSettings) -> AppSettings) { flow.value = block(flow.value) }
    override var snapshot: String? = null
    override var irk: ByteArray? = null
    override var encKey: ByteArray? = null
}

/** Byte-exact packets an AirPods sends, built the way the real firmware lays them out. */
object Incoming {
    const val CHARGING = 0x01
    const val DISCHARGING = 0x02
    const val DISCONNECTED = 0x04

    /** Each entry: component code (02 right, 04 left, 08 case) to (percent, status). */
    fun battery(vararg parts: Pair<Int, Pair<Int, Int>>): ByteArray {
        val body = parts.flatMap { (comp, v) -> listOf(comp, 0x01, v.first, v.second, 0x01) }
        return b(0x04, 0x00, 0x04, 0x00, 0x04, 0x00, parts.size, *body.toIntArray())
    }

    /** 00 in ear, 01 out of ear, 02 in case. */
    fun ear(primary: Int, secondary: Int) = b(0x04, 0x00, 0x04, 0x00, 0x06, 0x00, primary, secondary)
    fun control(id: Int, value: Int) = b(0x04, 0x00, 0x04, 0x00, 0x09, 0x00, id, value, 0, 0, 0)
    fun conversation(level: Int) = b(0x04, 0x00, 0x04, 0x00, 0x4B, 0x00, 0x02, 0x00, 0x01, level)
    fun proximityKey(type: Int, key: ByteArray) =
        b(0x04, 0x00, 0x04, 0x00, 0x31, 0x00, 0x01, type, 0x00, key.size, 0x00) + key
    val handshakeAck = b(0x01, 0x00, 0x04, 0x00, 0x00, 0x00)
    fun metadata(name: String, model: String) =
        b(0x04, 0x00, 0x04, 0x00, 0x1D, 0x00, 0x02, 0xEF, 0x00, 0x04, 0x00) +
            "$name\u0000$model\u0000Apple Inc.\u0000".toByteArray(Charsets.UTF_8)
}

/** Encrypted Pro 3-style proximity advert: `07 11 06` + AES-128-ECB(enc, plaintext). */
fun encryptedAdvert(enc: ByteArray, left: Int, right: Int, case: Int, status: Int = 0x04): ByteArray {
    val plain = ByteArray(16)
    plain[0] = 0x29; plain[1] = 0x20; plain[2] = status.toByte()
    plain[3] = case.toByte(); plain[4] = left.toByte(); plain[5] = right.toByte()
    plain[6] = 0x5B; plain[7] = 0x02; plain[12] = 0x98.toByte(); plain[13] = 0x3C
    val c = Cipher.getInstance("AES/ECB/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(enc, "AES")) }
    return hex("07 11 06") + c.doFinal(plain)
}

/** Percent with the charging bit (bit 7) as the advert encodes it. */
fun charging(pct: Int) = pct or 0x80
