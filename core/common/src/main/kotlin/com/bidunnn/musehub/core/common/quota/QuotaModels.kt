package com.bidunnn.musehub.core.common.quota

enum class QuotaSourceStatus {
    FRESH,
    STALE,
    AWAITING_RESET_SYNC,
    UNAVAILABLE,
}

enum class QuotaAttributionTier {
    TIER_1_EXPLICIT,
    TIER_2_ESTIMATED_DELTA,
    TIER_3_UNAVAILABLE,
}

enum class QuotaBucketKind {
    FREE_WEEKLY,
    BONUS,
    ADDITIONAL,
    ESTIMATED_DELTA,
}

enum class QuotaHealth {
    HEALTHY,
    LOW,
    EXCEEDED,
    UNAVAILABLE,
}

data class QuotaAttributionItem(
    val bucketKind: QuotaBucketKind,
    val label: String,
    val remainingValue: Double? = null,
    val limitValue: Double? = null,
    val unitLabel: String? = null,
    val percentRemaining: Int? = null,
    val isEstimated: Boolean = false,
)

data class ParsedQuotaReading(
    val weeklyFreePercent: Int?,
    val bonusRemainingValue: Double? = null,
    val bonusUnitLabel: String? = null,
    val bonusRawText: String? = null,
    val resetAtUtcMs: Long? = null,
    val attributionItems: List<QuotaAttributionItem> = emptyList(),
    val capturedAtMs: Long,
)

data class QuotaPreviousSnapshot(
    val weeklyFreePercent: Int?,
    val resetAtUtcMs: Long?,
    val capturedAtMs: Long,
)

data class ResolvedAttribution(
    val tier: QuotaAttributionTier,
    val estimatedDeltaPercent: Int?,
    val items: List<QuotaAttributionItem>,
)

data class EvaluatedQuotaStatus(
    val weeklyFreePercent: Int?,
    val health: QuotaHealth,
    val sourceStatus: QuotaSourceStatus,
)

data class QuotaRawPayload(
    val rawJson: String?,
    val originUrl: String,
    val capturedAtMs: Long,
)

data class QuotaAccountCandidate(
    val id: String,
    val displayName: String,
    val weeklyFreePercent: Int?,
    val isSleeping: Boolean,
)

data class HandoffCandidate(
    val sourceId: String,
    val sourceName: String,
    val sourcePercent: Int,
    val targetId: String,
    val targetName: String,
    val targetPercent: Int,
)

object QuotaAttributionResolver {
    fun resolve(
        reading: ParsedQuotaReading,
        previous: QuotaPreviousSnapshot?,
    ): ResolvedAttribution {
        val explicitItems = reading.attributionItems.filter { !it.isEstimated }
        if (explicitItems.isNotEmpty()) {
            return ResolvedAttribution(
                tier = QuotaAttributionTier.TIER_1_EXPLICIT,
                estimatedDeltaPercent = null,
                items = explicitItems,
            )
        }
        val currentPct = reading.weeklyFreePercent
        val prevPct = previous?.weeklyFreePercent
        val sameCycle = previous != null &&
            sameResetCycle(previous.resetAtUtcMs, reading.resetAtUtcMs, previous.capturedAtMs, reading.capturedAtMs)
        if (currentPct != null && prevPct != null && sameCycle) {
            val delta = prevPct - currentPct
            return ResolvedAttribution(
                tier = QuotaAttributionTier.TIER_2_ESTIMATED_DELTA,
                estimatedDeltaPercent = delta,
                items = listOf(
                    QuotaAttributionItem(
                        bucketKind = QuotaBucketKind.ESTIMATED_DELTA,
                        label = "Estimated delta",
                        percentRemaining = currentPct,
                        remainingValue = delta.toDouble(),
                        unitLabel = "%",
                        isEstimated = true,
                    ),
                ),
            )
        }
        return ResolvedAttribution(
            tier = QuotaAttributionTier.TIER_3_UNAVAILABLE,
            estimatedDeltaPercent = null,
            items = emptyList(),
        )
    }

    private fun sameResetCycle(
        prevResetMs: Long?,
        currResetMs: Long?,
        prevCapturedMs: Long,
        currCapturedMs: Long,
    ): Boolean {
        if (currCapturedMs <= prevCapturedMs) return false
        if (prevResetMs != null && currCapturedMs >= prevResetMs) return false
        if (prevResetMs != null && currResetMs != null) {
            return prevResetMs == currResetMs
        }
        return true
    }
}
