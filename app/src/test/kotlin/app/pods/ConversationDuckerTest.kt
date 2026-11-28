package app.pods

import app.pods.aap.NoiseMode
import app.pods.aap.SpeechLevel
import app.pods.media.ConversationDucker
import app.pods.sim.FakeClock
import app.pods.sim.FakePlayer
import org.junit.Assert.assertEquals
import org.junit.Test

class ConversationDuckerTest {
    private val clock = FakeClock()
    private val player = FakePlayer(playing = true, volume = 12)
    private var enabled = true
    private val ducker = ConversationDucker(player, { enabled }, now = clock.fn)

    private val anc = NoiseMode.NOISE_CANCELLATION.code
    private val transparency = NoiseMode.TRANSPARENCY.code

    @Test fun pro2SpeechLevelsDuckAndRestore() {
        ducker.onSpeech(SpeechLevel.STARTED_SPEAKING)
        assertEquals(3, player.volume)
        ducker.onSpeech(SpeechLevel.STILL_SPEAKING)
        assertEquals(3, player.volume)
        ducker.onSpeech(SpeechLevel.STOPPED_SPEAKING)
        assertEquals(12, player.volume)
    }

    @Test fun pro3TransparencySwitchDucksAndSwitchBackRestores() {
        ducker.onSpeech(SpeechLevel.NORMAL) // 4B 08
        clock.advance(1_000)
        ducker.onModeChange(transparency)
        ducker.onSpeech(SpeechLevel.NORMAL) // 4B 09 right after must not undo it
        assertEquals(3, player.volume)
        clock.advance(10_000)
        ducker.onSpeech(SpeechLevel.NORMAL)
        clock.advance(1_000)
        ducker.onModeChange(anc)
        assertEquals(12, player.volume)
    }

    @Test fun stemPressToTransparencyIsNotSpeech() {
        ducker.onModeChange(transparency)
        assertEquals(12, player.volume)
    }

    @Test fun stemPressRightAfterAConversationIsNotSpeech() {
        ducker.onSpeech(SpeechLevel.NORMAL); ducker.onModeChange(transparency); ducker.onSpeech(SpeechLevel.NORMAL)
        clock.advance(5_000)
        ducker.onSpeech(SpeechLevel.NORMAL); ducker.onModeChange(anc); ducker.onSpeech(SpeechLevel.NORMAL)
        assertEquals(12, player.volume)
        clock.advance(600) // the trailing 0x4B must not arm the next switch
        ducker.onModeChange(transparency)
        assertEquals(12, player.volume)
    }

    @Test fun staleSignalIsNotSpeech() {
        ducker.onSpeech(SpeechLevel.NORMAL)
        clock.advance(10_000)
        ducker.onModeChange(transparency)
        assertEquals(12, player.volume)
    }

    @Test fun disabledOrNotPlayingDoesNothing() {
        enabled = false
        ducker.onSpeech(SpeechLevel.STARTED_SPEAKING)
        assertEquals(12, player.volume)
        enabled = true
        player.playing = false
        ducker.onSpeech(SpeechLevel.STARTED_SPEAKING)
        assertEquals(12, player.volume)
    }

    @Test fun veryLowVolumeIsLeftAlone() {
        player.volume = 1
        ducker.onSpeech(SpeechLevel.STARTED_SPEAKING)
        assertEquals(1, player.volume)
        ducker.onSpeech(SpeechLevel.STOPPED_SPEAKING)
        assertEquals(1, player.volume)
    }

    @Test fun neverDucksTwice() {
        ducker.onSpeech(SpeechLevel.STARTED_SPEAKING)
        ducker.onSpeech(SpeechLevel.STARTED_SPEAKING)
        ducker.restore()
        assertEquals(12, player.volume)
    }

    @Test fun restoreWithoutDuckIsHarmless() {
        player.volume = 7
        ducker.restore()
        assertEquals(7, player.volume)
    }
}
