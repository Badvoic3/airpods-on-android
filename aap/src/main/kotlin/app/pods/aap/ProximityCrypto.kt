package app.pods.aap

import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * Newer AirPods (Pro 3, recent firmware) encrypt their BLE proximity adverts. The AirPods hand two keys
 * to a connected host over AAP (opcode 0x30/0x31):
 *  - IRK: proves a rotating BLE address belongs to these AirPods (Bluetooth "resolvable private address").
 *  - ENC key: AES-128 key for the last 16 bytes of the advert, which hold battery and status.
 */
object ProximityCrypto {

    /** Bluetooth Core spec ah(k, r): AES-128(k, 0^104 || r), keep the low 24 bits. Big-endian (MSB-first) arrays. */
    fun ah(irk: ByteArray, prand: ByteArray): ByteArray {
        val block = ByteArray(16).also { prand.copyInto(it, 13) }
        return aes(irk, block).copyOfRange(13, 16)
    }

    /**
     * [address] as Android prints it ("AA:BB:CC:DD:EE:FF", MSB first). The top 3 bytes are prand, the low 3 the hash.
     * Keys arrive in either byte order depending on firmware, so both are tried.
     */
    fun matchesIrk(address: String, irk: ByteArray): Boolean {
        val a = address.split(":").map { it.toInt(16).toByte() }.toByteArray()
        if (a.size != 6 || irk.size != 16) return false
        // Resolvable private addresses have the two top bits = 01.
        if ((a[0].toInt() and 0xC0) != 0x40) return false
        val prand = a.copyOfRange(0, 3)
        val hash = a.copyOfRange(3, 6)
        return ah(irk, prand).contentEquals(hash) || ah(irk.reversedArray(), prand).contentEquals(hash)
    }

    /** Decrypts the last 16 bytes of the manufacturer data with the ENC key (AES-128-ECB, one block). */
    fun decryptPayload(manufacturerData: ByteArray, encKey: ByteArray): ByteArray? {
        if (manufacturerData.size < 16 || encKey.size != 16) return null
        val block = manufacturerData.copyOfRange(manufacturerData.size - 16, manufacturerData.size)
        return runCatching { aesDecrypt(encKey, block) }.getOrNull()
    }

    private fun aes(key: ByteArray, block: ByteArray): ByteArray =
        Cipher.getInstance("AES/ECB/NoPadding").run { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES")); doFinal(block) }

    private fun aesDecrypt(key: ByteArray, block: ByteArray): ByteArray =
        Cipher.getInstance("AES/ECB/NoPadding").run { init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES")); doFinal(block) }
}

/**
 * Battery from a decrypted proximity payload. Observed on AirPods Pro 3 (firmware 2026):
 *   [3] = case, [4] = left, [5] = right (0xFF while unknown, e.g. in ears); [2] = status (0x04 in case, 0x09/0x0B in ears);
 *   [8..11] and [15] = 0. Verified against live AAP battery on 2026-11-28.
 * Each battery byte: bit 7 = charging, bits 0-6 = percent.
 * (LibrePods documents [1], [2] as buds on older firmware; those bytes don't hold battery on Pro 3.)
 */
data class DecryptedAdvert(
    val budA: BatteryReading?,
    val budB: BatteryReading?,
    val case: BatteryReading?,
    val plain: ByteArray,
) {
    companion object {
        fun parse(plain: ByteArray): DecryptedAdvert? {
            if (plain.size < 4) return null
            fun r(b: Byte): BatteryReading? {
                val v = b.toInt() and 0xFF
                val pct = v and 0x7F
                if (pct > 100) return null
                return BatteryReading(pct, v and 0x80 != 0)
            }
            return DecryptedAdvert(r(plain[4]), r(plain[5]), r(plain[3]), plain)
        }

        /**
         * A wrong key yields random bytes; ours always has these bytes zero. Used to recognise our AirPods when their
         * advert uses a static random address that the IRK can't resolve. Chance of a false match ≈ 1 in 2^40.
         */
        fun looksValid(plain: ByteArray): Boolean =
            plain.size == 16 && (8..11).all { plain[it].toInt() == 0 } && plain[15].toInt() == 0
    }

    override fun equals(other: Any?) = other is DecryptedAdvert && other.plain.contentEquals(plain)
    override fun hashCode() = plain.contentHashCode()
}

data class BatteryReading(val percent: Int, val charging: Boolean)
