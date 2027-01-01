package com.bidunnn.musehub

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.bidunnn.musehub.core.database.AccountDao
import com.bidunnn.musehub.core.database.AccountEntity
import com.bidunnn.musehub.core.webviewengine.WebViewPool
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@AndroidEntryPoint
class MuseHubWatchService : Service() {
    @Inject lateinit var notifications: MuseHubNotifications
    @Inject lateinit var accountDao: AccountDao
    @Inject lateinit var webViewPool: WebViewPool

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var loopJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopLoop()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val count = intent?.getIntExtra(EXTRA_WATCH_COUNT, 0) ?: 0
        if (count <= 0) {
            stopLoop()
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
        startLoop()
        return START_NOT_STICKY
    }

    private fun startLoop() {
        loopJob?.cancel()
        loopJob = serviceScope.launch {
            while (isActive) {
                val ids = withContext(Dispatchers.IO) {
                    watchedAccountIds(accountDao.getAll())
                }
                ids.forEach { webViewPool.heartbeatApprovalWatch(it) }
                delay(HEARTBEAT_INTERVAL_MS)
            }
        }
    }

    private fun stopLoop() {
        loopJob?.cancel()
        loopJob = null
    }

    override fun onDestroy() {
        stopLoop()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START_OR_UPDATE = "com.bidunnn.musehub.WATCH_UPDATE"
        const val ACTION_STOP = "com.bidunnn.musehub.WATCH_STOP"
        const val EXTRA_WATCH_COUNT = "watch_count"
        private const val HEARTBEAT_INTERVAL_MS = 2_000L

        fun watchedAccountIds(accounts: List<AccountEntity>): List<String> =
            accounts.filter { it.isWatched && !it.isSleeping }.map { it.id }

        fun syncFromForeground(context: Context, watchingCount: Int) {
            val intent = Intent(context, MuseHubWatchService::class.java).apply {
                action = if (watchingCount > 0) ACTION_START_OR_UPDATE else ACTION_STOP
                putExtra(EXTRA_WATCH_COUNT, watchingCount)
            }
            try {
                if (watchingCount > 0) context.startForegroundService(intent)
                else context.stopService(Intent(context, MuseHubWatchService::class.java))
            } catch (_: IllegalStateException) {
                // Covers ForegroundServiceStartNotAllowedException on API 31+ when ineligible
            } catch (_: Exception) {}
        }
    }
}
