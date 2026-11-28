package app.pods.bt

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.os.ParcelUuid
import android.util.Log
import app.pods.aap.AapPackets
import org.lsposed.hiddenapibypass.HiddenApiBypass

/**
 * Opens a classic (BR/EDR) L2CAP socket on PSM 0x1001.
 *
 * Android has no public API for classic L2CAP. `createInsecureL2capChannel` is LE-only and rejects PSMs ≥ 0x100,
 * so this uses the framework's hidden factory methods / constructors. Since the March 2026 Bluetooth fix
 * (Android 17, Android 16 QPR3 on some OEMs) the stack accepts these connections from regular apps.
 */
object AapSocketFactory {
    private const val TAG = "AapSocket"
    private const val TYPE_L2CAP = 3

    init {
        runCatching { HiddenApiBypass.addHiddenApiExemptions("Landroid/bluetooth/BluetoothSocket;", "Landroid/bluetooth/BluetoothDevice;") }
            .onFailure { Log.w(TAG, "hidden API exemption failed", it) }
    }

    fun create(adapter: BluetoothAdapter, device: BluetoothDevice): BluetoothSocket {
        val uuid = ParcelUuid.fromString(AapPackets.SERVICE_UUID)
        val psm = AapPackets.PSM
        val errors = mutableListOf<String>()

        // 1) Hidden factory on BluetoothDevice (stable name across releases).
        for (name in listOf("createL2capSocket", "createInsecureL2capSocket")) {
            runCatching {
                val m = BluetoothDevice::class.java.getDeclaredMethod(name, Int::class.javaPrimitiveType)
                m.isAccessible = true
                return m.invoke(device, psm) as BluetoothSocket
            }.onFailure { errors += "$name: ${it.cause ?: it}" }
        }

        // 2) Hidden constructors; signature changed across releases, so try known shapes.
        val b = java.lang.Boolean.TYPE
        val i = Integer.TYPE
        val shapes: List<Pair<Array<Class<*>>, Array<Any>>> = listOf(
            arrayOf(BluetoothAdapter::class.java, BluetoothDevice::class.java, i, b, b, i, ParcelUuid::class.java) to
                arrayOf(adapter, device, TYPE_L2CAP, true, true, psm, uuid),
            arrayOf(BluetoothDevice::class.java, i, b, b, i, ParcelUuid::class.java) to
                arrayOf(device, TYPE_L2CAP, true, true, psm, uuid),
            arrayOf(i, i, b, b, BluetoothDevice::class.java, i, ParcelUuid::class.java) to
                arrayOf(TYPE_L2CAP, -1, true, true, device, psm, uuid),
            arrayOf(i, b, b, BluetoothDevice::class.java, i, ParcelUuid::class.java) to
                arrayOf(TYPE_L2CAP, true, true, device, psm, uuid),
        )
        for ((types, args) in shapes) {
            runCatching {
                val c = BluetoothSocket::class.java.getDeclaredConstructor(*types)
                c.isAccessible = true
                return c.newInstance(*args)
            }.onFailure { errors += "ctor(${types.size}): ${it.cause ?: it}" }
        }
        throw UnsupportedOperationException("No L2CAP socket factory available: ${errors.joinToString("; ")}")
    }
}
