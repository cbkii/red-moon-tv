/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.jmstudios.redmoon.tv

import org.junit.Assert.*
import org.junit.Test

class WarmthWindowPolicyTest {
    @Test fun scalingIsConfinedToMeasuredConfiguration() {
        val a4 = WarmthWindowPolicy.FIRMWARE
        assertTrue(WarmthWindowPolicy.scale(a4, 1920, 1080))
        assertFalse(WarmthWindowPolicy.scale(a4, 3840, 2160))
        assertFalse(WarmthWindowPolicy.scale(a4, 1080, 1920))
        assertFalse(WarmthWindowPolicy.scale("other", 1920, 1080))
    }
    @Test fun pendingAndHealthyWindowsSurviveReconciliation() {
        assertFalse(WarmthWindowPolicy.repair(true, false, 100L, 101L))
        for (tick in 1..20) assertFalse(WarmthWindowPolicy.repair(true, true, 100L, tick * 60000L))
        assertTrue(WarmthWindowPolicy.repair(true, false, 100L, 60100L))
        assertTrue(WarmthWindowPolicy.repair(true, false, null, 60100L))
        assertFalse(WarmthWindowPolicy.repair(false, false, null, 60100L))
    }
    @Test fun positiveLinkedSettingsNeverFadeThroughZero() {
        val fade = WarmthTransition(WarmthState(5, 30), WarmthState(5, 2), 888000)
        var time = 0L
        while (time < fade.duration) {
            assertTrue(fade.valueAt(time).strength in 2..30)
            time += fade.nextDelay(time)
        }
        assertEquals(2, fade.valueAt(time).strength)
    }
}
