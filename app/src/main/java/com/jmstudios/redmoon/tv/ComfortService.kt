/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.jmstudios.redmoon.tv

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

internal fun Context.comfort(): Comfort = TvStorage.preferences(this).let {
    Comfort.decode(it.getString(Comfort.KEY, null), it.getInt("warmth-colour", 40))
}

/** One sticky foreground owner for scheduling and independent dimming. */
internal object ComfortService {
    fun sync(context: Context) {
        if (context.comfort().independent || TvDisplayService.active)
            TvDisplayService.command(context, "ensure_running")
    }
}

class ComfortReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action in setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_LOCKED_BOOT_COMPLETED,
                Intent.ACTION_MY_PACKAGE_REPLACED) && context.comfort().independent)
            ComfortService.sync(context)
    }
}
