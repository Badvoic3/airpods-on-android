package app.pods

import app.pods.presence.NearbyBatteryTracker
import app.pods.service.PopupReason
import app.pods.sim.FakeAirPods
import app.pods.sim.FakeClock
import app.pods.sim.MemoryStore
import app.pods.sim.charging
import app.pods.sim.encryptedAdvert
import app.pods.state.BatterySource
import app.pods.state.Level
import app.pods.state.Link
import app.pods.state.PodsRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NearbyBatteryTrackerTest {
    private val clock = FakeClock()
    private val store = MemoryStore()
    private val repo = PodsRepository(store, now = clock.fn, logcat = {})
    private val popups = mutableListOf<PopupReason>()
    private var screenOn = true
    private val tracker = NearbyBatteryTracker(store, repo, {}, { popups += it }, { screenOn }, clock.fn)
    private val pods = FakeAirPods()

    private fun withKeys() { store.irk = pods.irk; store.encKey = pods.enc }

    @Test fun decryptsOurAirPodsBattery() {
        withKeys()
        tracker.onRaw(encryptedAdvert(pods.enc, charging(66), charging(62), 100), "D0:00:00:00:00:01", -60)
        val b = repo.state.value.battery
        assertEquals(Level(66, true), b.left)
        assertEquals(Level(62, true), b.right)
        assertEquals(Level(100, false), b.case)
        assertEquals(BatterySource.NEARBY, b.source)
        assertEquals(Link.NEARBY, repo.state.value.link)
    }

    @Test fun strangersAirPodsAreIgnored() {
        withKeys()
        val someoneElse = ByteArray(16) { 0x77 }
        tracker.onRaw(encryptedAdvert(someoneElse, 10, 10, 10), "D0:00:00:00:00:02", -40)
        assertTrue(repo.state.value.battery.isEmpty)
    }

    @Test fun withoutKeysEncryptedAdvertsAreIgnored() {
        tracker.onRaw(encryptedAdvert(pods.enc, 50, 50, 50), "D0:00:00:00:00:01", -40)
        assertTrue(repo.state.value.battery.isEmpty)
    }

    @Test fun nonProximityAndEmptyDataIgnored() {
        withKeys()
        tracker.onRaw(ByteArray(0), "x", -40)
        tracker.onRaw(byteArrayOf(0x10, 0x05, 0x01), "x", -40)
        assertTrue(repo.state.value.battery.isEmpty)
    }

    @Test fun lidOpenAfterQuietSpellShowsPopupOnce() {
        withKeys()
        tracker.onRaw(encryptedAdvert(pods.enc, 50, 50, 90), "a", -50)
        assertEquals(listOf(PopupReason.LID_OPENED), popups)
        clock.advance(2_000)
        tracker.onRaw(encryptedAdvert(pods.enc, 50, 50, 89), "a", -50)
        assertEquals(1, popups.size) // continuous adverts: no repeat
        clock.advance(25_000)
        tracker.onRaw(encryptedAdvert(pods.enc, 50, 50, 89), "a", -50)
        assertEquals(2, popups.size) // closed and reopened after a quiet spell
    }

    @Test fun noPopupWithScreenOffOrWhenConnected() {
        withKeys()
        screenOn = false
        tracker.onRaw(encryptedAdvert(pods.enc, 50, 50, 90), "a", -50)
        screenOn = true
        repo.setLink(Link.CONNECTED)
        clock.advance(30_000)
        tracker.onRaw(encryptedAdvert(pods.enc, 50, 50, 90), "a", -50)
        assertEquals(emptyList<PopupReason>(), popups)
    }

    @Test fun popupCooldownIsFifteenSeconds() {
        withKeys()
        tracker.onRaw(encryptedAdvert(pods.enc, 50, 50, 90), "a", -50)
        clock.advance(21_000)
        tracker.onRaw(encryptedAdvert(pods.enc, 50, 50, 90), "a", -50)
        assertEquals(2, popups.size)
        clock.advance(10_000) // gap < 20 s: not a reappearance
        tracker.onRaw(encryptedAdvert(pods.enc, 50, 50, 90), "a", -50)
        assertEquals(2, popups.size)
    }

    @Test fun unknownBudLevelKeepsPreviousValue() {
        withKeys()
        tracker.onRaw(encryptedAdvert(pods.enc, 40, 41, 90), "a", -50)
        tracker.onRaw(encryptedAdvert(pods.enc, 0xFF, 0xFF, 88), "a", -50) // buds in ears: not reported
        val b = repo.state.value.battery
        assertEquals(40, b.left?.percent)
        assertEquals(88, b.case?.percent)
    }
}
