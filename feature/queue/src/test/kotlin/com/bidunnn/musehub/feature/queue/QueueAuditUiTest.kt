package com.bidunnn.musehub.feature.queue

import com.bidunnn.musehub.core.database.ApprovalCategory
import com.bidunnn.musehub.core.database.ApprovalDecision
import com.bidunnn.musehub.core.database.ApprovalSource
import com.bidunnn.musehub.core.database.AuditEventEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueAuditUiTest {

    private fun event(
        decision: ApprovalDecision = ApprovalDecision.ALLOW,
        appState: String = "foreground",
        triggerSource: String = "fresh_mutation",
        queuePosition: Int? = null,
        queueTotal: Int? = null,
        repository: String? = "jamesandrs/9router-rs",
        branchRef: String? = "main",
        targetPath: String? = "docs/DEVICE-AB.md",
        targetHost: String = "github.com",
        createdTrustRule: Boolean = false,
    ) = AuditEventEntity(
        id = "evt_1",
        accountId = "acc_1",
        approvalId = "ap_1",
        category = ApprovalCategory.ACTION,
        targetHost = targetHost,
        repository = repository,
        branchRef = branchRef,
        targetPath = targetPath,
        summary = "",
        source = ApprovalSource.MANUAL,
        decision = decision,
        createdTrustRule = createdTrustRule,
        appState = appState,
        triggerSource = triggerSource,
        queuePosition = queuePosition,
        queueTotal = queueTotal,
        timestampMs = 1_000L,
    )

    @Test fun filtersMatchDecisionBuckets() {
        assertEquals(listOf("All", "Allowed", "Skipped", "Blocked", "Failed"), ActivityFilter.entries.map { it.label })
        assertTrue(ActivityFilter.ALL.matches(event(decision = ApprovalDecision.ALLOW)))
        assertTrue(ActivityFilter.ALLOWED.matches(event(decision = ApprovalDecision.ALLOW)))
        assertTrue(ActivityFilter.ALLOWED.matches(event(decision = ApprovalDecision.ALWAYS_ALLOW)))
        assertFalse(ActivityFilter.ALLOWED.matches(event(decision = ApprovalDecision.DENY)))
        assertTrue(ActivityFilter.SKIPPED.matches(event(decision = ApprovalDecision.DENY)))
        assertTrue(ActivityFilter.SKIPPED.matches(event(decision = ApprovalDecision.SKIP)))
        assertTrue(ActivityFilter.BLOCKED.matches(event(decision = ApprovalDecision.BLOCKED)))
        assertTrue(ActivityFilter.FAILED.matches(event(decision = ApprovalDecision.FAILED)))
        assertFalse(ActivityFilter.FAILED.matches(event(decision = ApprovalDecision.ALLOW)))
    }

    @Test fun targetSummaryKeepsFullPathAndNeverDropsDirectories() {
        assertEquals(
            "jamesandrs/9router-rs · main · docs/DEVICE-AB.md",
            targetSummary(event()),
        )
        assertTrue(targetSummary(event(targetPath = "src/app/index.ts")).contains("src/app/index.ts"))
        assertEquals("github.com", targetSummary(event(repository = null, branchRef = null, targetPath = null)))
    }

    @Test fun triggerBadgeMapsBackgroundStackToggleSerial() {
        assertEquals("bg", triggerBadge(event(appState = "background")))
        assertEquals("stack 2/3", triggerBadge(event(queuePosition = 2, queueTotal = 3)))
        assertEquals("toggle", triggerBadge(event(triggerSource = "manual_toggle")))
        assertEquals("serial", triggerBadge(event()))
    }

    @Test fun revokeTrustOnlyWhenCreatedTrustRule() {
        assertTrue(shouldShowRevokeTrust(event(createdTrustRule = true)))
        assertFalse(shouldShowRevokeTrust(event(createdTrustRule = false)))
    }

    @Test fun quickActionsRespectHardBlockAndAllowQuickActionsFlag() {
        val request = com.bidunnn.musehub.core.automation.ApprovalRequest(
            approvalId = "ap_q",
            accountId = "acc_1",
            category = ApprovalCategory.ACTION,
            targetHost = "github.com",
            summary = "Delete a GitHub file",
            availableButtons = listOf(com.bidunnn.musehub.core.automation.ButtonOption.ALLOW_ONCE, com.bidunnn.musehub.core.automation.ButtonOption.DENY),
            detectedAtMs = 0L,
        )
        val hard = com.bidunnn.musehub.core.automation.PendingApproval(request, "Main", true, "blocked", allowQuickActions = false)
        val reviewOnly = com.bidunnn.musehub.core.automation.PendingApproval(request, "Main", false, "watch", allowQuickActions = false)
        val standard = com.bidunnn.musehub.core.automation.PendingApproval(request, "Main", false, "watch", allowQuickActions = true)
        assertEquals(ApprovalQuickActionKind.HARD_BLOCKED, quickActionKind(hard))
        assertEquals(ApprovalQuickActionKind.REVIEW_ONLY, quickActionKind(reviewOnly))
        assertEquals(ApprovalQuickActionKind.STANDARD, quickActionKind(standard))
    }
}
