package com.bidunnn.musehub.feature.queue

import com.bidunnn.musehub.core.automation.PendingApproval
import com.bidunnn.musehub.core.database.ApprovalDecision
import com.bidunnn.musehub.core.database.AuditEventEntity

enum class ApprovalQuickActionKind { STANDARD, REVIEW_ONLY, HARD_BLOCKED }

fun quickActionKind(item: PendingApproval): ApprovalQuickActionKind = when {
    item.isHardBlocked -> ApprovalQuickActionKind.HARD_BLOCKED
    !item.allowQuickActions -> ApprovalQuickActionKind.REVIEW_ONLY
    else -> ApprovalQuickActionKind.STANDARD
}

enum class ActivityFilter(val label: String) {
    ALL("All"),
    ALLOWED("Allowed"),
    SKIPPED("Skipped"),
    BLOCKED("Blocked"),
    FAILED("Failed"),
}

fun ActivityFilter.matches(ev: AuditEventEntity): Boolean = when (this) {
    ActivityFilter.ALL -> true
    ActivityFilter.ALLOWED -> ev.decision == ApprovalDecision.ALLOW || ev.decision == ApprovalDecision.ALWAYS_ALLOW
    ActivityFilter.SKIPPED -> ev.decision == ApprovalDecision.DENY || ev.decision == ApprovalDecision.SKIP
    ActivityFilter.BLOCKED -> ev.decision == ApprovalDecision.BLOCKED
    ActivityFilter.FAILED -> ev.decision == ApprovalDecision.FAILED
}

fun targetSummary(ev: AuditEventEntity): String {
    val parts = listOfNotNull(
        ev.repository?.takeIf { it.isNotBlank() },
        ev.branchRef?.takeIf { it.isNotBlank() },
        ev.targetPath?.takeIf { it.isNotBlank() },
    )
    return parts.joinToString(" · ").ifBlank { ev.targetHost }
}

fun triggerBadge(ev: AuditEventEntity): String {
    val total = ev.queueTotal
    return when {
        ev.appState == "background" -> "bg"
        total != null && total > 1 -> "stack ${ev.queuePosition ?: 1}/$total"
        ev.triggerSource == "manual_toggle" -> "toggle"
        else -> "serial"
    }
}

fun shouldShowRevokeTrust(ev: AuditEventEntity): Boolean = ev.createdTrustRule
