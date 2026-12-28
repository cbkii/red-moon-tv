/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.jmstudios.redmoon.tv

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/** Foreground-service lifetime only. The preference contains undo data, never permission to start. */
internal object GainOutput {
    private const val KEY = "neutral-tv-blue-v1"
    private val main = Handler(Looper.getMainLooper())
    private val serial = Executors.newSingleThreadExecutor { r -> Thread(r, "gain-client").apply { isDaemon = true } }
    private val epoch = AtomicLong()
    @Volatile var selected = false
        private set
    @Volatile var busy = false
        private set
    @Volatile var blocked = false
        private set
    @Volatile var confirmed = 0
        private set
    @Volatile var detail = "Overlay"
        private set
    @Volatile private var bank = 0
    private var pipe: Pipe? = null // serial thread only
    private var watched = java.lang.ref.WeakReference<TvWarmthOverlay>(null)
    private val view get() = watched.get()
    val exclusive get() = selected || busy || blocked
    private var handingOff = false
    val suppressTint get() = suppressSoftwareTint(handingOff, blocked, confirmed)
    fun available(context: Context) = Build.FINGERPRINT == WarmthWindowPolicy.FIRMWARE &&
        TvPreferences(context).rootBackend && !android.os.Process.is64Bit()
    fun canStart() = view?.let { it.isAttachedToWindow && !it.profile.isOff && !it.context.comfort().darkroom && it.context.comfort().kelvin < 6500 } == true && !exclusive
    fun watch(candidate: TvWarmthOverlay) { watched = java.lang.ref.WeakReference(candidate) }
    fun forget(candidate: TvWarmthOverlay) {
        if (candidate !== view) return
        watched.clear()
        if (selected) stop(candidate.context)
    }
    fun runtime(data: JSONObject): JSONObject {
        data.put("gain_bank", bank).put("gain_selected", selected).put("gain_busy", busy).put("gain_blocked", blocked)
            .put("gain_blue", confirmed).put("gain_status", detail)
        if (suppressTint) data.put("warmth_requested", data.optInt("overlay_strength"))
            .put("overlay_strength", 0).put("overlay_attached", false)
        data.put("filters_paused", TvLayers.paused).put("filter_window", TvLayers.attached).put("filter_alpha", TvLayers.alpha)
        if (!TvLayers.attached) data.put("overlay_attached", false)
        return data
    }
    private fun journal(context: Context) =
        context.createDeviceProtectedStorageContext().getSharedPreferences("a4-gain-undo", Context.MODE_PRIVATE)
    fun recover(context: Context) {
        if (journal(context).contains(KEY) && !selected && !busy) {
            blocked = true
            stop(context)
        }
    }
    fun start(context: Context) {
        if (view == null) return
        if (!available(context) || !canStart()) return
        selected = true
        update(context)
    }
    fun stop(context: Context) {
        selected = false
        update(context)
    }
    fun target(context: Context, strength: Int) =
        GainLease.target(TvFilterMath.blueReduction(context.comfort().kelvin, strength))
    fun update(context: Context) { dispatch(context, true) }
    private fun dispatch(context: Context, allowRecovery: Boolean) {
        val app = context.applicationContext
        main.removeCallbacks(pulse)
        val id = epoch.incrementAndGet()
        val target = if (selected) target(context, view?.profile?.intensity ?: 0) else 0
        busy = true
        if (confirmed != target || !selected) detail = if (selected) "Checking native gain…" else "Restoring blue gain…"
        serial.execute {
            if (epoch.get() != id) return@execute
            val store = journal(app)
            var failure = false
            val wasLeased = pipe != null
            try {
                if (pipe == null && (store.contains(KEY) || target != 0)) {
                    check(available(app))
                    val worker = Pipe(app)
                    pipe = worker
                    bank = worker.ready()
                    val saved = store.getString(KEY, "$bank 0 0")!!
                    require(saved.matches(Regex("$bank -?[0-9]{1,2} -?[0-9]{1,2}")))
                    worker.send("open $saved", "0")
                    confirmed = 0
                    check(store.edit().remove(KEY).commit())
                }
                if (epoch.get() != id) return@execute
                val worker = pipe
                if (target == 0) {
                    worker?.send("end", "closed")
                    confirmed = 0
                    // "closed" is sent only after conditional restoration and readback.
                    // Restore tint immediately, without waiting for process exit or disk.
                    main.post {
                        if (epoch.get() == id) {
                            handingOff = false
                            blocked = false
                            TvLayers.refresh(app)
                        }
                    }
                    worker?.close()
                    pipe = null
                    check(store.edit().remove(KEY).commit())
                } else {
                    check(worker != null)
                    if (confirmed != target) {
                        check(store.edit().putString(KEY, "$bank $confirmed $target").commit())
                        if (epoch.get() != id) {
                            check(store.edit().putString(KEY, "$bank $confirmed $confirmed").commit())
                            return@execute
                        }
                    }
                    if (confirmed == 0) {
                        // Keep software warmth throughout root startup and read-only checks.
                        // Only yield at the setter boundary, after the neutral layer is ready.
                        val neutral = CountDownLatch(1)
                        main.post {
                            if (epoch.get() == id && selected) {
                                handingOff = true
                                TvLayers.refresh(app) { neutral.countDown() }
                            }
                        }
                        check(neutral.await(2, TimeUnit.SECONDS)) { "Filter handoff timed out" }
                        if (epoch.get() != id) return@execute
                    }
                    worker.send("set $target", target.toString())
                    if (confirmed != target) {
                        confirmed = target
                        check(store.edit().putString(KEY, "$bank $target $target").commit())
                    }
                }
            } catch (error: Exception) {
                pipe?.close()
                pipe = null
                failure = true
                android.util.Log.w("RedMoonGain", "Gain lease stopped: ${error.javaClass.simpleName}")
            }
            main.post {
                if (epoch.get() != id) return@post
                busy = false
                handingOff = false
                blocked = store.contains(KEY) && failure
                if (failure) selected = false
                detail = when {
                    blocked -> "Gain recovery pending · return to the original TV mode"
                    failure -> "Native gain unavailable · overlay selected"
                    selected -> "Native blue gain $confirmed"
                    else -> "Overlay"
                }
                // A dead worker cannot run its finally block. One new, restore-only
                // handshake must observe the recorded bank and an owned value first.
                if (blocked && wasLeased && allowRecovery) {
                    dispatch(app, false)
                    return@post
                }
                if (selected) main.postDelayed(pulse, 8000)
                TvLayers.refresh(app)
                app.sendBroadcast(Intent(TvDisplayService.STATUS).setPackage(app.packageName))
            }
        }
    }
    private val pulse = Runnable { view?.let { if (selected) update(it.context) } }

    /** The client never waits for root, vendor JNI or a pipe on the main looper. */
    private class Pipe(context: Context) {
        private val process: Process
        private val input: BufferedReader
        private val output: BufferedWriter
        init {
            val apk = context.applicationInfo.sourceDir
            require(apk.matches(Regex("/data/app/[A-Za-z0-9_./=+~-]+/base[.]apk")))
            process = ProcessBuilder("su", "-c", "CLASSPATH='$apk' exec /system/bin/app_process32 /system/bin " +
                "--nice-name=com.cbkii.redmoontv:gain com.jmstudios.redmoon.tv.A4GainMain").redirectErrorStream(true).start()
            input = process.inputStream.bufferedReader()
            output = process.outputStream.bufferedWriter()
        }
        fun ready(): Int = receive(21000).let {
            when (it) {
                "GAIN1 ready 1" -> 1
                "GAIN1 ready 6" -> 6
                else -> error("Unknown picture bank")
            }
        }
        private fun receive(timeout: Long): String {
            val until = SystemClock.elapsedRealtime() + timeout
            while (SystemClock.elapsedRealtime() < until) {
                if (input.ready()) {
                    val line = input.readLine() ?: error("EOF")
                    if (line.startsWith("GAIN1 ")) return line
                } else {
                    check(process.isAlive)
                    Thread.sleep(25)
                }
            }
            error("Gain worker timed out")
        }
        fun send(command: String, reply: String) {
            check(process.isAlive)
            output.write(command); output.newLine(); output.flush()
            check(receive(8500) == "GAIN1 $reply")
        }
        fun close() {
            runCatching { output.close() }
            runCatching { process.waitFor(2, TimeUnit.SECONDS) }
            runCatching { input.close() }
        }
    }
}
