package com.bidunnn.musehub.core.automation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingOpenerGateTest {
    @Test
    fun chatTitlesResolvedHistoryAndNonApprovalTabsAreNeverPendingSignals() {
        assertNull(PendingBannerSignal.parse("Review unit 3.1"))
        assertNull(PendingBannerSignal.parse("9router-rs next — device a..."))
        assertNull(PendingBannerSignal.parse("Approvals history"))
        assertNull(PendingBannerSignal.parse("Today"))
        assertNull(PendingBannerSignal.parse("1 scheduled task"))
        assertNull(PendingBannerSignal.parse("Review"))
        assertNull(PendingBannerSignal.parse("Needs review for Review unit 3.1"))
        assertNull(PendingBannerSignal.parse(""))
        assertNull(PendingBannerSignal.parse("Allowed · 42m ago"))
    }

    @Test
    fun genuinePendingSignalsMapToWireKinds() {
        assertEquals(PendingBannerSignal.NEEDS_REVIEW, PendingBannerSignal.parse("Needs review"))
        assertEquals(PendingBannerSignal.NEEDS_REVIEW, PendingBannerSignal.parse("needs_review"))
        assertEquals(PendingBannerSignal.NEEDS_APPROVAL, PendingBannerSignal.parse("Needs approval"))
        assertEquals(PendingBannerSignal.WAITING_FOR_APPROVAL, PendingBannerSignal.parse("Waiting for approval"))
        assertEquals(PendingBannerSignal.PASSING_REVIEW_REQUEST, PendingBannerSignal.parse("Passing review request"))
        assertEquals(PendingBannerSignal.BACKGROUND_SURFACE, PendingBannerSignal.parse("background_surface"))
        assertEquals("needs_review", PendingBannerSignal.NEEDS_REVIEW.wire)
    }

    @Test
    fun emptyPanelBlocksSameSignalButAllowsNewSignal() {
        val gate = PendingApprovalOpenerGate(blockMs = 600_000L)
        assertTrue(gate.isAllowed("acc", PendingBannerSignal.NEEDS_REVIEW, 1_000L))
        gate.markOpened("acc", PendingBannerSignal.NEEDS_REVIEW)
        gate.onPanelResult("acc", PendingBannerSignal.NEEDS_REVIEW, pendingCount = 0, nowMs = 1_500L)

        assertFalse(gate.isAllowed("acc", PendingBannerSignal.NEEDS_REVIEW, 2_000L))
        assertFalse(gate.isAllowed("acc", PendingBannerSignal.NEEDS_REVIEW, 601_000L))
        assertTrue(gate.isAllowed("acc", PendingBannerSignal.NEEDS_REVIEW, 601_500L))
        assertTrue("A different pending signal must be allowed", gate.isAllowed("acc", PendingBannerSignal.NEEDS_APPROVAL, 2_000L))
    }

    @Test
    fun actionableCardsClearBlockAndAllowFutureOpens() {
        val gate = PendingApprovalOpenerGate(blockMs = 600_000L)
        gate.onPanelResult("acc", PendingBannerSignal.NEEDS_REVIEW, pendingCount = 0, nowMs = 1_000L)
        assertFalse(gate.isAllowed("acc", PendingBannerSignal.NEEDS_REVIEW, 2_000L))
        gate.onPanelResult("acc", PendingBannerSignal.NEEDS_REVIEW, pendingCount = 2, nowMs = 3_000L)
        assertTrue(gate.isAllowed("acc", PendingBannerSignal.NEEDS_REVIEW, 4_000L))
    }
}
