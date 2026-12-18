/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.jmstudios.redmoon.tv

import android.view.WindowManager.LayoutParams
import kotlin.math.roundToInt

/** One premultiplied-equivalent source-over layer. Kelvin is a control scale, not panel calibration. */
internal object TvFilterMath {
    const val FLAGS = LayoutParams.FLAG_NOT_TOUCHABLE or LayoutParams.FLAG_NOT_FOCUSABLE or
        LayoutParams.FLAG_LAYOUT_NO_LIMITS or LayoutParams.FLAG_LAYOUT_IN_SCREEN
    const val MAX_ALPHA = 204 // At least 51/255 of source contrast remains.
    fun dimAlpha(percent: Int) = (percent.coerceIn(0, 100) * 1.78).roundToInt()
    fun kelvin(old: Int) = (500 + old.coerceIn(0, 100) * 30).coerceAtLeast(1000)
    fun blueReduction(kelvin: Int, strength: Int): Int =
        ((6500 - kelvin.coerceIn(1000, 6500)) * strength.coerceIn(0, 100) / 5500.0).roundToInt()

    /** Packed ARGB, with no additive blue. Neutral and zero strength are transparent. */
    fun argb(kelvin: Int, strength: Int, dim: Int, darkroom: Boolean): Int {
        val k = kelvin.coerceIn(1000, 6500)
        val a = if (darkroom) 201 else (1.91 * blueReduction(k, strength)).roundToInt()
        val d = dimAlpha(dim)
        val alpha = (d + a * (255 - d) / 255.0).roundToInt().coerceAtMost(MAX_ALPHA)
        if (alpha == 0) return 0
        val red = if (darkroom) 104 else 255
        val green = if (darkroom) 0 else (25 + (k - 1000).coerceAtMost(1000) * 0.108).roundToInt()
        fun channel(value: Int) = (value * a * (255 - d) / (255.0 * alpha)).roundToInt().coerceIn(0, 255)
        return (alpha shl 24) or (channel(red) shl 16) or (channel(green) shl 8)
    }
}

internal data class Comfort(val kelvin: Int, val dim: Int, val darkroom: Boolean) {
    init { require(kelvin in 1000..6500 && dim in 0..100) }
    val independent get() = dim != 0 || darkroom
    fun encode() = "$kelvin,$dim,${if (darkroom) 1 else 0}"
    companion object {
        const val KEY = "tv-comfort-v1"
        fun decode(raw: String?, old: Int = 40): Comfort {
            val fallback = Comfort(TvFilterMath.kelvin(old), 0, false)
            val fields = raw?.split(',') ?: return fallback
            if (fields.size != 3 || fields[2] !in listOf("0", "1")) return fallback
            val k = fields[0].toIntOrNull() ?: return fallback
            val dim = fields[1].toIntOrNull() ?: return fallback
            if (k !in 1000..6500 || dim !in 0..100) return fallback
            return Comfort(k, dim, fields[2] == "1")
        }
    }
}
