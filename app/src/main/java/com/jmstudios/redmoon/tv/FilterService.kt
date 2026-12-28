/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.jmstudios.redmoon.tv

import android.app.Service
import android.content.*
import android.os.*
import android.util.Log

/** A4 only. Receives a packed colour, never preferences, credentials or native control. */
class FilterService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private var window: FilterView? = null
    private val expire = Runnable { stopSelf() }
    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { remove() }
    }
    private fun remove() {
        window?.detachWindow()
        window = null
    }
    private val inbox = Messenger(Handler(Looper.getMainLooper()) { msg ->
        val colour = msg.arg1
        val id = msg.arg2
        val client = msg.replyTo
        fun reply(value: Int) {
            try { client.send(Message.obtain(null, 1, value, id)) } catch (_: RemoteException) { }
        }
        try {
            if (colour == 0 || !getSystemService(PowerManager::class.java).isInteractive ||
                !android.provider.Settings.canDrawOverlays(this)) {
                remove()
                reply(0)
            } else {
                val view = window ?: FilterView(applicationContext).also { window = it }
                view.display(colour)
                // Acknowledge after traversal, including the neutral frame before gain.
                view.postOnAnimation { view.post {
                    reply(if (view.isAttachedToWindow) view.argb else 0)
                } }
            }
        } catch (e: RuntimeException) {
            remove()
            Log.w("RedMoonWarmth", "Filter unavailable", e)
            reply(0)
        }
        true
    })
    override fun onCreate() {
        super.onCreate()
        registerReceiver(screen, IntentFilter(Intent.ACTION_SCREEN_OFF))
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_NOT_STICKY
    override fun onBind(intent: Intent): IBinder {
        main.removeCallbacks(expire)
        return inbox.binder
    }
    override fun onUnbind(intent: Intent): Boolean {
        // The foreground owner may be restarting. Retain just the last layer for
        // one bounded grace period. Explicit off stops this service immediately.
        main.postDelayed(expire, 30000)
        return true
    }
    override fun onRebind(intent: Intent) { main.removeCallbacks(expire) }
    override fun onDestroy() {
        main.removeCallbacks(expire)
        unregisterReceiver(screen)
        remove()
        super.onDestroy()
    }
}

/** All state here belongs to the controller's main looper. */
internal object FilterClient : ServiceConnection {
    private var bound = false
    private var channel: Messenger? = null
    private var desired = 0
    private var sequence = 0
    private var acknowledged = -1
    private var applied: (() -> Unit)? = null
    var colour = 0
        private set
    private val replies = Messenger(Handler(Looper.getMainLooper()) { msg ->
        if (msg.arg2 == sequence && bound) {
            colour = msg.arg1
            if (colour == desired) {
                acknowledged = sequence
                val callback = applied
                applied = null
                callback?.invoke()
            }
        }
        true
    })
    private fun send() {
        val target = channel ?: return
        try {
            target.send(Message.obtain(null, 1, desired, ++sequence).apply { replyTo = replies })
        } catch (_: RemoteException) { onServiceDisconnected(null) }
    }
    override fun onServiceConnected(name: ComponentName?, binder: IBinder) {
        if (!bound) return
        channel = Messenger(binder)
        send()
    }
    override fun onServiceDisconnected(name: ComponentName?) {
        channel = null
        colour = 0
        sequence++
    }
    fun render(context: Context, value: Int, done: (() -> Unit)? = null) {
        val app = context.applicationContext
        val intent = Intent(app, FilterService::class.java)
        if (bound && channel != null && value == desired && sequence == acknowledged) {
            done?.invoke()
            return
        }
        if (desired != value || done != null) applied = done
        desired = value
        if (!bound) {
            if (value == 0 && done == null) {
                app.stopService(intent)
                return
            }
            bound = app.bindService(intent, this, Context.BIND_AUTO_CREATE)
            // Started + bound lets the layer outlive a controller binder death.
            if (bound) app.startService(intent)
        } else send()
    }
    fun close(context: Context) {
        val app = context.applicationContext
        if (bound) app.unbindService(this)
        bound = false
        applied = null
        desired = 0
        onServiceDisconnected(null)
        app.stopService(Intent(app, FilterService::class.java))
    }
}
