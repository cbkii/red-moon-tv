/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.jmstudios.redmoon.tv

enum class DisplayRunState { DISABLED, STARTING, ACTIVE, STANDBY, MANUAL_HOLD, RETRY_WAIT, QUALIFICATION_REQUIRED, RECOVERY_REQUIRED, ACCESS_REQUIRED }
enum class ScheduleRecovery { EMPTY, ADOPT, NEW_BOOT, CONTEXT_CHANGED, MANUAL_CHANGE, BLOCK }

/** Boot is a distinct epoch; a same-boot source change must never restore the old source. */
object ContinuityPolicy {
    private val boot = Regex(":boot:([^:]+)")
    fun recovery(record: RecoveryRecord?, current: Int, context: String?, identity: String): ScheduleRecovery {
        if (record == null) return ScheduleRecovery.EMPTY
        if (record.kind != "schedule" || record.pending != null || context.isNullOrBlank() ||
            record.identity.isBlank() || record.identity != identity) return ScheduleRecovery.BLOCK
        val before = boot.find(record.context)?.groupValues?.get(1)
        val after = boot.find(context)?.groupValues?.get(1)
        if (before != null && after != null && before != after) return ScheduleRecovery.NEW_BOOT
        if (record.context != context) return ScheduleRecovery.CONTEXT_CHANGED
        if (record.confirmed != current) return ScheduleRecovery.MANUAL_CHANGE
        return ScheduleRecovery.ADOPT
    }
}

/** Retry only readiness/read failures. Unknown writes and access failures are never replayed. */
class ReadinessRetry {
    private val delays = longArrayOf(1000, 2000, 5000, 10000, 30000)
    var attempts = 0; private set
    fun next(pendingWrite: Boolean, access: Boolean, transient: Boolean): Long? {
        if (pendingWrite || access || !transient || attempts == delays.size) return null
        return delays[attempts++]
    }
    fun reset() { attempts = 0 }
}

class NativeAccessRequired(message: String, cause: Throwable? = null) : IllegalStateException(message, cause)

/** Catch-up is a lifecycle event, independent of whether a warmth window exists. */
fun startupCatchUp(firstOrWake: Boolean, nativeNeedsStart: Boolean, brightnessEnabled: Boolean): Boolean =
    firstOrWake || (nativeNeedsStart && brightnessEnabled)

/** A deadline is timing information only. Never persist or replay a native setter. */
internal object FadeClock {
    fun remaining(now: Long, end: Long, requested: Long, distance: Int = 0): Long {
        val remaining = (end - now).takeIf { it in 1..requested } ?: return requested
        // A different bank can be far from target even in the last second.
        return maxOf(remaining, minOf(requested, 500L * distance))
    }

    fun warmth(saved: String?, key: String, now: Long, duration: Long, target: WarmthState): Pair<WarmthState, Long>? {
        val parts = saved?.split('|') ?: return null
        if (parts.size != 4 || parts[0] != key) return null
        val elapsed = now - (parts[1].toLongOrNull() ?: return null)
        if (elapsed !in 0 until duration) return null
        val colour = parts[2].toIntOrNull()?.takeIf { it in 0..100 } ?: return null
        val strength = parts[3].toIntOrNull()?.takeIf { it in 0..100 } ?: return null
        val fade = WarmthTransition(WarmthState(colour, strength), target, duration)
        return fade.valueAt(elapsed) to (duration - elapsed)
    }
}

/** Worker only. The monitor itself can be over a minute late. Require a
 * successful later observation before enforcing a second external change. */
internal class EnforcementGuard {
    private var last: Long? = null
    fun allow(now: Long): Boolean {
        if (last != null) return false
        last = now
        return true
    }
    fun observed(now: Long) {
        if (last?.let { now - it >= 60000L } == true) last = null
    }
    fun reset() { last = null }
}
