package app.pods

import app.pods.aap.EarState.IN_CASE
import app.pods.aap.EarState.IN_EAR
import app.pods.aap.EarState.OUT_OF_EAR
import app.pods.media.EarDetectionController
import app.pods.sim.FakeClock
import app.pods.sim.FakePlayer
import org.junit.Assert.assertEquals
import org.junit.Test

class EarDetectionTest {
    private val clock = FakeClock()
    private val player = FakePlayer(playing = true)
    private var enabled = true
    private var resume = true
    private val ear = EarDetectionController(player, { enabled }, { resume }, now = clock.fn)

    private fun start() = ear.onEarState(IN_EAR, IN_EAR)

    @Test fun firstReportOnlySetsBaseline() {
        ear.onEarState(OUT_OF_EAR, OUT_OF_EAR)
        assertEquals(emptyList<String>(), player.events)
    }

    @Test fun oneOutPausesAndBackInResumes() {
        start()
        ear.onEarState(IN_EAR, OUT_OF_EAR)
        ear.onEarState(IN_EAR, IN_EAR)
        assertEquals(listOf("pause", "play"), player.events)
    }

    @Test fun bothOutPausesOnceAndBothBackResumes() {
        start()
        ear.onEarState(IN_EAR, OUT_OF_EAR)
        ear.onEarState(OUT_OF_EAR, OUT_OF_EAR)
        ear.onEarState(IN_EAR, OUT_OF_EAR)
        assertEquals(listOf("pause"), player.events) // one bud back isn't enough when two were in
        ear.onEarState(IN_EAR, IN_EAR)
        assertEquals(listOf("pause", "play"), player.events)
    }

    @Test fun listeningWithOneBudThenTakingItOut() {
        ear.onEarState(IN_EAR, IN_CASE)
        ear.onEarState(OUT_OF_EAR, IN_CASE)
        ear.onEarState(IN_EAR, IN_CASE)
        assertEquals(listOf("pause", "play"), player.events)
    }

    @Test fun nothingPlayingMeansNothingToPauseOrResume() {
        player.playing = false
        start()
        ear.onEarState(OUT_OF_EAR, IN_EAR)
        ear.onEarState(IN_EAR, IN_EAR)
        assertEquals(emptyList<String>(), player.events)
    }

    @Test fun noResumeAfterThreeMinutes() {
        start()
        ear.onEarState(OUT_OF_EAR, IN_EAR)
        clock.advance(3 * 60_000L + 1)
        ear.onEarState(IN_EAR, IN_EAR)
        assertEquals(listOf("pause"), player.events)
    }

    @Test fun resumeSettingOffOnlyPauses() {
        resume = false
        start()
        ear.onEarState(OUT_OF_EAR, IN_EAR)
        ear.onEarState(IN_EAR, IN_EAR)
        assertEquals(listOf("pause"), player.events)
    }

    @Test fun featureOffDoesNothing() {
        enabled = false
        start()
        ear.onEarState(OUT_OF_EAR, IN_EAR)
        assertEquals(emptyList<String>(), player.events)
    }

    @Test fun userAlreadyPressedPlayIsNotPlayedTwice() {
        start()
        ear.onEarState(OUT_OF_EAR, IN_EAR)
        player.play() // user resumed by hand while one bud was out
        ear.onEarState(IN_EAR, IN_EAR)
        assertEquals(listOf("pause", "play"), player.events)
    }

    @Test fun resetForgetsPendingResume() {
        start()
        ear.onEarState(OUT_OF_EAR, IN_EAR)
        ear.reset()
        ear.onEarState(OUT_OF_EAR, IN_EAR)
        ear.onEarState(IN_EAR, IN_EAR)
        assertEquals(listOf("pause"), player.events)
    }

    @Test fun repeatedIdenticalReportsAreIgnored() {
        start()
        repeat(5) { ear.onEarState(IN_EAR, IN_EAR) }
        assertEquals(emptyList<String>(), player.events)
    }
}
