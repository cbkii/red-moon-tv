/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.jmstudios.redmoon.tv

import android.view.WindowManager.LayoutParams
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class TvFilterMathTest {
    // Unpremultiplied ARGB over a white test patch, including the residual source.
    private fun white(c: Int, shift: Int): Int {
        val a = c ushr 24
        return 255 - a + (((c ushr shift) and 255) * a + 127) / 255
    }
    @Test fun warmerNeverAddsBlueOrGreen() {
        for (strength in 0..100) {
            var b = 255
            var g = 255
            for (k in 6500 downTo 1000 step 10) {
                val c = TvFilterMath.argb(k, strength, 0, false)
                assertTrue(white(c, 0) in 0..b)
                assertTrue(white(c, 8) in 0..g)
                assertTrue(white(c, 16) in 0..255)
                assertEquals(0, c and 255)
                b = white(c, 0)
                g = white(c, 8)
            }
        }
    }
    @Test fun strengthAndNeutralEndpoints() {
        for (k in 1000..6500 step 100) {
            var g = 255
            var b = 255
            for (s in 0..100) {
                val colour = TvFilterMath.argb(k, s, 0, false)
                assertTrue(white(colour, 8) <= g && white(colour, 0) <= b)
                g = white(colour, 8); b = white(colour, 0)
            }
        }
        assertEquals(0, TvFilterMath.argb(6500, 100, 0, false))
        assertEquals(0, TvFilterMath.argb(1000, 0, 0, false))
    }
    @Test fun dimIsNeutralAndBoundedEvenWithDarkroom() {
        var previous = -1
        for (d in 0..100) {
            val alpha = TvFilterMath.dimAlpha(d)
            assertTrue(alpha > previous)
            previous = alpha
            assertEquals(alpha shl 24, TvFilterMath.argb(6500, 99, d, false))
            for (strength in 0..100) for (red in listOf(true, false)) {
                val c = TvFilterMath.argb(1000, strength, d, red)
                assertTrue(c ushr 24 in alpha..204)
                assertTrue(white(c, 0) >= 51)
            }
        }
        val red = TvFilterMath.argb(6500, 0, 0, true)
        assertTrue(white(red, 16) > 2 * white(red, 8))
        assertTrue(white(red, 8) <= 55 && white(red, 0) <= 55)
    }
    @Test fun preferenceRoundTripAndCorruption() {
        for (value in listOf(Comfort(1000, 0, false), Comfort(1900, 65, true), Comfort(6500, 100, false)))
            assertEquals(value, Comfort.decode(value.encode()))
        for (bad in listOf(null, "0,0,1", "5000,101,0", "1234,4", "1000,50,true"))
            assertEquals(Comfort(1000, 0, false), Comfort.decode(bad, 5))
    }
    @Test fun remoteWindowPassesThroughInput() {
        for (flag in listOf(LayoutParams.FLAG_NOT_FOCUSABLE, LayoutParams.FLAG_NOT_TOUCHABLE,
            LayoutParams.FLAG_LAYOUT_IN_SCREEN, LayoutParams.FLAG_LAYOUT_NO_LIMITS))
            assertEquals(flag, TvFilterMath.FLAGS and flag)
    }
    @Test fun independentWindowsAndFade() {
        val utc = ZoneOffset.UTC
        fun active(start: Int, end: Int, hour: Int) = DailyWindow(start * 60, end * 60)
            .at(Instant.EPOCH.plusSeconds(hour * 3600L), utc).first
        assertTrue(active(8, 16, 8))
        assertFalse(active(8, 16, 16))
        assertTrue(active(19, 6, 23))
        assertTrue(active(19, 6, 0))
        assertFalse(active(19, 6, 6))
        assertFalse(active(19, 6, 12))
        val fade = WarmthTransition(WarmthState(10, 0), WarmthState(10, 80), 60000)
        assertEquals(0, fade.valueAt(0).strength)
        assertEquals(40, fade.valueAt(30000).strength)
        assertEquals(80, fade.valueAt(70000).strength)
    }
}
