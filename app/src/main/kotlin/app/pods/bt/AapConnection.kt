package app.pods.bt

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import app.pods.aap.AapMessage
import app.pods.aap.AapPackets
import app.pods.aap.AapParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * One AAP session over L2CAP. A single coroutine blocks on read(); nothing polls.
 */
@SuppressLint("MissingPermission")
class AapConnection(
    private val adapter: BluetoothAdapter,
    private val device: BluetoothDevice,
    private val scope: CoroutineScope,
    private val onPacket: (incoming: Boolean, ByteArray) -> Unit,
    private val onMessage: (AapMessage) -> Unit,
    private val onClosed: (Throwable?) -> Unit,
) {
    @Volatile private var socket: BluetoothSocket? = null
    private var reader: Job? = null
    val isOpen get() = socket?.isConnected == true

    /** Connects and performs the handshake. Throws on failure. */
    suspend fun open() = withContext(Dispatchers.IO) {
        val s = AapSocketFactory.create(adapter, device)
        try {
            s.connect()
        } catch (e: IOException) {
            runCatching { s.close() }
            throw e
        }
        socket = s
        write(AapPackets.HANDSHAKE)
        delay(80)
        write(AapPackets.SET_FEATURE_FLAGS)
        delay(80)
        write(AapPackets.REQUEST_NOTIFICATIONS)
        reader = scope.launch(Dispatchers.IO) { readLoop(s) }
    }

    private fun readLoop(s: BluetoothSocket) {
        val buf = ByteArray(1024)
        var error: Throwable? = null
        try {
            val input = s.inputStream
            while (scope.isActive) {
                val n = input.read(buf)
                if (n < 0) break
                if (n == 0) continue
                val packet = buf.copyOf(n)
                onPacket(true, packet)
                onMessage(AapParser.parse(packet))
            }
        } catch (e: IOException) {
            error = e
        } finally {
            close()
            onClosed(error)
        }
    }

    fun write(packet: ByteArray): Boolean = try {
        val s = socket ?: return false
        synchronized(this) { s.outputStream.write(packet); s.outputStream.flush() }
        onPacket(false, packet)
        true
    } catch (e: IOException) {
        false
    }

    fun close() {
        val s = socket ?: return
        socket = null
        runCatching { s.close() }
        reader?.cancel()
    }
}
