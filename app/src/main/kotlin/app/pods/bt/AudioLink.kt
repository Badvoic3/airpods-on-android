package app.pods.bt

import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.ParcelUuid
import app.pods.aap.AapPackets

/** Helpers around the A2DP/HFP audio link and finding the user's AirPods. */
@SuppressLint("MissingPermission")
class AudioLink(context: Context) {
    val adapter: BluetoothAdapter? = context.getSystemService(BluetoothManager::class.java)?.adapter
    @Volatile private var a2dp: BluetoothA2dp? = null
    @Volatile private var headset: BluetoothHeadset? = null

    init {
        val listener = object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                when (profile) {
                    BluetoothProfile.A2DP -> a2dp = proxy as BluetoothA2dp
                    BluetoothProfile.HEADSET -> headset = proxy as BluetoothHeadset
                }
            }
            override fun onServiceDisconnected(profile: Int) {
                if (profile == BluetoothProfile.A2DP) a2dp = null else headset = null
            }
        }
        runCatching {
            adapter?.getProfileProxy(context, listener, BluetoothProfile.A2DP)
            adapter?.getProfileProxy(context, listener, BluetoothProfile.HEADSET)
        }
    }

    fun device(address: String?): BluetoothDevice? =
        address?.let { runCatching { adapter?.getRemoteDevice(it) }.getOrNull() }

    fun isAudioConnected(device: BluetoothDevice): Boolean {
        a2dp?.let { p -> runCatching { if (p.getConnectionState(device) == BluetoothProfile.STATE_CONNECTED) return true } }
        headset?.let { p -> runCatching { if (p.getConnectionState(device) == BluetoothProfile.STATE_CONNECTED) return true } }
        // Hidden but long-standing: ACL-level connection state.
        return runCatching { BluetoothDevice::class.java.getMethod("isConnected").invoke(device) as Boolean }.getOrDefault(false)
    }

    /**
     * Best-effort audio connect. Profile connect() is a privileged API; on stock builds it throws SecurityException
     * and the AirPods instead bring audio up themselves once the AAP link claims ownership.
     */
    fun tryConnectAudio(device: BluetoothDevice): Boolean {
        var ok = false
        for (proxy in listOfNotNull(a2dp, headset)) {
            ok = ok or runCatching {
                proxy.javaClass.getMethod("connect", BluetoothDevice::class.java).invoke(proxy, device) as Boolean
            }.getOrDefault(false)
        }
        return ok
    }

    /** Best-effort audio disconnect (privileged on stock builds; may be refused). */
    fun tryDisconnectAudio(device: BluetoothDevice): Boolean {
        var ok = false
        for (proxy in listOfNotNull(a2dp, headset)) {
            ok = ok or runCatching {
                proxy.javaClass.getMethod("disconnect", BluetoothDevice::class.java).invoke(proxy, device) as Boolean
            }.getOrDefault(false)
        }
        return ok
    }

    /** Bonded devices that look like AirPods: they advertise the AAP service UUID, or are named so. */
    fun bondedAirPods(): List<BluetoothDevice> {
        val aap = ParcelUuid.fromString(AapPackets.SERVICE_UUID)
        return runCatching { adapter?.bondedDevices.orEmpty() }.getOrDefault(emptySet())
            .filter { d ->
                val uuids = runCatching { d.uuids?.toList().orEmpty() }.getOrDefault(emptyList())
                aap in uuids || (d.name ?: "").contains("AirPods", ignoreCase = true) ||
                    (d.name ?: "").contains("Beats", ignoreCase = true)
            }
            .sortedByDescending { (it.name ?: "").contains("Pro", ignoreCase = true) }
    }
}
