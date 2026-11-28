package app.pods.presence

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.PowerManager
import android.util.Log
import app.pods.aap.APPLE_COMPANY_ID
import app.pods.aap.ProximityAdvert
import app.pods.aap.toHex
import app.pods.app

/**
 * Background BLE scan for AirPods proximity adverts, delivered by PendingIntent so the app doesn't have to stay alive.
 *  - Screen on: BALANCED, hardware-filtered to Apple proximity messages (fast enough for the case-open popup).
 *  - Screen off: OPPORTUNISTIC, which only piggybacks on scans the system already runs (no extra radio time).
 */
object BleScanner {
    private const val TAG = "BleScanner"
    private var currentMode: Int? = null

    @SuppressLint("MissingPermission")
    @Synchronized
    fun refresh(context: Context) {
        val ctx = context.applicationContext
        val scanner = ctx.getSystemService(BluetoothManager::class.java)?.adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner
        val granted = ctx.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
        val setUp = ctx.app.prefs.current.deviceAddress != null
        if (scanner == null || !granted || !setUp) {
            if (scanner != null && granted) runCatching { scanner.stopScan(pendingIntent(ctx)) }
            currentMode = null
            return
        }
        val interactive = ctx.getSystemService(PowerManager::class.java).isInteractive
        val mode = if (interactive) ScanSettings.SCAN_MODE_BALANCED else ScanSettings.SCAN_MODE_OPPORTUNISTIC
        if (mode == currentMode) return

        val filter = ScanFilter.Builder()
            // Proximity-pairing message type only; length varies (0x19 cleartext on older AirPods, 0x11 encrypted on newer).
            .setManufacturerData(APPLE_COMPANY_ID, byteArrayOf(0x07), byteArrayOf(0xFF.toByte()))
            .build()
        val settings = ScanSettings.Builder()
            .setScanMode(mode)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .setMatchMode(ScanSettings.MATCH_MODE_STICKY)
            .setReportDelay(0)
            .build()
        runCatching {
            scanner.stopScan(pendingIntent(ctx))
            val rc = scanner.startScan(listOf(filter), settings, pendingIntent(ctx))
            if (rc == 0) currentMode = mode else Log.w(TAG, "startScan returned $rc")
        }.onFailure { Log.w(TAG, "scan failed", it) }
    }

    /**
     * Diagnostics: a short unfiltered callback scan that logs every Apple advert seen, to tell apart
     * "the phone hears nothing" from "our filter doesn't match".
     */
    @SuppressLint("MissingPermission")
    fun diagnosticScan(ctx: Context, seconds: Long = 12) {
        val app = ctx.applicationContext.app
        val scanner = ctx.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner ?: return
        val seen = HashSet<String>()
        val cb = object : android.bluetooth.le.ScanCallback() {
            override fun onScanResult(callbackType: Int, r: android.bluetooth.le.ScanResult) {
                val data = r.scanRecord?.getManufacturerSpecificData(APPLE_COMPANY_ID) ?: return
                val hex = data.toHex()
                val type = hex.take(5)
                if (seen.add(type + r.device.address)) app.repository.log("Scan: Apple type=${type} addr=${r.device.address} rssi=${r.rssi} len=${data.size} $hex")
                app.nearby.onRaw(data, r.device.address, r.rssi)
            }
            override fun onScanFailed(errorCode: Int) { app.repository.log("Scan: failed $errorCode") }
        }
        app.repository.log("Scan: diagnostic start")
        runCatching {
            scanner.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb)
        }.onFailure { app.repository.log("Scan: start error ${it.message}") }
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            runCatching { scanner.stopScan(cb) }
            app.repository.log("Scan: diagnostic end, ${seen.size} Apple adverts")
        }, seconds * 1000)
    }

    private fun pendingIntent(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 7, Intent(ctx, BleScanReceiver::class.java).setAction("app.pods.SCAN_RESULT"),
        // Mutable: the system fills in the scan results.
        PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}

class BleScanReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val results = runCatching {
            intent.getParcelableArrayListExtra(
                android.bluetooth.le.BluetoothLeScanner.EXTRA_LIST_SCAN_RESULT,
                android.bluetooth.le.ScanResult::class.java,
            )
        }.getOrNull() ?: return
        val tracker = context.app.nearby
        for (r in results) {
            val data = r.scanRecord?.getManufacturerSpecificData(APPLE_COMPANY_ID) ?: continue
            tracker.onRaw(data, r.device.address, r.rssi)
        }
    }
}
