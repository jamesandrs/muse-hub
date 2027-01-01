package com.bidunnn.musehub

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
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
        coordinator.resolveManually(approvalId, decision, TriggerSource.NOTIFICATION)
        notifications.cancelApproval(approvalId)
    }
}
