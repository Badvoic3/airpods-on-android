package app.pods

import app.pods.aap.NoiseMode
import app.pods.data.AppSettings
import app.pods.service.PopupReason
import app.pods.sim.Phone
import app.pods.state.BatterySource
import app.pods.state.Level
import app.pods.state.Link
import app.pods.ui.components.BudSlot
import app.pods.ui.components.budGroups
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * End-to-end days in the life, driven through real packet bytes: [Phone] runs the app's actual logic,
 * [app.pods.sim.FakeAirPods] answers like the firmware does. Each test mirrors a step of the on-device guided test.
 */
class RealWorldScenariosTest {

    @Test fun firstConnectionLearnsKeysThenBatteryWorksWithoutConnecting() {
        val phone = Phone()
        val pods = phone.pods
        // Before the first connection the phone can't read the encrypted adverts.
        phone.hearsAdvert()
        assertTrue(phone.repo.state.value.battery.isEmpty)

        pods.takeOutOfCase(); pods.putIn()
        phone.audioConnects()
        assertNotNull("keys stored on first connect", phone.store.encKey)
        assertEquals(Link.CONNECTED, phone.repo.state.value.link)
        assertEquals(listOf(PopupReason.CONNECTED), phone.popups)

        // Later the AirPods are on the iPhone; the phone still shows their battery from adverts.
        phone.audioDisconnects()
        pods.left = 61; pods.right = 59
        phone.clock.advance(60_000)
        phone.hearsAdvert()
        val b = phone.repo.state.value.battery
        assertEquals(Link.NEARBY, phone.repo.state.value.link)
        assertEquals(BatterySource.NEARBY, b.source)
        assertEquals(61, b.left?.percent)
        assertEquals(59, b.right?.percent)
    }

    @Test fun morningCommute() {
        val phone = Phone()
        val pods = phone.pods
        val player = phone.player

        // Open the case on the desk: popup from the advert, before anything connects.
        phone.store.irk = pods.irk; phone.store.encKey = pods.enc
        phone.hearsAdvert()
        assertEquals(listOf(PopupReason.LID_OPENED), phone.popups)

        // Buds in, Android connects audio, AAP comes up.
        pods.takeOutOfCase(); pods.putIn()
        phone.audioConnects()
        val s = phone.repo.state.value
        assertTrue(s.canControl)
        assertEquals(Level(80, false), s.battery.left)
        assertEquals(Level(100, false), s.battery.case)  // last known while buds are out of it
        assertEquals(listOf(BudSlot.BOTH to Level(78, false)), budGroups(s.battery.left, s.battery.right))

        // Music on; take the left bud out to talk to someone, put it back.
        player.playing = true
        pods.takeOut(leftBud = true)
        assertFalse(player.playing)
        pods.putIn(leftBud = true)
        assertTrue(player.playing)

        // Train gets loud: switch to Noise Cancellation from the app; the AirPods echo it.
        phone.userSetsMode(NoiseMode.NOISE_CANCELLATION.code)
        assertEquals(NoiseMode.NOISE_CANCELLATION, phone.repo.state.value.noiseMode)
        assertEquals(NoiseMode.NOISE_CANCELLATION.code, pods.mode)

        // Someone asks a question: Conversation Awareness lowers the music, then brings it back.
        val vol = player.volume
        phone.clock.advance(1_000); pods.startTalking()
        assertTrue(player.volume < vol)
        phone.clock.advance(8_000); pods.stopTalking()
        assertEquals(vol, player.volume)
        assertEquals(NoiseMode.NOISE_CANCELLATION, phone.repo.state.value.noiseMode)

        // Press and hold the stem: next mode in the user's set, no ducking.
        pods.pressAndHoldStem()
        assertEquals(vol, player.volume)
        assertTrue(phone.repo.state.value.noiseMode != NoiseMode.NOISE_CANCELLATION)

        // Battery drains on the way.
        pods.drain(30)
        assertEquals(50, phone.repo.state.value.battery.left?.percent)

        // Arrive: both buds out (pause) and into the case (charging), then the link drops.
        pods.takeOut(leftBud = true, rightBud = true)
        assertFalse(player.playing)
        pods.putBackInCase()
        assertTrue(phone.repo.state.value.battery.left!!.charging)
        phone.audioDisconnects()
        assertEquals(Link.NEARBY, phone.repo.state.value.link)
        assertNotNull("battery cached for widgets", phone.store.snapshot)

        // Only one CONNECTED popup the whole session.
        assertEquals(1, phone.popups.count { it == PopupReason.CONNECTED })
    }

    @Test fun switchFromIphoneWithConnect() {
        val phone = Phone()
        val pods = phone.pods
        pods.takeOutOfCase(); pods.putIn()
        pods.ownsConnection = false // the iPhone has them

        phone.tapConnect()
        assertTrue("phone claimed the AirPods", pods.ownsConnection)
        assertTrue(phone.repo.state.value.canControl)
        assertNotNull(phone.repo.state.value.battery.left)

        // Ear detection works right away after switching.
        phone.player.playing = true
        pods.takeOut(rightBud = true)
        assertFalse(phone.player.playing)
    }

    @Test fun listeningWithOneBudWhileTheOtherCharges() {
        val phone = Phone()
        val pods = phone.pods
        pods.takeOutOfCase()
        pods.putBackInCase(leftBud = true, rightBud = false)
        pods.putIn(leftBud = false, rightBud = true)
        phone.audioConnects()
        val b = phone.repo.state.value.battery
        val groups = budGroups(b.left, b.right)
        assertEquals(listOf(BudSlot.LEFT, BudSlot.RIGHT), groups.map { it.first })
        assertTrue(groups.first().second!!.charging)

        phone.player.playing = true
        pods.takeOut(rightBud = true)
        assertFalse(phone.player.playing)
        pods.putIn(rightBud = true)
        assertTrue(phone.player.playing)
    }

    @Test fun skippingAdaptiveFromTheSwitchBetweenList() {
        val phone = Phone(AppSettings(deviceAddress = "AA", cycleModes = setOf(NoiseMode.NOISE_CANCELLATION, NoiseMode.TRANSPARENCY)))
        val pods = phone.pods
        pods.takeOutOfCase(); pods.putIn()
        phone.audioConnects()
        assertEquals(0x06, pods.cycleMask) // the AirPods' own press-and-hold now skips Adaptive too
        repeat(4) {
            pods.pressAndHoldStem()
            assertTrue(phone.repo.state.value.noiseMode != NoiseMode.ADAPTIVE)
        }
    }

    @Test fun featuresTurnedOffStayOff() {
        val phone = Phone(AppSettings(deviceAddress = "AA", earDetection = false, conversationDucking = false))
        val pods = phone.pods
        pods.takeOutOfCase(); pods.putIn()
        phone.audioConnects()
        phone.player.playing = true
        pods.takeOut(leftBud = true)
        assertTrue(phone.player.playing)
        val vol = phone.player.volume
        phone.clock.advance(30_000); pods.startTalking()
        assertEquals(vol, phone.player.volume)
    }

    @Test fun linkDropsMidConversationRestoresVolume() {
        val phone = Phone()
        val pods = phone.pods
        pods.takeOutOfCase(); pods.putIn()
        phone.audioConnects()
        phone.player.playing = true
        val vol = phone.player.volume
        phone.clock.advance(30_000); pods.startTalking()
        assertTrue(phone.player.volume < vol)
        phone.audioDisconnects()
        assertEquals(vol, phone.player.volume)
    }

    @Test fun reconnectAfterAppRestartUsesCachedBatteryWithoutFakeCharging() {
        val first = Phone()
        first.pods.takeOutOfCase(); first.pods.putIn()
        first.audioConnects()
        first.pods.putBackInCase()
        first.audioDisconnects()
        val cached = first.store.snapshot

        // Process restarts: widgets show the cached reading straight away.
        val again = Phone().apply { store.snapshot = cached }
        val restarted = app.pods.state.PodsRepository(again.store, now = again.clock.fn, logcat = {})
        assertEquals(BatterySource.CACHED, restarted.state.value.battery.source)
        assertTrue(restarted.state.value.battery.left!!.charging)
        // Once a live link is up, cached "charging" isn't trusted.
        restarted.setAapReady(true)
        assertFalse(restarted.state.value.battery.left!!.charging)
    }

    @Test fun lowBatteryIsReportedPerBud() {
        val phone = Phone()
        val pods = phone.pods
        pods.left = 15; pods.right = 40
        pods.takeOutOfCase(); pods.putIn()
        phone.audioConnects()
        val b = phone.repo.state.value.battery
        assertEquals(15, b.headline)
        assertEquals(2, budGroups(b.left, b.right).size) // too far apart to combine
    }
}
