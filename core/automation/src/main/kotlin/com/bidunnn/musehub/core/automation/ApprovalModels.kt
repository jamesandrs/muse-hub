package com.bidunnn.musehub.core.automation

import com.bidunnn.musehub.core.database.ApprovalCategory

enum class ButtonOption {
    ALLOW_ONCE,
    ALWAYS_ALLOW,
    ALWAYS_RECIPIENT,
    DENY,
}

data class ApprovalRequest(
    val approvalId: String,
    val accountId: String,
    val category: ApprovalCategory,
    val host: String,
    val summary: String,
    val availableButtons: List<ButtonOption>,
    val isCheckoutOrPurchase: Boolean = false,
    val isPermanentDelete: Boolean = false,
    val isUnopenedCard: Boolean = false,
    val detectedAtMs: Long,
)

sealed interface DecisionOutcome {
    data class AutoApprove(val chosenButton: ButtonOption, val tierLabel: String) : DecisionOutcome
    data class AutoDeny(val reason: String) : DecisionOutcome
    data class NotifyOnly(val allowQuickActions: Boolean, val reason: String) : DecisionOutcome
    data class HardBlocked(val reason: String) : DecisionOutcome
}
