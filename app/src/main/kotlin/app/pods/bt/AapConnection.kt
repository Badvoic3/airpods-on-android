package app.pods.bt

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import app.pods.aap.AapMessage
import app.pods.aap.AapPackets
import app.pods.aap.AapParser
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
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
    private val handshake = CompletableDeferred<Unit>()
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
        reader = scope.launch(Dispatchers.IO) { readLoop(s) }
        // AirPods ignore anything sent before they acknowledge the handshake, including the
        // notification request — without that, battery and ear-detection events never arrive.
        write(AapPackets.HANDSHAKE)
        val acked = withTimeoutOrNull(3_000) { handshake.await() } != null
        if (!acked) write(AapPackets.HANDSHAKE)
        write(AapPackets.SET_FEATURE_FLAGS)
        delay(50)
        write(AapPackets.REQUEST_NOTIFICATIONS)
    }

    /** Re-subscribe, e.g. after claiming ownership from another device. */
    fun requestNotifications() = write(AapPackets.REQUEST_NOTIFICATIONS)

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
                val msg = AapParser.parse(packet)
                if (msg is AapMessage.HandshakeAck) handshake.complete(Unit)
                onMessage(msg)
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
