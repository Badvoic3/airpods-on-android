package app.pods

import app.pods.aap.AapParser
import app.pods.aap.NoiseMode
import app.pods.aap.toHex
import app.pods.service.AapSession
import app.pods.service.PopupReason
import app.pods.sim.FakeClock
import app.pods.sim.FakePlayer
import app.pods.sim.Incoming
import app.pods.sim.MemoryStore
import app.pods.state.Link
import app.pods.state.PodsRepository
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AapSessionTest {
    private val clock = FakeClock()
    private val store = MemoryStore()
    private val repo = PodsRepository(store, now = clock.fn, logcat = {})
    private val player = FakePlayer(playing = true)
    private val sent = mutableListOf<String>()
    private val popups = mutableListOf<PopupReason>()
    private val session = AapSession(repo, store, player, { sent += it.toHex() }, { popups += it }, clock.fn)

    @Test fun claimsOwnershipAndAsksForEventsOnlyWhenAudioIsHere() {
        session.onOpened(audioConnected = true)
        assertTrue(sent.contains("04 00 04 00 09 00 06 01 00 00 00"))
        assertTrue(sent.contains("04 00 04 00 0F 00 FF FF FF FF"))
        sent.clear()
        session.onOpened(audioConnected = false)
        assertFalse(sent.contains("04 00 04 00 09 00 06 01 00 00 00"))
    }

    @Test fun asksForProximityKeysOnlyUntilStored() {
        session.onOpened(true)
        assertTrue(sent.contains("04 00 04 00 30 00 01 00"))
        assertTrue(sent.contains("04 00 04 00 30 00 04 00"))
        session.handle(AapParser.parse(Incoming.proximityKey(0x01, ByteArray(16) { 1 })))
        session.handle(AapParser.parse(Incoming.proximityKey(0x04, ByteArray(16) { 4 })))
        assertArrayEquals(ByteArray(16) { 4 }, store.encKey)
        sent.clear()
        session.onOpened(true)
        assertFalse(sent.any { it.startsWith("04 00 04 00 30") })
    }

    @Test fun sendsTheUsersSwitchBetweenModes() {
        store.update { it.copy(cycleModes = setOf(NoiseMode.NOISE_CANCELLATION, NoiseMode.TRANSPARENCY)) }
        session.onOpened(true)
        assertTrue(sent.contains("04 00 04 00 09 00 1A 06 00 00 00"))
    }

    @Test fun batteryPopupOncePerConnection() {
        repo.setLink(Link.CONNECTED)
        repeat(3) { session.handle(AapParser.parse(Incoming.battery(0x02 to (50 to Incoming.DISCHARGING)))) }
        assertEquals(listOf(PopupReason.CONNECTED), popups)
    }

    @Test fun noPopupWhileStillConnecting() {
        repo.setLink(Link.CONNECTING)
        session.handle(AapParser.parse(Incoming.battery(0x02 to (50 to Incoming.DISCHARGING))))
        assertEquals(emptyList<PopupReason>(), popups)
    }

    @Test fun earAndConversationReachTheirControllers() {
        session.handle(AapParser.parse(Incoming.ear(0x00, 0x00)))
        session.handle(AapParser.parse(Incoming.ear(0x01, 0x00)))
        assertEquals(listOf("pause"), player.events)
        player.playing = true
        session.handle(AapParser.parse(Incoming.conversation(0x01)))
        assertEquals(3, player.volume)
        session.onClosed()
        assertEquals(12, player.volume) // link loss gives the volume back
    }

    @Test fun bleOnlyFallbackUsesAdvertEarFlagsWhenConnected() {
        repo.setLink(Link.CONNECTED)
        val both = app.pods.aap.ProximityAdvert.parse(app.pods.sim.hex("07 19 01 27 20 2A 78 4A 08 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00"))!!
        val oneOut = both.copy(leftInEar = false)
        session.onAdvertWithoutAap(both)
        session.onAdvertWithoutAap(oneOut)
        assertEquals(listOf("pause"), player.events)
    }
}
