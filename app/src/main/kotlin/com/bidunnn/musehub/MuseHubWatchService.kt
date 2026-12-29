package com.bidunnn.musehub

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MuseHubWatchService : Service() {
    @Inject lateinit var notifications: MuseHubNotifications

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val count = intent?.getIntExtra(EXTRA_WATCH_COUNT, 0) ?: 0
        if (count <= 0) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val notif = notifications.buildWatchNotification(count)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(MuseHubNotifications.WATCH_NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(MuseHubNotifications.WATCH_NOTIF_ID, notif)
        }
        return START_NOT_STICKY
    }

    companion object {
        const val ACTION_START_OR_UPDATE = "com.bidunnn.musehub.WATCH_UPDATE"
        const val ACTION_STOP = "com.bidunnn.musehub.WATCH_STOP"
        const val EXTRA_WATCH_COUNT = "watch_count"

        fun syncFromForeground(context: Context, watchingCount: Int) {
            val intent = Intent(context, MuseHubWatchService::class.java).apply {
                action = if (watchingCount > 0) ACTION_START_OR_UPDATE else ACTION_STOP
                putExtra(EXTRA_WATCH_COUNT, watchingCount)
            }
            try {
                if (watchingCount > 0) context.startForegroundService(intent)
                else context.stopService(Intent(context, MuseHubWatchService::class.java))
            } catch (_: ForegroundServiceStartNotAllowedException) {
                // Android 14-16 restriction: ignore silently when not in foreground eligibility
            } catch (_: Exception) {}
        }
    }
}
