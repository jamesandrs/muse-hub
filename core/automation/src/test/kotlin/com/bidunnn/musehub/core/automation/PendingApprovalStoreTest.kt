package com.bidunnn.musehub.core.automation

import com.bidunnn.musehub.core.database.ApprovalCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingApprovalStoreTest {
    private fun request(id: String, accountId: String = "acc_1") = ApprovalRequest(
        approvalId = id,
        accountId = accountId,
        category = ApprovalCategory.ACTION,
        targetHost = "github.com",
        summary = "Delete a GitHub file",
        availableButtons = listOf(ButtonOption.ALLOW_ONCE, ButtonOption.DENY),
        detectedAtMs = 0L,
    )

    private fun pending(id: String, accountId: String = "acc_1") =
        PendingApproval(request(id, accountId), "Research", false, "watch", allowQuickActions = true)

    @Test fun reconcileRemovesStaleRowsOnlyAfterGracePeriod() {
        val store = PendingApprovalStore()
        store.upsert(pending("ap_1"))
        store.upsert(pending("ap_2"))

        val first = store.reconcileAccount("acc_1", liveIds = setOf("ap_2"), hasCollapsedBanner = false, graceMs = 3_000L, nowMs = 1_000L)
        assertTrue(first.isEmpty())
        assertNotNull(store.find("ap_1"))

        val second = store.reconcileAccount("acc_1", liveIds = setOf("ap_2"), hasCollapsedBanner = false, graceMs = 3_000L, nowMs = 4_000L)
        assertEquals(listOf("ap_1"), second.map { it.request.approvalId })
        assertNull(store.find("ap_1"))
        assertNotNull(store.find("ap_2"))
    }

    @Test fun collapsedBannerRetainsRowsWithoutLiveCards() {
        val store = PendingApprovalStore()
        store.upsert(pending("ap_1"))
        val removed = store.reconcileAccount("acc_1", liveIds = emptySet(), hasCollapsedBanner = true, graceMs = 0L, nowMs = 10_000L)
        assertTrue(removed.isEmpty())
        assertNotNull(store.find("ap_1"))
    }

    @Test fun liveCardClearsDisappearanceGrace() {
        val store = PendingApprovalStore()
        store.upsert(pending("ap_1"))
        store.reconcileAccount("acc_1", liveIds = emptySet(), hasCollapsedBanner = false, graceMs = 3_000L, nowMs = 1_000L)
        store.reconcileAccount("acc_1", liveIds = setOf("ap_1"), hasCollapsedBanner = false, graceMs = 3_000L, nowMs = 2_000L)
        val removed = store.reconcileAccount("acc_1", liveIds = emptySet(), hasCollapsedBanner = false, graceMs = 3_000L, nowMs = 3_000L)
        assertTrue("grace must restart after card reappears", removed.isEmpty())
    }

    @Test fun clearAccountRemovesOnlyThatAccount() {
        val store = PendingApprovalStore()
        store.upsert(pending("a1", "acc_1"))
        store.upsert(pending("b1", "acc_2"))
        store.clearAccount("acc_1")
        assertNull(store.find("a1"))
        assertNotNull(store.find("b1"))
    }
}
