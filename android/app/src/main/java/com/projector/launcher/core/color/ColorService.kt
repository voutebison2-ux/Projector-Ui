package com.projector.launcher.core.color

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder

/** Keeps room adaptation running while other apps are open. Only used with system-wide color. */
class ColorService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CHANNEL, "Color calibration", NotificationManager.IMPORTANCE_MIN)
        )
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("Color calibration is on")
            .setOngoing(true)
            .build()
        startForeground(NOTIFICATION_ID, notification)
        ColorManager.get(this)
        return START_STICKY
    }

    companion object {
        private const val CHANNEL = "color_calibration"
        private const val NOTIFICATION_ID = 41

        fun update(context: Context, run: Boolean) {
            val intent = Intent(context, ColorService::class.java)
            try {
                if (run) context.startForegroundService(intent) else context.stopService(intent)
            } catch (_: IllegalStateException) {
                // Not allowed from the background; the next launcher start tries again.
            }
        }
    }
}
