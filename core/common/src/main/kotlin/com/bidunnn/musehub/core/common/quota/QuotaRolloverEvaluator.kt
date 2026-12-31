package com.bidunnn.musehub.core.common.quota

import java.time.Clock

class QuotaRolloverEvaluator(
    private val clock: Clock,
    private val staleAfterMs: Long = DEFAULT_STALE_AFTER_MS,
) {
    fun evaluate(
        weeklyFreePercent: Int?,
        resetAtUtcMs: Long?,
        fetchedAtMs: Long?,
    ): EvaluatedQuotaStatus {
        val nowMs = clock.millis()
        val clamped = weeklyFreePercent?.coerceIn(0, 100)
        val health = when {
            clamped == null -> QuotaHealth.UNAVAILABLE
            clamped == 0 -> QuotaHealth.EXCEEDED
            clamped < LOW_QUOTA_THRESHOLD -> QuotaHealth.LOW
            else -> QuotaHealth.HEALTHY
        }
        val sourceStatus = when {
            resetAtUtcMs != null && nowMs >= resetAtUtcMs -> QuotaSourceStatus.AWAITING_RESET_SYNC
            clamped == null && fetchedAtMs == null -> QuotaSourceStatus.UNAVAILABLE
            clamped == null -> QuotaSourceStatus.UNAVAILABLE
            fetchedAtMs != null && nowMs - fetchedAtMs > staleAfterMs -> QuotaSourceStatus.STALE
            else -> QuotaSourceStatus.FRESH
        }
        return EvaluatedQuotaStatus(
            weeklyFreePercent = clamped,
            health = health,
            sourceStatus = sourceStatus,
        )
    }

    companion object {
        const val LOW_QUOTA_THRESHOLD = 20
        const val DEFAULT_STALE_AFTER_MS = 6 * 3_600_000L
    }
}
