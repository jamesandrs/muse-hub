package com.bidunnn.musehub.core.automation

import com.bidunnn.musehub.core.database.ApprovalCategory
import com.bidunnn.musehub.core.database.ApprovalDecision
import com.bidunnn.musehub.core.database.ApprovalSource
import com.bidunnn.musehub.core.database.AuditEventEntity
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuditDiagnosticFormatterTest {

    private fun event(
        toolAction: String = "Delete a GitHub file",
        summary: String = "Delete a GitHub file · jamesandrs/9router-rs · main · docs/DEVICE-AB.md",
    ) = AuditEventEntity(
        id = "evt_1",
        accountId = "acc_1",
        accountDisplayName = "Research",
        slotLabel = ":slot2",
        approvalId = "ap_1",
        toolAction = toolAction,
        category = ApprovalCategory.ACTION,
        targetHost = "github.com",
        repository = "jamesandrs/9router-rs",
        branchRef = "main",
        targetPath = "docs/DEVICE-AB.md",
        summary = summary,
        source = ApprovalSource.MANUAL,
        decision = ApprovalDecision.ALWAYS_ALLOW,
        policyLevel = "L0_OFF",
        createdTrustRule = true,
        trustRuleId = "rule_1",
        trustRuleScope = "ACTION · github.com",
        buttonMatched = "Always allow",
        matchStrategy = "modal_kv_dialog",
        triggerSource = "manual_ui",
        appState = "background",
        visibilityState = "hidden",
        queuePosition = 2,
        queueTotal = 3,
        dedupeCooldownInfo = "approvalId:ap_1;cardCooldownMs=5000;bypass=false",
        outcomeStatus = "executed",
        reason = "watch mode",
        errorDetail = null,
        durationMs = 1200L,
        timestampMs = 1_700_000_000_000L,
    )

    @Test fun emitsAllRequiredDiagnosticKeys() {
        val json = AuditDiagnosticFormatter.toJson(event())
        val obj = Json.parseToJsonElement(json).jsonObject
        val expectedKeys = setOf(
            "timestampMs", "accountId", "accountDisplayName", "slotLabel", "approvalId",
            "toolAction", "category", "targetHost", "repository", "branchRef", "targetPath",
            "policyLevel", "decision", "createdTrustRule", "trustRuleId", "trustRuleScope",
            "buttonMatched", "matchStrategy", "triggerSource", "appState", "visibilityState",
            "queuePosition", "queueTotal", "dedupeCooldownInfo", "outcomeStatus", "reason",
            "errorDetail", "durationMs",
        )
        assertEquals(expectedKeys, obj.keys)
        assertEquals("\"ap_1\"", obj["approvalId"].toString())
        assertEquals("\"ALWAYS_ALLOW\"", obj["decision"].toString())
        assertEquals("true", obj["createdTrustRule"].toString())
        assertEquals("2", obj["queuePosition"].toString())
        assertEquals("1200", obj["durationMs"].toString())
    }

    @Test fun redactsSecretsInStringFields() {
        val json = AuditDiagnosticFormatter.toJson(
            event(
                toolAction = "Delete hatch_sess=ses_abc123 Authorization: Bearer tok_999",
                summary = "password=hunter2 key aB3dE6gH-12345678-abcdefgh Content: secret body",
            ),
        )
        listOf("ses_abc123", "tok_999", "hunter2", "aB3dE6gH-12345678-abcdefgh", "secret body").forEach { secret ->
            assertFalse("diagnostic json leaked $secret", json.contains(secret))
        }
        assertTrue(json.contains("[REDACTED]"))
    }

    @Test fun recentLogJoinsJsonLinesWithNewlines() {
        val first = event(toolAction = "First action")
        val second = event(toolAction = "Second action")
        val log = AuditDiagnosticFormatter.recentLog(listOf(first, second))
        assertEquals(
            AuditDiagnosticFormatter.toJson(first) + "\n" + AuditDiagnosticFormatter.toJson(second),
            log,
        )
    }
}
