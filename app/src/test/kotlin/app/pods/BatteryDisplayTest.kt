package app.pods

import app.pods.aap.NoiseMode
import app.pods.service.cycleOrder
import app.pods.service.nextMode
import app.pods.state.Level
import app.pods.ui.components.BudSlot
import app.pods.ui.components.RingGeometry
import app.pods.ui.components.budGroups
import app.pods.ui.components.describe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryDisplayTest {
    private fun lv(p: Int, c: Boolean = false) = Level(p, c)

    @Test fun sameStateBudsShareOneRingShowingTheLower() {
        assertEquals(listOf(BudSlot.BOTH to lv(78)), budGroups(lv(80), lv(78)))
        assertEquals(listOf(BudSlot.BOTH to lv(95, true)), budGroups(lv(95, true), lv(100, true)))
    }

    @Test fun differentChargingStatesSplit() {
        assertEquals(listOf(BudSlot.LEFT to lv(60, true), BudSlot.RIGHT to lv(60)), budGroups(lv(60, true), lv(60)))
    }

    @Test fun moreThanFivePercentApartSplits() {
        assertEquals(2, budGroups(lv(80), lv(74)).size)
        assertEquals(1, budGroups(lv(80), lv(75)).size)
    }

    @Test fun onlyOneBudInUseShowsJustThatOne() {
        assertEquals(listOf(BudSlot.RIGHT to lv(40)), budGroups(null, lv(40)))
        assertEquals(listOf(BudSlot.LEFT to lv(40)), budGroups(lv(40), null))
    }

    @Test fun nothingKnownShowsOneEmptyRing() {
        assertEquals(listOf(BudSlot.BOTH to null), budGroups(null, null))
    }

    @Test fun ringArcCoversExactlyThePercentageFromTwelveOClock() {
        assertNull(RingGeometry.arc(0f))
        assertEquals(-90f to 180f, RingGeometry.arc(0.5f))
        assertEquals(-90f to 360f, RingGeometry.arc(1.4f))
    }

    @Test fun boltSitsAcrossTheRingAtTwelveOClock() {
        val pts = RingGeometry.bolt(cx = 100f, cy = 100f, rm = 50f, stroke = 10f)
        val ys = pts.filterIndexed { i, _ -> i % 2 == 1 }
        val xs = pts.filterIndexed { i, _ -> i % 2 == 0 }
        assertEquals(40f, ys.min(), 0.01f) // one stroke above the centre line
        assertEquals(60f, ys.max(), 0.01f) // one stroke below it
        assertTrue(xs.all { it in 93f..107f })
        assertTrue(RingGeometry.outerDiameter(110f) < 110f)
    }

    @Test fun accessibleDescriptions() {
        assertEquals("Left 40 percent, charging", describe("Left", lv(40, true)))
        assertEquals("Case battery unavailable", describe("Case", null))
    }

    @Test fun modeCycleSkipsWhatTheUserLeftOut() {
        val noAdaptive = setOf(NoiseMode.NOISE_CANCELLATION, NoiseMode.TRANSPARENCY)
        assertEquals(listOf(NoiseMode.TRANSPARENCY, NoiseMode.NOISE_CANCELLATION), cycleOrder(noAdaptive))
        assertEquals(NoiseMode.NOISE_CANCELLATION, nextMode(NoiseMode.TRANSPARENCY, noAdaptive))
        assertEquals(NoiseMode.TRANSPARENCY, nextMode(NoiseMode.NOISE_CANCELLATION, noAdaptive))
        assertEquals(NoiseMode.TRANSPARENCY, nextMode(NoiseMode.ADAPTIVE, noAdaptive)) // current not in set
        assertEquals(NoiseMode.TRANSPARENCY, nextMode(null, noAdaptive))
    }

    @Test fun maskRoundTripsForEveryCombination() {
        val all = NoiseMode.entries
        for (bits in 1 until (1 shl all.size)) {
            val set = all.filterIndexed { i, _ -> bits and (1 shl i) != 0 }.toSet()
            assertEquals(set, NoiseMode.cycleFromMask(NoiseMode.maskOf(set)))
        }
    }
}
