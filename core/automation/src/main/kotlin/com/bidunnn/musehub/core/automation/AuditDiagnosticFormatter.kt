package com.bidunnn.musehub.core.automation

import com.bidunnn.musehub.core.database.AuditEventEntity
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

object AuditDiagnosticFormatter {
    fun toJson(ev: AuditEventEntity): String = buildJsonObject {
        put("timestampMs", ev.timestampMs)
        put("accountId", AuditSanitizer.sanitizeText(ev.accountId) ?: "")
        put("accountDisplayName", AuditSanitizer.sanitizeText(ev.accountDisplayName) ?: "")
        put("slotLabel", AuditSanitizer.sanitizeText(ev.slotLabel) ?: "")
        put("approvalId", AuditSanitizer.sanitizeText(ev.approvalId) ?: "")
        put("toolAction", AuditSanitizer.sanitizeText(ev.toolAction) ?: "")
        put("category", ev.category.name)
        put("targetHost", AuditSanitizer.sanitizeText(ev.targetHost) ?: "")
        put("repository", AuditSanitizer.sanitizeText(ev.repository))
        put("branchRef", AuditSanitizer.sanitizeText(ev.branchRef))
        put("targetPath", AuditSanitizer.sanitizeText(ev.targetPath))
        put("policyLevel", AuditSanitizer.sanitizeText(ev.policyLevel) ?: "")
        put("decision", ev.decision.name)
        put("createdTrustRule", ev.createdTrustRule)
        put("trustRuleId", AuditSanitizer.sanitizeText(ev.trustRuleId))
        put("trustRuleScope", AuditSanitizer.sanitizeText(ev.trustRuleScope))
        put("buttonMatched", AuditSanitizer.sanitizeText(ev.buttonMatched))
        put("matchStrategy", AuditSanitizer.sanitizeText(ev.matchStrategy) ?: "")
        put("triggerSource", AuditSanitizer.sanitizeText(ev.triggerSource) ?: "")
        put("appState", AuditSanitizer.sanitizeText(ev.appState) ?: "")
        put("visibilityState", AuditSanitizer.sanitizeText(ev.visibilityState) ?: "")
        put("queuePosition", ev.queuePosition)
        put("queueTotal", ev.queueTotal)
        put("dedupeCooldownInfo", AuditSanitizer.sanitizeText(ev.dedupeCooldownInfo))
        put("outcomeStatus", AuditSanitizer.sanitizeText(ev.outcomeStatus) ?: "")
        put("reason", AuditSanitizer.sanitizeText(ev.reason))
        put("errorDetail", AuditSanitizer.sanitizeText(ev.errorDetail))
        put("durationMs", ev.durationMs)
    }.toString()

    fun recentLog(events: List<AuditEventEntity>): String = events.joinToString("\n") { toJson(it) }
}
