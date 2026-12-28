/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.jmstudios.redmoon.tv

/** Only the measured A4 display path is known to scale a constant RGBA layer in HWC. */
internal object WarmthWindowPolicy {
    const val FIRMWARE = "Toshiba/xiaoyushan_emT/xiaoyushan:9/PTMR.190127.037/01.03.00.03:user/release-keys"
    fun scale(firmware: String, width: Int, height: Int) =
        firmware == FIRMWARE && width == 1920 && height == 1080

    // addView returns before traversal. A health tick in this interval must not tear it down.
    fun repair(active: Boolean, attached: Boolean, addedAt: Long?, now: Long) =
        active && !attached && (addedAt == null || now - addedAt >= 2000L)
}

/** A pending undo is uncertain. Never add tint on top of a possibly live gain. */
internal fun suppressSoftwareTint(handingOff: Boolean, recovery: Boolean, blue: Int) =
    handingOff || recovery || blue != 0
