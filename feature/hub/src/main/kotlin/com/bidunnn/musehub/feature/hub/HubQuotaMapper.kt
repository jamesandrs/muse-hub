package com.bidunnn.musehub.feature.hub

import com.bidunnn.musehub.core.common.quota.HandoffCandidate
import com.bidunnn.musehub.core.common.quota.QuotaAccountCandidate
import com.bidunnn.musehub.core.common.quota.QuotaAttributionTier
import com.bidunnn.musehub.core.common.quota.QuotaBonusFormatter
import com.bidunnn.musehub.core.common.quota.QuotaBucketKind
import com.bidunnn.musehub.core.common.quota.QuotaHandoffAdvisor
import com.bidunnn.musehub.core.common.quota.QuotaHealth
import com.bidunnn.musehub.core.common.quota.QuotaRolloverEvaluator
import com.bidunnn.musehub.core.common.quota.QuotaSourceStatus
import com.bidunnn.musehub.core.common.quota.ResetCountdownFormatter
import com.bidunnn.musehub.core.database.AccountEntity
import com.bidunnn.musehub.core.database.QuotaAttributionItemEntity
import com.bidunnn.musehub.core.database.QuotaSnapshotEntity
import com.bidunnn.musehub.core.ui.components.QuotaAttributionItemUi
import com.bidunnn.musehub.core.ui.components.QuotaAttributionSheetUi
import com.bidunnn.musehub.core.ui.components.QuotaExceededBannerUi
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

data class HubQuotaSummary(
    val exceeded: List<QuotaExceededBannerUi> = emptyList(),
    val handoff: HandoffCandidate? = null,
    val awaitingResetAccountIds: Set<String> = emptySet(),
)

object HubQuotaMapper {
    private val LAST_READ_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("MMM dd, HH:mm 'UTC'", Locale.US)

    fun buildSummary(
        accounts: List<AccountEntity>,
        snapshotsByAccount: Map<String, QuotaSnapshotEntity>,
        itemsBySnapshot: Map<String, List<QuotaAttributionItemEntity>>,
        clock: Clock,
    ): HubQuotaSummary {
        val evaluator = QuotaRolloverEvaluator(clock)
        val formatter = ResetCountdownFormatter(clock)
        val exceeded = mutableListOf<QuotaExceededBannerUi>()
        val awaiting = mutableSetOf<String>()

        accounts.forEach { acc ->
            val snap = snapshotsByAccount[acc.id]
            val freeItemPct = snap?.id?.let { id ->
                itemsBySnapshot[id]?.firstOrNull { it.bucketKind == QuotaBucketKind.FREE_WEEKLY }?.percentRemaining
            }
            val pct = snap?.weeklyFreePercent ?: acc.quotaWeeklyPercent ?: freeItemPct
            val resetMs = snap?.resetAtUtcMs ?: acc.quotaResetAtUtcMs
            val fetchedMs = snap?.capturedAtMs ?: acc.quotaFetchedAtMs
            val evaluated = evaluator.evaluate(pct, resetMs, fetchedMs)
            if (evaluated.sourceStatus == QuotaSourceStatus.AWAITING_RESET_SYNC) {
                awaiting.add(acc.id)
            }
            if (!acc.isSleeping && evaluated.health == QuotaHealth.EXCEEDED) {
                exceeded.add(
                    QuotaExceededBannerUi(
                        accountId = acc.id,
                        accountName = acc.displayName,
                        bonusText = formatBonus(snap, acc),
                        lastSyncedText = formatLastRead(fetchedMs),
                        resetCountdownText = formatter.format(resetMs),
                    ),
                )
            }
        }

        val candidates = accounts.map { acc ->
            val snap = snapshotsByAccount[acc.id]
            QuotaAccountCandidate(
                id = acc.id,
                displayName = acc.displayName,
                weeklyFreePercent = (snap?.weeklyFreePercent ?: acc.quotaWeeklyPercent)?.coerceIn(0, 100),
                isSleeping = acc.isSleeping,
            )
        }
        return HubQuotaSummary(
            exceeded = exceeded,
            handoff = QuotaHandoffAdvisor.suggest(candidates),
            awaitingResetAccountIds = awaiting,
        )
    }

    fun buildAttributionSheet(
        account: AccountEntity,
        snapshot: QuotaSnapshotEntity?,
        items: List<QuotaAttributionItemEntity>,
        clock: Clock,
    ): QuotaAttributionSheetUi {
        val evaluator = QuotaRolloverEvaluator(clock)
        val formatter = ResetCountdownFormatter(clock)
        val freeWeeklyItemPct = items.firstOrNull { it.bucketKind == QuotaBucketKind.FREE_WEEKLY }?.percentRemaining
        val pct = snapshot?.weeklyFreePercent ?: account.quotaWeeklyPercent ?: freeWeeklyItemPct
        val resetMs = snapshot?.resetAtUtcMs ?: account.quotaResetAtUtcMs
        val fetchedMs = snapshot?.capturedAtMs ?: account.quotaFetchedAtMs
        val evaluated = evaluator.evaluate(pct, resetMs, fetchedMs)

        val sourceLabel = when (evaluated.sourceStatus) {
            QuotaSourceStatus.FRESH -> "Fresh"
            QuotaSourceStatus.STALE -> "Stale"
            QuotaSourceStatus.AWAITING_RESET_SYNC -> "Awaiting reset sync"
            QuotaSourceStatus.UNAVAILABLE -> "Unavailable"
        }
        val tierLabel = when (snapshot?.attributionTier) {
            QuotaAttributionTier.TIER_1_EXPLICIT -> "Verified breakdown"
            QuotaAttributionTier.TIER_2_ESTIMATED_DELTA -> "Estimated delta"
            QuotaAttributionTier.TIER_3_UNAVAILABLE, null -> "Unavailable (—)"
        }
        val uiItems = items.map { item ->
            val unitLabel = item.unitLabel
            val valueText = when {
                item.isEstimated && item.remainingValue != null -> {
                    val delta = item.remainingValue!!.toInt()
                    val sign = if (delta >= 0) "-" else "+"
                    "$sign${kotlin.math.abs(delta)}% since last read"
                }
                unitLabel != null && unitLabel.contains("tokens", ignoreCase = true) &&
                    unitLabel.contains("left", ignoreCase = true) -> {
                    val pct = item.percentRemaining?.let { "$it% · " }.orEmpty()
                    val tokenText = if (item.remainingValue != null && unitLabel.none { it.isDigit() }) {
                        "${formatNumeric(item.remainingValue!!)} $unitLabel"
                    } else {
                        unitLabel
                    }
                    "$pct$tokenText"
                }
                item.remainingValue != null -> {
                    val rem = formatNumeric(item.remainingValue!!)
                    val lim = item.limitValue?.let { " / ${formatNumeric(it)}" }.orEmpty()
                    val unit = item.unitLabel?.let { " $it" }.orEmpty()
                    "$rem$lim$unit"
                }
                item.percentRemaining != null -> "${item.percentRemaining}%"
                else -> "—"
            }
            QuotaAttributionItemUi(
                label = item.label,
                valueText = valueText,
                isEstimated = item.isEstimated,
            )
        }

        return QuotaAttributionSheetUi(
            accountId = account.id,
            accountName = account.displayName,
            weeklyPercentText = evaluated.weeklyFreePercent?.let { "$it%" } ?: "—",
            isExceeded = evaluated.health == QuotaHealth.EXCEEDED,
            isAwaitingResetSync = evaluated.sourceStatus == QuotaSourceStatus.AWAITING_RESET_SYNC,
            sourceStatusLabel = sourceLabel,
            attributionTierLabel = tierLabel,
            bonusText = formatBonus(snapshot, account),
            bonusStale = snapshot?.bonusStale == true,
            lastSyncedText = formatLastRead(fetchedMs),
            resetCountdownText = formatter.format(resetMs),
            resetUtcText = formatter.formatUtcDateTime(resetMs),
            items = uiItems,
        )
    }

    private fun formatBonus(snapshot: QuotaSnapshotEntity?, account: AccountEntity): String {
        val raw = snapshot?.bonusRawText?.takeIf { it.isNotBlank() }
            ?: account.quotaBonusText?.takeIf { it.isNotBlank() }
        return QuotaBonusFormatter.display(
            raw = raw,
            percentRemaining = snapshot?.bonusPercentRemaining,
            leftText = snapshot?.bonusLeftText,
            remainingValue = snapshot?.bonusRemainingValue,
            unitLabel = snapshot?.bonusUnitLabel,
            neverExpires = snapshot?.bonusNeverExpires == true,
            stale = snapshot?.bonusStale == true,
        ) ?: "—"
    }

    private fun formatLastRead(fetchedMs: Long?): String {
        if (fetchedMs == null || fetchedMs <= 0L) return "—"
        return LAST_READ_FORMATTER.format(Instant.ofEpochMilli(fetchedMs).atOffset(ZoneOffset.UTC))
    }

    private fun formatNumeric(value: Double): String =
        if (value % 1.0 == 0.0) value.toLong().toString() else String.format(Locale.US, "%.1f", value)
}
