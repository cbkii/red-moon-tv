/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.jmstudios.redmoon.tv

import android.app.*
import android.content.*
import android.os.PowerManager
import android.provider.Settings
import com.jmstudios.redmoon.R

internal fun Context.comfort(): Comfort = TvStorage.preferences(this).let {
    Comfort.decode(it.getString(Comfort.KEY, null), it.getInt("warmth-colour", 40))
}

/** Runs only for independent software dimming or Darkroom, even with both schedules off. */
class ComfortService : Service() {
    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = sync()
    }
    override fun onBind(intent: Intent?) = null
    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("comfort", getString(R.string.tv_comfort), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, TvActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        startForeground(72, Notification.Builder(this, "comfort")
            .setSmallIcon(R.drawable.notification_icon_half_moon)
            .setContentTitle(getString(R.string.tv_comfort)).setContentIntent(open).build())
        registerReceiver(screen, IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) })
    }
    private fun sync() {
        val active = comfort().independent && Settings.canDrawOverlays(this)
        TvLayers.independent(this, active && getSystemService(PowerManager::class.java).isInteractive)
        if (!active) stopSelf()
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int { sync(); return START_STICKY }
    override fun onDestroy() {
        unregisterReceiver(screen)
        TvLayers.independent(this, false)
        super.onDestroy()
    }
    companion object {
        fun sync(context: Context) {
            val intent = Intent(context, ComfortService::class.java)
            if (context.comfort().independent && Settings.canDrawOverlays(context))
                context.startForegroundService(intent)
            else context.stopService(intent)
            TvLayers.refresh(context)
        }
    }
}

class ComfortReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action in setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_LOCKED_BOOT_COMPLETED,
                Intent.ACTION_MY_PACKAGE_REPLACED) && context.comfort().independent)
            ComfortService.sync(context)
    }
}
