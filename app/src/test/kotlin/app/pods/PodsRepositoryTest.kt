package app.pods

import app.pods.aap.AapMessage
import app.pods.aap.AapParser
import app.pods.aap.BatteryReading
import app.pods.aap.ControlCommand
import app.pods.aap.NoiseMode
import app.pods.aap.PodsModel
import app.pods.data.AppSettings
import app.pods.sim.FakeClock
import app.pods.sim.Incoming
import app.pods.sim.MemoryStore
import app.pods.state.BatterySource
import app.pods.state.Level
import app.pods.state.Link
import app.pods.state.PodsRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PodsRepositoryTest {
    private val clock = FakeClock()
    private val store = MemoryStore()
    private fun repo() = PodsRepository(store, now = clock.fn, logcat = {})
    private fun PodsRepository.feed(p: ByteArray) = onAap(AapParser.parse(p))

    @Test fun notSetUpUntilAirPodsChosen() {
        val r = PodsRepository(MemoryStore(AppSettings()), now = clock.fn, logcat = {})
        assertEquals(Link.NOT_SET_UP, r.state.value.link)
        assertEquals(Link.AWAY, repo().state.value.link)
    }

    @Test fun exactBatteryFromAap() {
        val r = repo()
        r.feed(Incoming.battery(0x02 to (100 to Incoming.DISCHARGING), 0x04 to (90 to Incoming.CHARGING), 0x08 to (45 to Incoming.DISCHARGING)))
        val b = r.state.value.battery
        assertEquals(Level(90, true), b.left)
        assertEquals(Level(100, false), b.right)
        assertEquals(Level(45, false), b.case)
        assertEquals(BatterySource.EXACT, b.source)
        assertEquals(90, b.headline)
    }

    @Test fun caseKeepsLastLevelWhenBothBudsLeaveIt() {
        val r = repo()
        r.feed(Incoming.battery(0x08 to (64 to Incoming.CHARGING)))
        r.feed(Incoming.battery(0x08 to (0 to Incoming.DISCONNECTED)))
        assertEquals(Level(64, false), r.state.value.battery.case)
    }

    @Test fun budMissingFromPacketKeepsItsLevelButDisconnectedClearsIt() {
        val r = repo()
        r.feed(Incoming.battery(0x02 to (50 to Incoming.DISCHARGING), 0x04 to (60 to Incoming.DISCHARGING)))
        r.feed(Incoming.battery(0x02 to (49 to Incoming.DISCHARGING)))
        assertEquals(60, r.state.value.battery.left?.percent)
        r.feed(Incoming.battery(0x02 to (49 to Incoming.DISCHARGING), 0x04 to (0 to Incoming.DISCONNECTED)))
        assertNull(r.state.value.battery.left)
    }

    @Test fun staleChargingFromCacheIsClearedWhenLinkIsLive() {
        store.snapshot = "70c,72c,90c,${clock.t}"
        val r = repo()
        assertTrue(r.state.value.battery.left!!.charging)
        r.setAapReady(true)
        assertFalse(r.state.value.battery.left!!.charging)
        assertFalse(r.state.value.battery.right!!.charging)
        assertTrue(r.state.value.battery.case!!.charging) // case really may be charging
    }

    @Test fun snapshotRoundTrip() {
        val r = repo()
        r.feed(Incoming.battery(0x02 to (55 to Incoming.DISCHARGING), 0x04 to (56 to Incoming.CHARGING), 0x08 to (80 to Incoming.DISCHARGING)))
        r.persistSnapshot()
        val restored = repo().state.value.battery
        assertEquals(Level(56, true), restored.left)
        assertEquals(Level(55, false), restored.right)
        assertEquals(Level(80, false), restored.case)
        assertEquals(BatterySource.CACHED, restored.source)
    }

    @Test fun corruptSnapshotIsIgnored() {
        store.snapshot = "garbage"
        assertTrue(repo().state.value.battery.isEmpty)
    }

    @Test fun nearbyBatteryWhileAwayAndExpiry() {
        val r = repo()
        r.onNearbyBattery(BatteryReading(70, false), BatteryReading(72, false), BatteryReading(100, true))
        assertEquals(Link.NEARBY, r.state.value.link)
        assertEquals(BatterySource.NEARBY, r.state.value.battery.source)
        clock.advance(4 * 60_000L); r.expireNearby()
        assertEquals(Link.NEARBY, r.state.value.link)
        clock.advance(2 * 60_000L); r.expireNearby()
        assertEquals(Link.AWAY, r.state.value.link)
    }

    @Test fun nearbyNeverOverridesLiveExactBattery() {
        val r = repo()
        r.setLink(Link.CONNECTED); r.setAapReady(true)
        r.feed(Incoming.battery(0x02 to (55 to Incoming.DISCHARGING), 0x04 to (56 to Incoming.DISCHARGING)))
        r.onNearbyBattery(BatteryReading(10, false), BatteryReading(10, false), null)
        assertEquals(56, r.state.value.battery.left?.percent)
    }

    @Test fun controlEchoUpdatesModeAndSettings() {
        val r = repo()
        r.feed(Incoming.control(0x0D, 0x04))
        r.feed(Incoming.control(0x28, 0x02))
        assertEquals(NoiseMode.ADAPTIVE, r.state.value.noiseMode)
        assertEquals(0x02, r.state.value.control(ControlCommand.CONVERSATION_DETECT.id))
        r.optimisticControl(ControlCommand.LISTENING_MODE, NoiseMode.OFF.code)
        assertEquals(NoiseMode.OFF, r.state.value.noiseMode)
    }

    @Test fun metadataSetsNameAndModel() {
        val r = repo()
        r.feed(Incoming.metadata("Sam’s AirPods Pro", "A3064"))
        assertEquals("Sam’s AirPods Pro", r.state.value.name)
        assertEquals(PodsModel.AIRPODS_PRO_3, r.state.value.model)
    }

    @Test fun losingLinkDropsControlReadiness() {
        val r = repo()
        r.setLink(Link.CONNECTED); r.setAapReady(true)
        assertTrue(r.state.value.canControl)
        r.setLink(Link.NEARBY)
        assertFalse(r.state.value.canControl)
    }

    @Test fun logKeepsLast200Lines() {
        val r = repo()
        repeat(250) { r.log("line $it") }
        assertEquals(200, r.log.value.size)
        assertEquals(250L, r.logTotal)
        assertEquals(3, r.logsSince(247).size)
    }

    @Test fun garbagePacketsChangeNothing() {
        val r = repo()
        val before = r.state.value
        r.onAap(AapMessage.Unknown(byteArrayOf(1, 2, 3)))
        r.feed(byteArrayOf(0x04, 0x00, 0x04, 0x00, 0x04, 0x00, 0x05))
        assertEquals(before, r.state.value)
    }
}
