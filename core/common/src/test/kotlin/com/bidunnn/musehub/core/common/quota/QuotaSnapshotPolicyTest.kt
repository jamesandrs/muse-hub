package com.bidunnn.musehub.core.common.quota

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuotaSnapshotPolicyTest {

    private val nowMs = 1_700_000_000_000L

    @Test
    fun shouldReplaceAcceptsFirstAndNewerReadingsOnly() {
        assertTrue(QuotaSnapshotPolicy.shouldReplace(null, nowMs))
        assertTrue(QuotaSnapshotPolicy.shouldReplace(nowMs - 1, nowMs))
        assertFalse(QuotaSnapshotPolicy.shouldReplace(nowMs, nowMs))
        assertFalse(QuotaSnapshotPolicy.shouldReplace(nowMs, nowMs - 5_000))
    }

    @Test
    fun overdueResetIsMarkedAwaitingResetSyncEvenWithValues() {
        val merged = ParsedQuotaReading(
            weeklyFreePercent = 14,
            resetAtUtcMs = nowMs - 10_000,
            capturedAtMs = nowMs,
        )
        assertEquals(QuotaSourceStatus.AWAITING_RESET_SYNC, QuotaSnapshotPolicy.sourceStatus(merged, nowMs))
    }

    @Test
    fun missingQuotaValuesAreUnavailable() {
        val merged = ParsedQuotaReading(weeklyFreePercent = null, bonusRawText = "  ", capturedAtMs = nowMs)
        assertEquals(QuotaSourceStatus.UNAVAILABLE, QuotaSnapshotPolicy.sourceStatus(merged, nowMs))
    }

    @Test
    fun readableValuesAreFresh() {
        val merged = ParsedQuotaReading(weeklyFreePercent = 72, capturedAtMs = nowMs)
        assertEquals(QuotaSourceStatus.FRESH, QuotaSnapshotPolicy.sourceStatus(merged, nowMs))
    }
}
