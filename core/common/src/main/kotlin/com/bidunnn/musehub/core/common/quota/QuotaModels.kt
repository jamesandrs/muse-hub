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
    val bonusPercentRemaining: Int? = null,
    val bonusLeftText: String? = null,
    val bonusNeverExpires: Boolean = false,
    val bonusStale: Boolean = false,
    val resetAtUtcMs: Long? = null,
    val attributionItems: List<QuotaAttributionItem> = emptyList(),
    val capturedAtMs: Long,
    val unlimited: Boolean = false,
    val depleted: Boolean = false,
) {
    val neverExpires: Boolean get() = bonusNeverExpires
}

data class QuotaParseResult(
    val reading: ParsedQuotaReading?,
    val matchedFields: List<String> = emptyList(),
    val unmatchedFields: List<String> = emptyList(),
    val unmatchedKeys: List<String> = emptyList(),
    val reason: String? = null,
)

data class QuotaPriorValues(
    val weeklyFreePercent: Int? = null,
    val bonusRemainingValue: Double? = null,
    val bonusUnitLabel: String? = null,
    val bonusRawText: String? = null,
    val bonusPercentRemaining: Int? = null,
    val bonusLeftText: String? = null,
    val bonusNeverExpires: Boolean = false,
    val bonusStale: Boolean = false,
    val resetAtUtcMs: Long? = null,
)

object QuotaBonusFormatter {
    fun display(
        raw: String?,
        percentRemaining: Int?,
        leftText: String?,
        remainingValue: Double?,
        unitLabel: String?,
        neverExpires: Boolean,
        stale: Boolean,
    ): String? {
        val base = raw?.takeIf { it.isNotBlank() } ?: buildList {
            if (percentRemaining != null) add("$percentRemaining% remaining")
            if (!leftText.isNullOrBlank()) {
                add(leftText)
            } else if (remainingValue != null) {
                add(listOfNotNull(formatNumber(remainingValue), unitLabel?.takeIf { it.isNotBlank() }).joinToString(" "))
            }
            if (neverExpires) add("Never expires")
        }.takeIf { it.isNotEmpty() }?.joinToString(" · ")
        if (base == null) return null
        return if (stale) "$base · stale" else base
    }

    fun compose(
        percentRemaining: Int?,
        leftText: String?,
        remainingValue: Double?,
        unitLabel: String?,
        neverExpires: Boolean,
    ): String? = display(
        raw = null,
        percentRemaining = percentRemaining,
        leftText = leftText,
        remainingValue = remainingValue,
        unitLabel = unitLabel,
        neverExpires = neverExpires,
        stale = false,
    )

    private fun formatNumber(value: Double): String =
        if (value % 1.0 == 0.0) value.toLong().toString() else String.format(java.util.Locale.US, "%.1f", value)
}

object QuotaSchemaKeys {
    private val ALLOWED_TYPES = setOf("string", "number", "boolean", "object", "array", "null")
    private val KEY_PATTERN = Regex("^[A-Za-z0-9_.$-]{1,64}$")
    private val SENSITIVE_KEY = Regex("(?i)(auth|secret|password|passwd|cookie|session|authorization)")

    fun sanitize(raw: Iterable<String>): List<String> = raw.asSequence().mapNotNull { entry ->
        val idx = entry.lastIndexOf(':')
        if (idx <= 0 || idx == entry.lastIndex) return@mapNotNull null
        val key = entry.substring(0, idx)
        val type = entry.substring(idx + 1)
        if (type !in ALLOWED_TYPES) return@mapNotNull null
        if (!KEY_PATTERN.matches(key)) return@mapNotNull null
        if (SENSITIVE_KEY.containsMatchIn(key)) return@mapNotNull null
        "$key:$type"
    }.distinct().take(60).toList()
}

object QuotaReadingMerge {
    fun merge(prior: QuotaPriorValues?, reading: ParsedQuotaReading, nowMs: Long): ParsedQuotaReading {
        if (prior == null) return reading
        val priorResetPassed = prior.resetAtUtcMs != null && nowMs >= prior.resetAtUtcMs
        val resetChanged = reading.resetAtUtcMs != null &&
            prior.resetAtUtcMs != null &&
            reading.resetAtUtcMs != prior.resetAtUtcMs
        val crossedBoundary = priorResetPassed || resetChanged
        val weekly = when {
            reading.unlimited -> 100
            reading.depleted -> 0
            reading.weeklyFreePercent != null -> reading.weeklyFreePercent
            crossedBoundary -> null
            else -> prior.weeklyFreePercent
        }
        val carryExtras = !crossedBoundary && !reading.unlimited && !reading.depleted
        val readingHasBonus = reading.bonusRemainingValue != null ||
            reading.bonusPercentRemaining != null ||
            reading.bonusRawText != null ||
            reading.bonusUnitLabel != null ||
            reading.bonusLeftText != null ||
            reading.bonusNeverExpires
        val priorHasBonus = prior.bonusRemainingValue != null ||
            prior.bonusPercentRemaining != null ||
            prior.bonusRawText != null ||
            prior.bonusUnitLabel != null ||
            prior.bonusLeftText != null ||
            prior.bonusNeverExpires
        val carryBonus = carryExtras && priorHasBonus
        val bonusValue = reading.bonusRemainingValue ?: if (carryExtras) prior.bonusRemainingValue else null
        val bonusUnit = reading.bonusUnitLabel ?: if (carryExtras) prior.bonusUnitLabel else null
        val bonusRaw = reading.bonusRawText ?: if (carryExtras && !readingHasBonus) prior.bonusRawText else null
        val bonusPercent = reading.bonusPercentRemaining ?: if (carryExtras) prior.bonusPercentRemaining else null
        val bonusLeft = reading.bonusLeftText ?: if (carryExtras) prior.bonusLeftText else null
        val bonusNever = if (readingHasBonus) reading.bonusNeverExpires else if (carryExtras) prior.bonusNeverExpires else false
        val bonusStale = !readingHasBonus && carryBonus
        val reset = reading.resetAtUtcMs ?: if (!crossedBoundary) prior.resetAtUtcMs else null
        return reading.copy(
            weeklyFreePercent = weekly,
            bonusRemainingValue = bonusValue,
            bonusUnitLabel = bonusUnit,
            bonusRawText = bonusRaw,
            bonusPercentRemaining = bonusPercent,
            bonusLeftText = bonusLeft,
            bonusNeverExpires = bonusNever,
            bonusStale = bonusStale,
            resetAtUtcMs = reset,
        )
    }
}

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
        val hasBonusItem = explicitItems.any {
            it.bucketKind == QuotaBucketKind.ADDITIONAL || it.bucketKind == QuotaBucketKind.BONUS
        }
        val bonusItem = if (hasBonusItem) null else buildBonusItem(reading)
        val tier1Items = if (bonusItem != null) explicitItems + bonusItem else explicitItems
        if (tier1Items.isNotEmpty()) {
            return ResolvedAttribution(
                tier = QuotaAttributionTier.TIER_1_EXPLICIT,
                estimatedDeltaPercent = null,
                items = tier1Items,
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

    private fun buildBonusItem(reading: ParsedQuotaReading): QuotaAttributionItem? {
        val hasStructuredBonus = reading.bonusPercentRemaining != null ||
            reading.bonusRemainingValue != null ||
            !reading.bonusLeftText.isNullOrBlank()
        if (!hasStructuredBonus) return null
        val label = buildString {
            append("Additional tokens")
            if (reading.bonusNeverExpires) append(" · Never expires")
            if (reading.bonusStale) append(" · stale")
        }
        return QuotaAttributionItem(
            bucketKind = QuotaBucketKind.ADDITIONAL,
            label = label,
            remainingValue = reading.bonusRemainingValue,
            unitLabel = reading.bonusLeftText ?: reading.bonusUnitLabel,
            percentRemaining = reading.bonusPercentRemaining,
            isEstimated = false,
        )
    }

    private fun sameResetCycle(
        prevResetMs: Long?,
        currResetMs: Long?,
        prevCapturedMs: Long,
        currCapturedMs: Long,
    ): Boolean {
        if (currCapturedMs <= prevCapturedMs) return false
        if (prevResetMs == null || currResetMs == null) return false
        if (currCapturedMs >= prevResetMs) return false
        return prevResetMs == currResetMs
    }
}
