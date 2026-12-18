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

/** Direct Boot-safe TV window. No legacy Config, profiles, EventBus or brightness side effects. */
class TvWarmthOverlay(context: Context) : View(context) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private var addedAt: Long? = null
    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT)

    var profile = Profile(40, 0, 0, false)
        set(value) {
            require(value.color in 0..100 && value.intensity in 0..100 && value.dimLevel == 0 && !value.lowerBrightness)
            val changed = field != value
            field = value
            if (value.isOff) close() else {
                if (addedAt == null) {
                    configureBuffer()
                    windows.addView(this, params)
                    addedAt = SystemClock.uptimeMillis()
                }
                if (changed) invalidate()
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
        Log.i("RedMoonWarmth", "attached strength=${profile.intensity}")
    }
    override fun onDetachedFromWindow() {
        Log.i("RedMoonWarmth", "detached strength=${profile.intensity}")
        super.onDetachedFromWindow()
    }
    fun attached() = addedAt != null && isAttachedToWindow
    fun repair() {
        if (WarmthWindowPolicy.repair(!profile.isOff, attached(), addedAt, SystemClock.uptimeMillis())) {
            Log.w("RedMoonWarmth", "repairing lost window")
            close()
            profile = profile
        }
    }
    fun close() {
        if (addedAt != null) {
            try { windows.removeViewImmediate(this) } catch (_: IllegalArgumentException) { /* Already detached. */ }
            finally { addedAt = null }
        }
    }
    override fun onDraw(canvas: Canvas) { if (!profile.isOff) canvas.drawColor(profile.filterColor) }
}
