package com.bidunnn.musehub.core.automation

import com.bidunnn.musehub.core.database.ApprovalDecision
import com.bidunnn.musehub.core.database.ApprovalRuleEntity
import com.bidunnn.musehub.core.database.AutoApproveLevel

object ApprovalPolicyEngine {
    fun evaluate(
        request: ApprovalRequest,
        level: AutoApproveLevel,
        rules: List<ApprovalRuleEntity>,
    ): DecisionOutcome {
        // Step 1: Hard Safety Guard can NEVER be bypassed at any tier
        HardSafetyGuard.blockReason(request)?.let { return DecisionOutcome.HardBlocked(it) }

        val host = request.targetHost.trim().lowercase()
        val matchingRules = rules.filter { r ->
            r.accountId == request.accountId &&
                r.category == request.category &&
                matchesHost(host, r.hostPattern, r.includeSubdomains)
        }
        val explicitDeny = matchingRules.any { it.decision == ApprovalDecision.DENY }
        val explicitAllow = matchingRules.any {
            it.decision == ApprovalDecision.ALLOW || it.decision == ApprovalDecision.ALWAYS_ALLOW
        }

        return when (level) {
            AutoApproveLevel.L0_OFF -> DecisionOutcome.NotifyOnly(allowQuickActions = false, reason = "Auto-approve off")
            AutoApproveLevel.L1_WATCH -> DecisionOutcome.NotifyOnly(allowQuickActions = true, reason = "Watch mode")
            AutoApproveLevel.L2_TRUST -> when {
                explicitDeny -> DecisionOutcome.AutoDeny("Matched trusted deny rule for $host")
                explicitAllow -> DecisionOutcome.AutoApprove(pickButton(request.availableButtons, preferAlways = false), "AUTO_L2")
                else -> DecisionOutcome.NotifyOnly(allowQuickActions = true, reason = "Host $host is not trusted")
            }
            AutoApproveLevel.L3_AUTO -> when {
                explicitDeny -> DecisionOutcome.AutoDeny("Matched deny rule for $host")
                else -> DecisionOutcome.AutoApprove(pickButton(request.availableButtons, preferAlways = true), "AUTO_L3")
            }
        }
    }

    internal fun matchesHost(candidateRaw: String, patternRaw: String, includeSubdomains: Boolean): Boolean {
        val candidate = candidateRaw.trim().lowercase().trimEnd(46.toChar())
        val pattern = patternRaw.trim().lowercase().trimEnd(46.toChar())
        if (candidate.isEmpty() || pattern.isEmpty()) return false
        if (candidate == pattern) return true
        return includeSubdomains && candidate.endsWith(".$pattern")
    }

    private fun pickButton(available: List<ButtonOption>, preferAlways: Boolean): ButtonOption {
        val order = if (preferAlways) {
            listOf(ButtonOption.ALWAYS_RECIPIENT, ButtonOption.ALWAYS_ALLOW, ButtonOption.ALLOW_ONCE)
        } else {
            listOf(ButtonOption.ALLOW_ONCE, ButtonOption.ALWAYS_ALLOW, ButtonOption.ALWAYS_RECIPIENT)
        }
        return order.firstOrNull { it in available } ?: ButtonOption.ALLOW_ONCE
    }
}
