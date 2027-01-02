package com.bidunnn.musehub.core.common.quota

/**
 * Pure rules the repository applies before persisting a quota reading.
 */
object QuotaSnapshotPolicy {

    fun shouldReplace(previousCapturedAtMs: Long?, incomingCapturedAtMs: Long): Boolean =
        previousCapturedAtMs == null || incomingCapturedAtMs > previousCapturedAtMs

    fun sourceStatus(merged: ParsedQuotaReading, nowMs: Long): QuotaSourceStatus {
        val resetMs = merged.resetAtUtcMs
        return when {
            resetMs != null && nowMs >= resetMs -> QuotaSourceStatus.AWAITING_RESET_SYNC
            merged.weeklyFreePercent == null &&
                merged.bonusRemainingValue == null &&
                merged.bonusRawText.isNullOrBlank() &&
                merged.bonusPercentRemaining == null &&
                merged.bonusLeftText.isNullOrBlank() -> QuotaSourceStatus.UNAVAILABLE
            else -> QuotaSourceStatus.FRESH
        }
    }
}
