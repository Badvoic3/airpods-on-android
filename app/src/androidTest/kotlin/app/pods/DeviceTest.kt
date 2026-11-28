package app.pods

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.provider.Settings
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.pods.aap.ControlCommand
import app.pods.aap.NoiseMode
import app.pods.aap.PodsModel
import app.pods.data.PopupStyle
import app.pods.service.PodsService
import app.pods.service.PopupReason
import app.pods.state.BatterySource
import app.pods.ui.MainActivity
import app.pods.ui.widget.BatteryWidgetReceiver
import app.pods.ui.widget.ControlWidgetReceiver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Runs on any phone: the app starts and its pieces are registered. */
@RunWith(AndroidJUnit4::class)
class AppOnDeviceTest {
    private val app get() = ApplicationProvider.getApplicationContext<PodsApp>()

    @Test fun launchesWithoutCrashing() {
        ActivityScenario.launch(MainActivity::class.java).use { s ->
            assertEquals(Lifecycle.State.RESUMED, s.state)
        }
    }

    @Test fun bothWidgetsAreAvailableToTheLauncher() {
        val providers = app.getSystemService(AppWidgetManager::class.java).getInstalledProvidersForPackage(app.packageName, null)
        val names = providers.map { it.provider }
        assertTrue(ComponentName(app, BatteryWidgetReceiver::class.java) in names)
        assertTrue(ComponentName(app, ControlWidgetReceiver::class.java) in names)
    }

    @Test fun popupStylesRenderWhenAllowed() {
        assumeTrue("needs Display over other apps", Settings.canDrawOverlays(app))
        val done = java.util.concurrent.CountDownLatch(1)
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            app.popup.show(PopupReason.TEST, force = true, style = PopupStyle.IPHONE)
            app.popup.show(PopupReason.TEST, force = true, style = PopupStyle.FAST_PAIR)
            done.countDown()
        }
        assertTrue(done.await(5, java.util.concurrent.TimeUnit.SECONDS))
    }
}

/**
 * The automated half of the guided test, against real AirPods. Skipped unless the AirPods are set up and
 * connected to this phone. Everything it changes is put back at the end.
 */
@RunWith(AndroidJUnit4::class)
class LiveAirPodsTest {
    private val app get() = ApplicationProvider.getApplicationContext<PodsApp>()
    private val state get() = app.repository.state.value

    private fun waitFor(what: String, timeoutMs: Long = 10_000, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) { if (cond()) return; Thread.sleep(100) }
        throw AssertionError("Timed out waiting for: $what")
    }

    private fun connected(): Boolean {
        val d = app.audioLink.device(app.prefs.current.deviceAddress) ?: return false
        return runCatching { app.audioLink.isAudioConnected(d) }.getOrDefault(false)
    }

    private fun ready() {
        assumeTrue("AirPods set up in the app", app.prefs.current.deviceAddress != null)
        assumeTrue("AirPods connected to this phone", connected())
        PodsService.ensureRunningIfConnected(app)
        waitFor("AAP control link") { state.canControl }
    }

    private fun echoed(packetPrefix: String, since: Long) = app.repository.logsSince(since).any { it.contains("← $packetPrefix") }

    @Test fun controlLinkAndExactBattery() {
        ready()
        waitFor("battery from the AirPods") { state.battery.source == BatterySource.EXACT && !state.battery.isEmpty }
        val b = state.battery
        listOfNotNull(b.left, b.right, b.case).forEach { assertTrue(it.percent in 0..100) }
    }

    @Test fun proximityKeysStoredForBatteryWithoutConnecting() {
        ready()
        waitFor("proximity keys") { app.prefs.irk != null && app.prefs.encKey != null }
        assertEquals(16, app.prefs.encKey!!.size)
    }

    @Test fun everyNoiseModeIsAcceptedAndEchoed() {
        ready()
        val original = state.noiseMode ?: NoiseMode.NOISE_CANCELLATION
        try {
            for (mode in NoiseMode.entries) {
                val since = app.repository.logTotal
                runOnMain { app.controller.setNoiseMode(mode) }
                waitFor("echo of ${mode.label}", 4_000) { echoed("04 00 04 00 09 00 0D %02X".format(mode.code), since) }
                assertEquals(mode, state.noiseMode)
            }
        } finally {
            runOnMain { app.controller.setNoiseMode(original) }
        }
    }

    @Test fun conversationAwarenessToggleIsEchoed() {
        ready()
        val was = state.control(ControlCommand.CONVERSATION_DETECT.id) == ControlCommand.ON
        try {
            for (on in listOf(!was, was)) {
                val since = app.repository.logTotal
                runOnMain { app.controller.setBool(ControlCommand.CONVERSATION_DETECT, on) }
                waitFor("CA echo", 4_000) { echoed("04 00 04 00 09 00 28 %02X".format(if (on) 1 else 2), since) }
            }
        } finally {
            runOnMain { app.controller.setBool(ControlCommand.CONVERSATION_DETECT, was) }
        }
    }

    @Test fun switchBetweenSetReachesTheAirPods() {
        ready()
        val original = app.prefs.current.cycleModes
        try {
            val noAdaptive = setOf(NoiseMode.NOISE_CANCELLATION, NoiseMode.TRANSPARENCY)
            val since = app.repository.logTotal
            runOnMain { app.controller.setCycleModes(noAdaptive) }
            waitFor("press-and-hold set echo", 4_000) { echoed("04 00 04 00 09 00 1A 06", since) }
        } finally {
            runOnMain { app.controller.setCycleModes(original) }
        }
    }

    @Test fun nameAndModelReported() {
        ready()
        waitFor("metadata") { state.model != PodsModel.UNKNOWN }
        assertNotNull(state.name)
    }

    private fun runOnMain(block: () -> Unit) {
        val latch = java.util.concurrent.CountDownLatch(1)
        android.os.Handler(android.os.Looper.getMainLooper()).post { block(); latch.countDown() }
        latch.await()
    }
}
