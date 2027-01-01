package com.bidunnn.musehub

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.bidunnn.musehub.core.automation.PendingApproval
import com.bidunnn.musehub.core.database.ApprovalDecision
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MuseHubNotifications @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun ensureChannels() {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        listOf(
            NotificationChannel(CH_APPROVAL, "Pending approvals", NotificationManager.IMPORTANCE_HIGH),
            NotificationChannel(CH_REPLIES, "Replies & new chats", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(CH_TASKS, "Tasks & stalls", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(CH_VPN, "VPN & fail-closed guard", NotificationManager.IMPORTANCE_HIGH),
            NotificationChannel(CH_DOWNLOADS, "Downloads", NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(CH_WATCH_SERVICE, "Background watcher", NotificationManager.IMPORTANCE_LOW),
        ).forEach(nm::createNotificationChannel)
    }

    fun canPost(): Boolean = canPost(context)

    fun showPendingApproval(item: PendingApproval, hidePreviews: Boolean = false) {
        if (!canPost()) return
        ensureChannels()
        val req = item.request
        val notifId = req.approvalId.hashCode()
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_ACCOUNT_ID, req.accountId)
        }
        val openPi = PendingIntent.getActivity(context, notifId, openIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val title = if (item.isHardBlocked) "${item.accountName} · Payment locked" else "${item.accountName} · Approval needed"
        val body = if (hidePreviews) "Open Muse Hub to review" else "${req.category.name}: ${req.targetHost}"

        val builder = NotificationCompat.Builder(context, CH_APPROVAL)
            .setSmallIcon(R.drawable.ic_stat_muse)
            .setContentTitle(title)
            .setContentText(body)
            .setVisibility(if (hidePreviews) NotificationCompat.VISIBILITY_PRIVATE else NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openPi)

        // Hard Safety Guard: NEVER expose Allow / Always allow on blocked cards!
        if (!item.isHardBlocked && item.allowQuickActions) {
            builder.addAction(0, "Allow", actionPi(notifId + 1, req.approvalId, ApprovalDecision.ALLOW))
            builder.addAction(0, "Always allow", actionPi(notifId + 2, req.approvalId, ApprovalDecision.ALWAYS_ALLOW))
        } else if (item.isHardBlocked) {
            builder.addAction(0, "Open chat", openPi)
        }
        builder.addAction(0, "Deny", actionPi(notifId + 3, req.approvalId, ApprovalDecision.DENY))

        try {
            NotificationManagerCompat.from(context).notify(notifId, builder.build())
        } catch (_: SecurityException) {}
    }

    fun cancelApproval(approvalId: String) {
        NotificationManagerCompat.from(context).cancel(approvalId.hashCode())
    }

    fun buildWatchNotification(watchingCount: Int): android.app.Notification {
        ensureChannels()
        val stopIntent = Intent(context, MuseHubWatchService::class.java).apply { action = MuseHubWatchService.ACTION_STOP }
        val stopPi = PendingIntent.getService(context, 901, stopIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val openPi = PendingIntent.getActivity(
            context, 900,
            Intent(context, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_SINGLE_TOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(context, CH_WATCH_SERVICE)
            .setSmallIcon(R.drawable.ic_stat_muse)
            .setContentTitle("Muse Hub active")
            .setContentText("Watching $watchingCount account(s)")
            .setOngoing(true)
            .setContentIntent(openPi)
            .addAction(0, "Stop", stopPi)
            .build()
    }

    private fun actionPi(requestCode: Int, approvalId: String, decision: ApprovalDecision): PendingIntent {
        val intent = Intent(context, ApprovalActionReceiver::class.java).apply {
            action = ACTION_APPROVAL_DECISION
            putExtra(EXTRA_APPROVAL_ID, approvalId)
            putExtra(EXTRA_DECISION, decision.name)
        }
        return PendingIntent.getBroadcast(context, requestCode, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    companion object {
        const val CH_APPROVAL = "pending_approval"
        const val CH_REPLIES = "new_reply"
        const val CH_TASKS = "task_done_stall"
        const val CH_VPN = "vpn_guard"
        const val CH_DOWNLOADS = "downloads"
        const val CH_WATCH_SERVICE = "watch_service"
        const val ACTION_APPROVAL_DECISION = "com.bidunnn.musehub.APPROVAL_DECISION"
        const val EXTRA_APPROVAL_ID = "approval_id"
        const val EXTRA_DECISION = "decision"
        const val EXTRA_OPEN_ACCOUNT_ID = "open_account_id"
        const val WATCH_NOTIF_ID = 4001

        fun canPost(context: Context): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
}
