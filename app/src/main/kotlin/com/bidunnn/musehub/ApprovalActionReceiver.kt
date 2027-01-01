package com.bidunnn.musehub

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import java.util.concurrent.atomic.AtomicBoolean
import com.bidunnn.musehub.core.automation.ApprovalActionResult
import com.bidunnn.musehub.core.automation.ApprovalCoordinator
import com.bidunnn.musehub.core.automation.TriggerSource
import com.bidunnn.musehub.core.database.ApprovalDecision
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class ApprovalActionReceiver : BroadcastReceiver() {
    @Inject lateinit var coordinator: ApprovalCoordinator
    @Inject lateinit var notifications: MuseHubNotifications

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != MuseHubNotifications.ACTION_APPROVAL_DECISION) return
        val approvalId = intent.getStringExtra(MuseHubNotifications.EXTRA_APPROVAL_ID) ?: return
        val raw = intent.getStringExtra(MuseHubNotifications.EXTRA_DECISION) ?: return
        val decision = runCatching { ApprovalDecision.valueOf(raw) }.getOrNull() ?: return
        val pendingResult = goAsync()
        val finished = AtomicBoolean(false)
        val mainHandler = Handler(Looper.getMainLooper())
        val finishOnce = Runnable {
            if (finished.compareAndSet(false, true)) {
                mainHandler.removeCallbacksAndMessages(null)
                pendingResult.finish()
            }
        }
        mainHandler.postDelayed(finishOnce, BROADCAST_SAFETY_TIMEOUT_MS)
        coordinator.resolveManually(approvalId, decision, TriggerSource.NOTIFICATION) { result ->
            when (result) {
                is ApprovalActionResult.Executed,
                is ApprovalActionResult.AlreadyResolved,
                ApprovalActionResult.HardBlocked -> notifications.cancelApproval(approvalId)
                else -> Unit
            }
            finishOnce.run()
        }
    }

    private companion object {
        const val BROADCAST_SAFETY_TIMEOUT_MS = 5_000L
    }
}
