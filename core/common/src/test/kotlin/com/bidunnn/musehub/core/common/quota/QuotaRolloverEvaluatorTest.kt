package com.bidunnn.musehub.core.common.quota

import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class QuotaRolloverEvaluatorTest {

    private val nowMs = 1_700_000_000_000L
    private val clock = Clock.fixed(Instant.ofEpochMilli(nowMs), ZoneOffset.UTC)
    private val evaluator = QuotaRolloverEvaluator(clock)

    @Test
    fun twentyPercentIsHealthy() {
        val result = evaluator.evaluate(20, nowMs + 86_400_000L, nowMs - 1_000L)
        assertEquals(QuotaHealth.HEALTHY, result.health)
        assertEquals(QuotaSourceStatus.FRESH, result.sourceStatus)
        assertEquals(20, result.weeklyFreePercent)
    }

    @Test
    fun nineteenAndOnePercentAreLow() {
        assertEquals(QuotaHealth.LOW, evaluator.evaluate(19, nowMs + 86_400_000L, nowMs - 1_000L).health)
        assertEquals(QuotaHealth.LOW, evaluator.evaluate(1, nowMs + 86_400_000L, nowMs - 1_000L).health)
    }

    @Test
    fun zeroPercentIsExceeded() {
        val result = evaluator.evaluate(0, nowMs + 86_400_000L, nowMs - 1_000L)
        assertEquals(QuotaHealth.EXCEEDED, result.health)
        assertEquals(0, result.weeklyFreePercent)
    }

    @Test
    fun nullPercentIsUnavailable() {
        val result = evaluator.evaluate(null, null, null)
        assertEquals(QuotaHealth.UNAVAILABLE, result.health)
        assertEquals(QuotaSourceStatus.UNAVAILABLE, result.sourceStatus)
    }

    @Test
    fun resetDueTransitionsToAwaitingResetSyncWithoutInventing100Percent() {
        val atBoundary = evaluator.evaluate(17, nowMs, nowMs - 60_000L)
        assertEquals(QuotaSourceStatus.AWAITING_RESET_SYNC, atBoundary.sourceStatus)
        assertEquals(17, atBoundary.weeklyFreePercent)
        assertEquals(QuotaHealth.LOW, atBoundary.health)

        val overdue = evaluator.evaluate(0, nowMs - 3_600_000L, nowMs - 7_200_000L)
        assertEquals(QuotaSourceStatus.AWAITING_RESET_SYNC, overdue.sourceStatus)
        assertEquals(0, overdue.weeklyFreePercent)
        assertEquals(QuotaHealth.EXCEEDED, overdue.health)
    }

    @Test
    fun oldFetchMarksSnapshotStale() {
        val result = evaluator.evaluate(64, nowMs + 86_400_000L, nowMs - (7 * 3_600_000L))
        assertEquals(QuotaSourceStatus.STALE, result.sourceStatus)
        assertEquals(QuotaHealth.HEALTHY, result.health)
    }

    @Test
    fun missingFetchTimestampWithKnownPercentIsStaleNotFresh() {
        val result = evaluator.evaluate(64, nowMs + 86_400_000L, null)
        assertEquals(QuotaSourceStatus.STALE, result.sourceStatus)
        assertEquals(QuotaHealth.HEALTHY, result.health)
    }

    @Test
    fun missingPercentWithFetchTimestampIsUnavailable() {
        val result = evaluator.evaluate(null, nowMs + 86_400_000L, nowMs - 1_000L)
        assertEquals(QuotaSourceStatus.UNAVAILABLE, result.sourceStatus)
        assertEquals(QuotaHealth.UNAVAILABLE, result.health)
    }
}
