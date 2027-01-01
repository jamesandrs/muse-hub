package com.bidunnn.musehub.core.automation

import com.bidunnn.musehub.core.database.ApprovalCategory
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class HardSafetyGuardTest {

    private fun req(
        category: ApprovalCategory = ApprovalCategory.ACTION,
        targetHost: String = "github.com",
        toolAction: String = "",
        summary: String = "",
        checkout: Boolean = false,
        permanentDelete: Boolean = false,
    ) = ApprovalRequest(
        approvalId = "ap_1",
        accountId = "acc_1",
        category = category,
        targetHost = targetHost,
        summary = summary,
        availableButtons = listOf(ButtonOption.ALLOW_ONCE, ButtonOption.DENY),
        isCheckoutOrPurchase = checkout,
        isPermanentDelete = permanentDelete,
        detectedAtMs = 1_000L,
        toolAction = toolAction,
    )

    @Test fun deleteGithubFileIsNotBlocked() {
        val r = req(
            toolAction = "Delete a GitHub file",
            summary = "Delete a GitHub file · jamesandrs/9router-rs · main · docs/DEVICE-AB.md",
        )
        assertNull(HardSafetyGuard.blockReason(r))
    }

    @Test fun irreversibleDeletesAreBlocked() {
        listOf(
            "Permanently delete repository",
            "delete account",
            "drop database",
            "delete s3 bucket",
            "wipe all data",
            "This action cannot be undone",
            "Destroy workspace",
        ).forEach { text ->
            assertNotNull("Expected block for toolAction: $text", HardSafetyGuard.blockReason(req(toolAction = text)))
            assertNotNull("Expected block for summary: $text", HardSafetyGuard.blockReason(req(summary = text)))
        }
    }

    @Test fun checkoutPaymentBillingAreBlockedAtAnyTier() {
        listOf(
            ApprovalCategory.CHECKOUT,
            ApprovalCategory.PURCHASE,
            ApprovalCategory.PAYMENT,
            ApprovalCategory.BILLING,
            ApprovalCategory.PERMANENT_DELETE,
        ).forEach { cat ->
            assertNotNull(HardSafetyGuard.blockReason(req(category = cat)))
        }
        assertNotNull(HardSafetyGuard.blockReason(req(toolAction = "Pay $49.00 with Stripe")))
        assertNotNull(HardSafetyGuard.blockReason(req(summary = "Complete checkout for order")))
        assertNotNull(HardSafetyGuard.blockReason(req(targetHost = "stripe.com")))
        assertNotNull(HardSafetyGuard.blockReason(req(checkout = true)))
        assertNotNull(HardSafetyGuard.blockReason(req(permanentDelete = true)))
    }
}
