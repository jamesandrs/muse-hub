package com.bidunnn.musehub.core.automation

import com.bidunnn.musehub.core.database.ApprovalCategory

enum class ButtonOption {
    ALLOW_ONCE,
    ALWAYS_ALLOW,
    ALWAYS_RECIPIENT,
    DENY,
}

enum class MatchStrategy(val wire: String) {
    DATA_TESTID("data-testid"),
    MODAL_KV_DIALOG("modal_kv_dialog"),
    LOCALIZED_LABEL("localized_label"),
    REACT_PILL_FALLBACK("react_pill_fallback"),
    ;

    companion object {
        fun fromWire(raw: String): MatchStrategy = entries.firstOrNull { it.wire == raw } ?: DATA_TESTID
    }
}

enum class TriggerSource(val wire: String) {
    FRESH_MUTATION("fresh_mutation"),
    HEARTBEAT("heartbeat"),
    REVIEW_EXPAND("review_expand"),
    MANUAL_TOGGLE("manual_toggle"),
    NOTIFICATION("notification"),
    MANUAL_UI("manual_ui"),
    ;

    companion object {
        fun fromWire(raw: String): TriggerSource = entries.firstOrNull { it.wire == raw } ?: FRESH_MUTATION
    }
}

enum class AppState(val wire: String) {
    FOREGROUND("foreground"),
    BACKGROUND("background"),
}

enum class ResolutionSource(val wire: String) {
    AUTO_APPROVE("auto_approve"),
    AUTO_DENY("auto_deny"),
    MANUAL_ALLOW("manual_allow"),
    MANUAL_DENY("manual_deny"),
    DOM_GONE("dom_gone"),
}

data class ApprovalResolvedEvent(
    val profileId: String,
    val approvalId: String,
    val resolutionSource: ResolutionSource,
)

data class ApprovalTarget(
    val toolAction: String,
    val targetHost: String,
    val repository: String?,
    val branchRef: String?,
    val targetPath: String?,
    val category: ApprovalCategory,
    val isCheckoutOrPurchase: Boolean,
    val isPermanentDelete: Boolean,
    val summary: String,
)

data class ApprovalRequest(
    val approvalId: String,
    val accountId: String,
    val category: ApprovalCategory,
    val targetHost: String,
    val summary: String,
    val availableButtons: List<ButtonOption>,
    val isCheckoutOrPurchase: Boolean = false,
    val isPermanentDelete: Boolean = false,
    val isUnopenedCard: Boolean = false,
    val detectedAtMs: Long,
    val toolAction: String = "",
    val repository: String? = null,
    val branchRef: String? = null,
    val targetPath: String? = null,
    val matchStrategy: MatchStrategy = MatchStrategy.DATA_TESTID,
    val buttonLabels: Map<ButtonOption, String> = emptyMap(),
    val triggerSource: TriggerSource = TriggerSource.FRESH_MUTATION,
    val appState: AppState = AppState.FOREGROUND,
    val visibilityState: String = "visible",
    val queuePosition: Int? = null,
    val queueTotal: Int? = null,
)

sealed interface DecisionOutcome {
    data class AutoApprove(val chosenButton: ButtonOption, val tierLabel: String) : DecisionOutcome
    data class AutoDeny(val reason: String) : DecisionOutcome
    data class NotifyOnly(val allowQuickActions: Boolean, val reason: String) : DecisionOutcome
    data class HardBlocked(val reason: String) : DecisionOutcome
}
