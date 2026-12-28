/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.jmstudios.redmoon.tv

import android.content.Context
import android.graphics.Canvas
import android.graphics.PixelFormat
import android.graphics.Point
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.WindowManager
import com.jmstudios.redmoon.Profile

/** Policy adapter for the existing schedule and automation engine. */
class TvWarmthOverlay(owner: Context) {
    val context: Context = owner.applicationContext
    val isAttachedToWindow get() = TvLayers.attached
    var profile = Profile(40, 0, 0, false)
        set(value) {
            require(value.color in 0..100 && value.intensity in 0..100 && value.dimLevel == 0 && !value.lowerBrightness)
            val changed = field != value
            field = value
            if (value.isOff) close() else {
                GainOutput.watch(this)
                TvLayers.warmth(context, value.intensity)
                if (changed && GainOutput.selected) GainOutput.update(context)
            }
        }
    fun attached() = if (GainOutput.selected && GainOutput.suppressTint)
        GainOutput.confirmed == GainOutput.target(context, profile.intensity) && !GainOutput.blocked
        else !GainOutput.suppressTint && (TvLayers.attached || context.comfort().kelvin == 6500)
    fun repair() {
        if (!GainOutput.exclusive && !profile.isOff) TvLayers.refresh(context)
    }
    fun close() {
        GainOutput.forget(this)
        TvLayers.warmth(context, 0)
    }
}

/** Both owners render into a single window so their combined opacity has one ceiling. */
internal object TvLayers {
    private var window: FilterView? = null
    private var strength = 0
    var paused = false
        private set
    fun pause(context: Context, value: Boolean) {
        paused = value
        if (value && GainOutput.selected) GainOutput.stop(context)
        refresh(context)
    }
    val attached get() = window?.isAttachedToWindow == true
    val alpha get() = (window?.argb ?: 0) ushr 24
    fun warmth(context: Context, value: Int) { strength = value; refresh(context) }
    fun remove() {
        window?.detachWindow()
        window = null
    }
    fun refresh(context: Context, applied: (() -> Unit)? = null) {
        val options = context.comfort()
        val tint = if (GainOutput.suppressTint) 0 else strength
        val argb = TvFilterMath.argb(options.kelvin, tint, options.dim, options.darkroom && !GainOutput.suppressTint)
        if (paused || !android.provider.Settings.canDrawOverlays(context) ||
            !context.getSystemService(android.os.PowerManager::class.java).isInteractive ||
            argb == 0) {
            remove()
            applied?.invoke()
            return
        }
        val view = window ?: FilterView(context.applicationContext).also { window = it }
        try {
            view.display(argb)
            // Wait for the next traversal of the independent dim layer. A
            // superseded request cannot authorise a setter on the serial worker.
            if (applied != null) view.postOnAnimation { view.post {
                if (window === view && view.argb == argb && view.isAttachedToWindow) applied()
            } }
        }
        catch (failure: RuntimeException) {
            view.detachWindow()
            window = null
            Log.w("RedMoonWarmth", "Window unavailable", failure)
        }
    }
}

private class FilterView(context: Context) : View(context) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private var addedAt: Long? = null
    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        TvFilterMath.FLAGS, PixelFormat.TRANSLUCENT)

    var argb = 0
        private set
    fun display(value: Int) {
        if (WarmthWindowPolicy.repair(true, isAttachedToWindow, addedAt, SystemClock.uptimeMillis()) && addedAt != null)
            detachWindow()
        if (value != argb) { argb = value; invalidate() }
        if (addedAt == null) {
            configureBuffer()
            windows.addView(this, params)
            addedAt = SystemClock.uptimeMillis()
        }
    }

    @Suppress("DEPRECATION")
    private fun configureBuffer() {
        val size = Point()
        windows.defaultDisplay.getRealSize(size)
        val scale = WarmthWindowPolicy.scale(Build.FINGERPRINT, size.x, size.y)
        val flag = WindowManager.LayoutParams.FLAG_SCALED
        params.flags = if (scale) params.flags or flag else params.flags and flag.inv()
        params.width = if (scale) size.x else WindowManager.LayoutParams.MATCH_PARENT
        params.height = if (scale) size.y else WindowManager.LayoutParams.MATCH_PARENT
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // WM scales only the uniform colour. No player surface or decoded frame is resized.
        if (params.flags and WindowManager.LayoutParams.FLAG_SCALED != 0) setMeasuredDimension(320, 180)
        else super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        Log.i("RedMoonWarmth", "attached alpha=${argb ushr 24}")
    }
    override fun onDetachedFromWindow() {
        Log.i("RedMoonWarmth", "detached alpha=${argb ushr 24}")
        super.onDetachedFromWindow()
    }
    fun detachWindow() {
        if (addedAt != null) {
            try { windows.removeViewImmediate(this) } catch (_: IllegalArgumentException) { /* Already detached. */ }
            finally { addedAt = null }
        }
    }
    override fun onDraw(canvas: Canvas) { canvas.drawColor(argb) }
}
