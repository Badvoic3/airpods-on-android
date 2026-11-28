package app.pods.presence

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.companion.AssociationInfo
import android.companion.CompanionDeviceManager
import android.companion.CompanionDeviceService
import android.companion.DevicePresenceEvent
import android.companion.ObservingDevicePresenceRequest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import app.pods.app
import app.pods.service.PodsService

/**
 * Bluetooth link events wake the app only when *our* AirPods connect or disconnect.
 * ACL broadcasts are exempt from Android's implicit-broadcast limits.
 */
class BluetoothEventReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                BleScanner.refresh(context)
                CompanionPresence.observe(context)
                PodsService.ensureRunningIfConnected(context)
                return
            }
        }
        val device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) ?: return
        val ours = context.app.prefs.current.deviceAddress
        if (ours == null || !device.address.equals(ours, ignoreCase = true)) return
        when (intent.action) {
            BluetoothDevice.ACTION_ACL_CONNECTED -> PodsService.start(context, PodsService.ACTION_LINK_UP)
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> PodsService.start(context, PodsService.ACTION_LINK_DOWN)
        }
    }
}

/**
 * CompanionDeviceManager presence: the system wakes this service when the associated AirPods connect,
 * which also lets us start the foreground service from the background.
 */
class PodsCompanionService : CompanionDeviceService() {
    override fun onDevicePresenceEvent(event: DevicePresenceEvent) {
        when (event.event) {
            DevicePresenceEvent.EVENT_BT_CONNECTED -> PodsService.start(this, PodsService.ACTION_LINK_UP)
            DevicePresenceEvent.EVENT_BT_DISCONNECTED -> PodsService.start(this, PodsService.ACTION_LINK_DOWN)
        }
    }

    @Deprecated("API < 36")
    override fun onDeviceAppeared(associationInfo: AssociationInfo) {
        if (Build.VERSION.SDK_INT < 36) PodsService.start(this, PodsService.ACTION_LINK_UP)
    }

    @Deprecated("API < 36")
    override fun onDeviceDisappeared(associationInfo: AssociationInfo) {
        if (Build.VERSION.SDK_INT < 36) PodsService.start(this, PodsService.ACTION_LINK_DOWN)
    }
}

object CompanionPresence {
    private const val TAG = "Companion"

    @SuppressLint("MissingPermission")
    fun observe(context: Context) {
        val address = context.app.prefs.current.deviceAddress ?: return
        val cdm = context.getSystemService(CompanionDeviceManager::class.java) ?: return
        runCatching {
            val association = cdm.myAssociations.firstOrNull { it.deviceMacAddress?.toString().equals(address, true) }
                ?: return
            if (Build.VERSION.SDK_INT >= 36) {
                cdm.startObservingDevicePresence(
                    ObservingDevicePresenceRequest.Builder().setAssociationId(association.id).build(),
                )
            } else {
                @Suppress("DEPRECATION")
                cdm.startObservingDevicePresence(address)
            }
        }.onFailure { Log.w(TAG, "presence observe failed", it) }
    }
}
