/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.jmstudios.redmoon.tv

import org.junit.Assert.*
import org.junit.Test

class DisplayContinuityTest {
    private val policy = BrightnessPolicy.defaults()

    @Test fun dayAndDimHaveNoEntryStepEvenWithASingleValueBand() {
        for ((index, current, target) in listOf(Triple(0, 1, 70), Triple(2, 30, 1))) {
            val fade = BrightnessFade(policy, policy.settings[index].copy(level = target), current, 600000L)
            assertEquals(current, fade.valueAt(0))
            assertTrue(fade.valueAt(300000) in 2..(maxOf(current, target) - 1))
            assertEquals(target, fade.valueAt(600000))
        }
    }

    @Test fun restartRebasesOnSeventeenAndKeepsTheDeadline() {
        val dim = policy.settings[2].copy(level = 1)
        val duration = FadeClock.remaining(131000, 888000, 888000)
        val writes = mutableListOf<Int>()
        var now = 0L
        val session = TransitionSession(BrightnessFade(policy, dim, 17, duration), 17, { now }, { false }) { writes.add(it) }
        assertTrue(session.tick())
        assertTrue(writes.isEmpty())
        now = 378500
        assertTrue(session.tick())
        assertEquals(listOf(9), writes)
        now = 757000
        assertFalse(session.tick())
        assertEquals(listOf(9, 1), writes)
        assertEquals(0L, FadeClock.remaining(10, 500, 0))
        assertEquals(60000L, FadeClock.remaining(10, 0, 60000))
        assertEquals(35000L, FadeClock.remaining(59999, 60000, 60000, 70))
    }

    @Test fun warmthUsesOnlyMatchingLivePaths() {
        val target = WarmthState(5, 30)
        val saved = "dim|1000|5|10"
        assertEquals(WarmthState(5, 20) to 444000L, FadeClock.warmth(saved, "dim", 445000, 888000, target))
        assertNull(FadeClock.warmth(saved, "day", 445000, 888000, target))
        assertNull(FadeClock.warmth(saved, "dim", 889000, 888000, target))
        assertNull(FadeClock.warmth(saved, "dim", 999, 888000, target))
    }

    @Test fun nativePreparationKeepsSoftwareUntilTheHandoff() {
        assertFalse(suppressSoftwareTint(false, false, 0))
        assertTrue(suppressSoftwareTint(true, false, 0))
        assertTrue(suppressSoftwareTint(false, false, -5))
        assertTrue(suppressSoftwareTint(false, true, 0))
    }

    @Test fun restoredComfortRemainsPresentThroughoutWarmthRecovery() {
        val options = Comfort.decode("1000,50,0", 5)
        val path = "custom|1000|5|30"
        val target = WarmthState(5, 0)
        for ((now, alpha) in listOf(1000L to 126, 19000L to 108, 36999L to 89)) {
            val state = requireNotNull(FadeClock.warmth(path, "custom", now, 36000, target)).first
            val colour = TvFilterMath.argb(options.kelvin, state.strength, options.dim, options.darkroom)
            assertEquals(alpha, colour ushr 24)
        }
    }

    @Test fun enforcementDoesNotFightAnotherWriter() {
        val guard = EnforcementGuard()
        assertTrue(guard.allow(0))
        assertFalse(guard.allow(6000))
        guard.observed(59000)
        assertFalse(guard.allow(60000))
        assertFalse(guard.allow(121000))
        guard.observed(122000)
        assertTrue(guard.allow(123000))
        guard.reset()
        assertTrue(guard.allow(124000))
    }
}
