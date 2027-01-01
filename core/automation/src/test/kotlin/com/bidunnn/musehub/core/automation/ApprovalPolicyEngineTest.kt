package com.bidunnn.musehub.core.automation

import com.bidunnn.musehub.core.database.ApprovalCategory
import com.bidunnn.musehub.core.database.ApprovalDecision
import com.bidunnn.musehub.core.database.ApprovalRuleEntity
import com.bidunnn.musehub.core.database.AutoApproveLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApprovalPolicyEngineTest {

    private fun req(
        id: String = "ap_1",
        category: ApprovalCategory = ApprovalCategory.UPLOAD,
        targetHost: String = "docs.google.com",
        summary: String = "Upload 2 files",
        buttons: List<ButtonOption> = listOf(ButtonOption.ALLOW_ONCE, ButtonOption.ALWAYS_ALLOW),
        hasCheckoutFlag: Boolean = false,
        hasDeleteFlag: Boolean = false,
    ) = ApprovalRequest(
        approvalId = id,
        accountId = "acc_1",
        category = category,
        targetHost = targetHost,
        summary = summary,
        availableButtons = buttons,
        isCheckoutOrPurchase = hasCheckoutFlag,
        isPermanentDelete = hasDeleteFlag,
        isUnopenedCard = false,
        detectedAtMs = 1_000L,
    )

    private fun rule(host: String, category: ApprovalCategory = ApprovalCategory.UPLOAD, subdomains: Boolean = false, decision: ApprovalDecision = ApprovalDecision.ALLOW) =
        ApprovalRuleEntity("r1", "acc_1", category, host, subdomains, null, decision, 0L)

    @Test fun hardBlocksAllSensitiveCategoriesAndHeuristicsEvenOnL3() {
        listOf(
            ApprovalCategory.CHECKOUT,
            ApprovalCategory.PURCHASE,
            ApprovalCategory.PAYMENT,
            ApprovalCategory.BILLING,
            ApprovalCategory.PERMANENT_DELETE,
        ).forEach { cat ->
            val res = ApprovalPolicyEngine.evaluate(req(category = cat), AutoApproveLevel.L3_AUTO, listOf(rule("docs.google.com", ApprovalCategory.UPLOAD)))
            assertTrue("Expected hard block for $cat", res is DecisionOutcome.HardBlocked)
        }
        assertTrue(ApprovalPolicyEngine.evaluate(req(hasCheckoutFlag = true), AutoApproveLevel.L3_AUTO, emptyList()) is DecisionOutcome.HardBlocked)
        assertTrue(ApprovalPolicyEngine.evaluate(req(hasDeleteFlag = true), AutoApproveLevel.L3_AUTO, emptyList()) is DecisionOutcome.HardBlocked)
        assertTrue(ApprovalPolicyEngine.evaluate(req(category = ApprovalCategory.ACTION, targetHost = "stripe.com", summary = "Pay $49.00 via Link by Stripe"), AutoApproveLevel.L3_AUTO, emptyList()) is DecisionOutcome.HardBlocked)
        assertTrue(ApprovalPolicyEngine.evaluate(req(category = ApprovalCategory.ACTION, targetHost = "aws.amazon.com", summary = "Permanently delete S3 bucket"), AutoApproveLevel.L3_AUTO, emptyList()) is DecisionOutcome.HardBlocked)
    }

    @Test fun respectsL0AndL1NotificationOnlyBehavior() {
        val l0 = ApprovalPolicyEngine.evaluate(req(), AutoApproveLevel.L0_OFF, listOf(rule("docs.google.com")))
        assertTrue(l0 is DecisionOutcome.NotifyOnly)
        assertFalse((l0 as DecisionOutcome.NotifyOnly).allowQuickActions)

        val l1 = ApprovalPolicyEngine.evaluate(req(), AutoApproveLevel.L1_WATCH, listOf(rule("docs.google.com")))
        assertTrue(l1 is DecisionOutcome.NotifyOnly)
        assertTrue((l1 as DecisionOutcome.NotifyOnly).allowQuickActions)
    }

    @Test fun enforcesExactAndSubdomainTrustAndRejectsLookalikesOnL2() {
        val exactRule = listOf(rule("google.com", subdomains = false))
        assertTrue(ApprovalPolicyEngine.evaluate(req(targetHost = "google.com"), AutoApproveLevel.L2_TRUST, exactRule) is DecisionOutcome.AutoApprove)
        assertTrue(ApprovalPolicyEngine.evaluate(req(targetHost = "docs.google.com"), AutoApproveLevel.L2_TRUST, exactRule) is DecisionOutcome.NotifyOnly)

        val subRule = listOf(rule("google.com", subdomains = true))
        assertTrue(ApprovalPolicyEngine.evaluate(req(targetHost = "docs.google.com"), AutoApproveLevel.L2_TRUST, subRule) is DecisionOutcome.AutoApprove)
        assertTrue(ApprovalPolicyEngine.evaluate(req(targetHost = "evilgoogle.com"), AutoApproveLevel.L2_TRUST, subRule) is DecisionOutcome.NotifyOnly)
        assertTrue(ApprovalPolicyEngine.evaluate(req(targetHost = "google.com.evil.com"), AutoApproveLevel.L2_TRUST, subRule) is DecisionOutcome.NotifyOnly)

        val denyRule = listOf(rule("docs.google.com", decision = ApprovalDecision.DENY))
        assertTrue(ApprovalPolicyEngine.evaluate(req(targetHost = "docs.google.com"), AutoApproveLevel.L2_TRUST, denyRule) is DecisionOutcome.AutoDeny)
    }

    @Test fun l3PrefersAlwaysRecipientThenAlwaysAllowThenAllowOnce() {
        val r1 = ApprovalPolicyEngine.evaluate(req(buttons = listOf(ButtonOption.ALLOW_ONCE, ButtonOption.ALWAYS_ALLOW, ButtonOption.ALWAYS_RECIPIENT)), AutoApproveLevel.L3_AUTO, emptyList()) as DecisionOutcome.AutoApprove
        assertEquals(ButtonOption.ALWAYS_RECIPIENT, r1.chosenButton)

        val r2 = ApprovalPolicyEngine.evaluate(req(buttons = listOf(ButtonOption.ALLOW_ONCE, ButtonOption.ALWAYS_ALLOW)), AutoApproveLevel.L3_AUTO, emptyList()) as DecisionOutcome.AutoApprove
        assertEquals(ButtonOption.ALWAYS_ALLOW, r2.chosenButton)

        val r3 = ApprovalPolicyEngine.evaluate(req(buttons = listOf(ButtonOption.ALLOW_ONCE)), AutoApproveLevel.L3_AUTO, emptyList()) as DecisionOutcome.AutoApprove
        assertEquals(ButtonOption.ALLOW_ONCE, r3.chosenButton)
    }

    @Test fun connectorReadParticipatesInL2TrustAndL3Auto() {
        val l2 = ApprovalPolicyEngine.evaluate(
            req(category = ApprovalCategory.CONNECTOR_READ, targetHost = "github.com", summary = "List issues on GitHub? Allow Deny"),
            AutoApproveLevel.L2_TRUST,
            listOf(rule("github.com", category = ApprovalCategory.CONNECTOR_READ)),
        )
        assertTrue(l2 is DecisionOutcome.AutoApprove)

        val l2Untrusted = ApprovalPolicyEngine.evaluate(
            req(category = ApprovalCategory.CONNECTOR_READ, targetHost = "github.com"),
            AutoApproveLevel.L2_TRUST,
            emptyList(),
        )
        assertTrue(l2Untrusted is DecisionOutcome.NotifyOnly)

        val l3 = ApprovalPolicyEngine.evaluate(
            req(category = ApprovalCategory.CONNECTOR_READ, targetHost = "github.com"),
            AutoApproveLevel.L3_AUTO,
            emptyList(),
        )
        assertTrue(l3 is DecisionOutcome.AutoApprove)
    }

    @Test fun deleteGithubFileAutoApprovesAtL3WhileIrreversibleAndPaymentStayBlocked() {
        val deleteFile = req(
            category = ApprovalCategory.ACTION,
            targetHost = "github.com",
            summary = "Delete a GitHub file · jamesandrs/9router-rs · main · docs/DEVICE-AB.md",
        ).copy(toolAction = "Delete a GitHub file")
        assertTrue(
            "Delete a GitHub file is a reversible git action",
            ApprovalPolicyEngine.evaluate(deleteFile, AutoApproveLevel.L3_AUTO, emptyList()) is DecisionOutcome.AutoApprove,
        )

        listOf(
            "Permanently delete repository",
            "delete account",
            "drop database",
            "delete s3 bucket",
            "Complete checkout for order",
            "Pay $49.00 with Stripe",
        ).forEach { action ->
            val blocked = req(
                category = ApprovalCategory.ACTION,
                targetHost = "github.com",
                summary = action,
            ).copy(toolAction = action)
            assertTrue(
                "Expected hard block at L3 for: $action",
                ApprovalPolicyEngine.evaluate(blocked, AutoApproveLevel.L3_AUTO, emptyList()) is DecisionOutcome.HardBlocked,
            )
        }
    }
}
