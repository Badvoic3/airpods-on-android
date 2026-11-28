package app.pods

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import app.pods.bt.AudioLink
import app.pods.data.Prefs
import app.pods.notify.Notifications
import app.pods.presence.BleScanner
import app.pods.presence.NearbyBatteryTracker
import app.pods.service.PodsController
import app.pods.state.PodsRepository
import app.pods.ui.popup.PopupController
import app.pods.ui.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Manual DI: one small graph, no framework. */
class PodsApp : Application() {

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var prefs: Prefs private set
    lateinit var repository: PodsRepository private set
    lateinit var controller: PodsController private set
    lateinit var nearby: NearbyBatteryTracker private set
    lateinit var popup: PopupController private set
    val audioLink: AudioLink by lazy { AudioLink(this) }

    override fun onCreate() {
        super.onCreate()
        instance = this
        prefs = Prefs(this)
        repository = PodsRepository(prefs)
        controller = PodsController(this)
        popup = PopupController(this)
        nearby = NearbyBatteryTracker(
            prefs, repository,
            onAdvertForService = controller::onAdvert,
            showPopup = { popup.show(it) },
            isInteractive = { getSystemService(android.os.PowerManager::class.java).isInteractive },
        )
        Notifications.createChannels(this)
        WidgetUpdater.start(this)

        // Switch BLE scan intensity with the screen: balanced while the user can see a popup, opportunistic otherwise.
        registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) = BleScanner.refresh(c)
        }, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        })
        BleScanner.refresh(this)
    }

    companion object {
        lateinit var instance: PodsApp private set
    }
}

val Context.app: PodsApp get() = applicationContext as PodsApp
