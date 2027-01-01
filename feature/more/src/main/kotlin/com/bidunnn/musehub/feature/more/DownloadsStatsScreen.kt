package com.bidunnn.musehub.feature.more

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bidunnn.musehub.core.common.quota.QuotaAttributionTier
import com.bidunnn.musehub.core.common.quota.QuotaBonusFormatter
import com.bidunnn.musehub.core.common.quota.QuotaBucketKind
import com.bidunnn.musehub.core.common.quota.QuotaHealth
import com.bidunnn.musehub.core.common.quota.QuotaRolloverEvaluator
import com.bidunnn.musehub.core.common.quota.QuotaSourceStatus
import com.bidunnn.musehub.core.common.quota.ResetCountdownFormatter
import com.bidunnn.musehub.core.database.AccountEntity
import com.bidunnn.musehub.core.database.QuotaAttributionItemEntity
import com.bidunnn.musehub.core.database.QuotaSnapshotEntity
import com.bidunnn.musehub.core.ui.components.MuseAlertTriangleIcon
import com.bidunnn.musehub.core.ui.components.QuotaAttributionItemUi
import com.bidunnn.musehub.core.ui.components.QuotaAttributionSheet
import com.bidunnn.musehub.core.ui.components.QuotaAttributionSheetUi
import com.bidunnn.musehub.core.ui.components.rememberQuotaClockMs
import com.bidunnn.musehub.core.ui.theme.MuseHubTextStyles
import com.bidunnn.musehub.core.ui.theme.MuseHubTheme
import com.bidunnn.musehub.core.webviewengine.inlineSheetStatus
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.flowOf

private val LastReadUtcFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM dd, HH:mm 'UTC'", Locale.US)

@Composable
fun DownloadsStatsRoute(
    onBack: () -> Unit,
    viewModel: MoreViewModel = hiltViewModel(),
) {
    val colors = MuseHubTheme.colors
    val context = LocalContext.current
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val stats by viewModel.stats7d.collectAsStateWithLifecycle()
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val snapshots by viewModel.quotaSnapshotsByAccount.collectAsStateWithLifecycle()
    var attributionAccountId by remember { mutableStateOf<String?>(null) }
    var quotaRefreshNotice by remember { mutableStateOf<String?>(null) }

    val resetTimestamps = remember(accounts, snapshots) {
        accounts.map { acc -> snapshots[acc.id]?.resetAtUtcMs ?: acc.quotaResetAtUtcMs }
    }
    val tickNowMs = rememberQuotaClockMs(resetTimestamps, viewModel.clock)
    val tickClock = remember(tickNowMs) { Clock.fixed(Instant.ofEpochMilli(tickNowMs), ZoneOffset.UTC) }
    val evaluator = remember(tickClock) { QuotaRolloverEvaluator(tickClock) }
    val countdownFormatter = remember(tickClock) { ResetCountdownFormatter(tickClock) }

    val today = remember(viewModel.clock) { LocalDate.now(viewModel.clock) }
    val byDay = remember(stats) { stats.groupBy { it.dateEpochDay }.mapValues { e -> e.value.sumOf { it.tasksRun } } }
    val days = remember(today) { (6L downTo 0L).map { today.minusDays(it) } }
    val maxBar = (days.maxOfOrNull { byDay[it.toEpochDay()] ?: 0 } ?: 1).coerceAtLeast(1)
    val totalTasks = stats.sumOf { it.tasksRun }
    val totalAuto = stats.sumOf { it.autoApproved }
    val totalBlocked = stats.sumOf { it.hardBlocked }
    val accountNames = remember(accounts) { accounts.associate { it.id to it.displayName } }

    val tnumControl = MuseHubTextStyles.Control.copy(fontFeatureSettings = "tnum")
    val tnumMeta = MuseHubTextStyles.Meta.copy(fontFeatureSettings = "tnum")

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(colors.bgCanvas),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onBack), contentAlignment = Alignment.Center) {
                    Text("<-", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
                }
                Text("Downloads & stats", style = MuseHubTextStyles.SubTitle, color = colors.textPrimary)
            }
        }
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colors.bgSurface).border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp)).padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text("Downloads / Muse Hub", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
                Text("Real filenames · blob:/data:/https:// via MediaStore", style = MuseHubTextStyles.Meta, color = colors.textTertiary)
            }
        }
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.bgSurface).border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp))) {
                if (downloads.isEmpty()) {
                    Text("No files downloaded yet.", style = MuseHubTextStyles.Body, color = colors.textSecondary, modifier = Modifier.padding(16.dp))
                } else {
                    downloads.forEachIndexed { idx, rec ->
                        if (idx > 0) HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(rec.filename, style = MuseHubTextStyles.MonoData, color = colors.textPrimary, maxLines = 1)
                                Text("${rec.bytesLoaded / 1024} KB · ${accountNames[rec.accountId] ?: "Account"} · ${rec.sourceKind.name}", style = tnumMeta, color = colors.textTertiary)
                            }
                            Spacer(Modifier.width(8.dp))
                            Text("Open", style = MuseHubTextStyles.Control, color = colors.statusOk, modifier = Modifier.clickable {
                                val i = Intent(Intent.ACTION_VIEW).apply { setDataAndType(Uri.parse(rec.safUri), rec.mimeType); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                                try { context.startActivity(i) } catch (_: Exception) {}
                            }.padding(6.dp))
                            Text("Share", style = MuseHubTextStyles.Control, color = colors.textSecondary, modifier = Modifier.clickable {
                                val i = Intent(Intent.ACTION_SEND).apply { type = rec.mimeType; putExtra(Intent.EXTRA_STREAM, Uri.parse(rec.safUri)); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                                try { context.startActivity(Intent.createChooser(i, rec.filename)) } catch (_: Exception) {}
                            }.padding(6.dp))
                        }
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("7-day local stats", style = MuseHubTextStyles.SectionHeader, color = colors.textPrimary)
                Spacer(Modifier.weight(1f))
                Text("On-device only", style = MuseHubTextStyles.Meta, color = colors.textTertiary)
            }
        }
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.bgSurface).border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    StatKpi("Tasks run", totalTasks.toString(), colors.textPrimary, Modifier.weight(1f))
                    StatKpi("Auto-ok", totalAuto.toString(), colors.statusOk, Modifier.weight(1f))
                    StatKpi("Blocked", totalBlocked.toString(), colors.statusDanger, Modifier.weight(1f))
                }
                HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                Row(Modifier.fillMaxWidth().height(92.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Bottom) {
                    days.forEach { d ->
                        val v = byDay[d.toEpochDay()] ?: 0
                        val isPeak = v > 0 && v == maxBar
                        val barH = if (v == 0) 4.dp else (56.dp * (v.toFloat() / maxBar.toFloat())).coerceAtLeast(8.dp)
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(v.toString(), style = tnumMeta, color = colors.textTertiary)
                            Box(Modifier.width(22.dp).height(barH).clip(RoundedCornerShape(4.dp)).background(if (isPeak) colors.statusOk else colors.borderStrong))
                            Text(d.dayOfWeek.name.take(1), style = MuseHubTextStyles.Meta, color = colors.textTertiary)
                        }
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Weekly resets (UTC-aware)", style = MuseHubTextStyles.SectionHeader, color = colors.textPrimary)
                Spacer(Modifier.weight(1f))
                Text("Tap row for breakdown", style = MuseHubTextStyles.Meta, color = colors.textTertiary)
            }
        }
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(colors.bgSurface).border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp))) {
                if (accounts.isEmpty()) {
                    Text("No accounts yet.", style = MuseHubTextStyles.Body, color = colors.textSecondary, modifier = Modifier.padding(16.dp))
                } else {
                    accounts.forEachIndexed { idx, acc ->
                        if (idx > 0) HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                        val snap = snapshots[acc.id]
                        val pct = snap?.weeklyFreePercent ?: acc.quotaWeeklyPercent
                        val resetMs = snap?.resetAtUtcMs ?: acc.quotaResetAtUtcMs
                        val fetchedMs = snap?.capturedAtMs ?: acc.quotaFetchedAtMs
                        val evaluated = evaluator.evaluate(pct, resetMs, fetchedMs)
                        val statusText = when (evaluated.sourceStatus) {
                            QuotaSourceStatus.FRESH -> "Fresh"
                            QuotaSourceStatus.STALE -> "Stale"
                            QuotaSourceStatus.AWAITING_RESET_SYNC -> "Awaiting sync"
                            QuotaSourceStatus.UNAVAILABLE -> "Unavailable"
                        }
                        val pctColor = when {
                            evaluated.health == QuotaHealth.EXCEEDED -> colors.statusDanger
                            evaluated.sourceStatus == QuotaSourceStatus.AWAITING_RESET_SYNC -> colors.statusReview
                            evaluated.health == QuotaHealth.LOW -> colors.statusReview
                            evaluated.health == QuotaHealth.UNAVAILABLE -> colors.textTertiary
                            else -> colors.statusOk
                        }
                        val countdownText = countdownFormatter.format(resetMs)
                        val subtitleText = "${statusText} · Read ${formatLastReadUtc(fetchedMs)}"
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .clickable { attributionAccountId = acc.id }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(acc.displayName, style = MuseHubTextStyles.RowTitle, color = colors.textPrimary, maxLines = 1)
                                    if (evaluated.health == QuotaHealth.EXCEEDED || evaluated.sourceStatus == QuotaSourceStatus.AWAITING_RESET_SYNC) {
                                        MuseAlertTriangleIcon(
                                            tint = if (evaluated.health == QuotaHealth.EXCEEDED) colors.statusDanger else colors.statusReview,
                                            size = 13.dp,
                                        )
                                    }
                                }
                                Text(subtitleText, style = tnumMeta, color = colors.textTertiary, maxLines = 1)
                            }
                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(evaluated.weeklyFreePercent?.let { "$it%" } ?: "—", style = tnumControl, color = pctColor)
                                Text(countdownText, style = tnumMeta, color = if (evaluated.sourceStatus == QuotaSourceStatus.AWAITING_RESET_SYNC) colors.statusReview else colors.textTertiary, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }

    attributionAccountId?.let { id ->
        val acc = accounts.firstOrNull { it.id == id }
        if (acc != null) {
            val snap = snapshots[acc.id]
            val itemsFlow = remember(snap?.id) {
                snap?.id?.let { viewModel.observeAttributionItems(it) } ?: flowOf(emptyList())
            }
            val items by itemsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
            QuotaAttributionSheet(
                ui = buildMoreAttributionSheet(acc, snap, items, evaluator, countdownFormatter),
                onDismiss = { attributionAccountId = null; quotaRefreshNotice = null },
                onRefreshClick = {
                    quotaRefreshNotice = viewModel.refreshQuota(acc).inlineSheetStatus(acc.displayName)
                },
                statusMessage = quotaRefreshNotice,
            )
        }
    }
}

private fun buildMoreAttributionSheet(
    account: AccountEntity,
    snapshot: QuotaSnapshotEntity?,
    items: List<QuotaAttributionItemEntity>,
    evaluator: QuotaRolloverEvaluator,
    formatter: ResetCountdownFormatter,
): QuotaAttributionSheetUi {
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
    val bonusText = QuotaBonusFormatter.display(
        raw = snapshot?.bonusRawText?.takeIf { it.isNotBlank() } ?: account.quotaBonusText?.takeIf { it.isNotBlank() },
        percentRemaining = snapshot?.bonusPercentRemaining,
        leftText = snapshot?.bonusLeftText,
        remainingValue = snapshot?.bonusRemainingValue,
        unitLabel = snapshot?.bonusUnitLabel,
        neverExpires = snapshot?.bonusNeverExpires == true,
        stale = snapshot?.bonusStale == true,
    ) ?: "—"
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
                    val rem = if (item.remainingValue!! % 1.0 == 0.0) item.remainingValue!!.toLong().toString() else String.format(Locale.US, "%.1f", item.remainingValue!!)
                    "$rem $unitLabel"
                } else {
                    unitLabel
                }
                "$pct$tokenText"
            }
            item.remainingValue != null -> {
                val rem = if (item.remainingValue!! % 1.0 == 0.0) item.remainingValue!!.toLong().toString() else String.format(Locale.US, "%.1f", item.remainingValue!!)
                val lim = item.limitValue?.let { " / " + if (it % 1.0 == 0.0) it.toLong().toString() else String.format(Locale.US, "%.1f", it) }.orEmpty()
                val unit = item.unitLabel?.let { " $it" }.orEmpty()
                "$rem$lim$unit"
            }
            item.percentRemaining != null -> "${item.percentRemaining}%"
            else -> "—"
        }
        QuotaAttributionItemUi(label = item.label, valueText = valueText, isEstimated = item.isEstimated)
    }
    return QuotaAttributionSheetUi(
        accountId = account.id,
        accountName = account.displayName,
        weeklyPercentText = evaluated.weeklyFreePercent?.let { "$it%" } ?: "—",
        isExceeded = evaluated.health == QuotaHealth.EXCEEDED,
        isAwaitingResetSync = evaluated.sourceStatus == QuotaSourceStatus.AWAITING_RESET_SYNC,
        sourceStatusLabel = sourceLabel,
        attributionTierLabel = tierLabel,
        bonusText = bonusText,
        bonusStale = snapshot?.bonusStale == true,
        lastSyncedText = formatLastReadUtc(fetchedMs),
        resetCountdownText = formatter.format(resetMs),
        resetUtcText = formatter.formatUtcDateTime(resetMs),
        items = uiItems,
    )
}

private fun formatLastReadUtc(fetchedMs: Long?): String {
    if (fetchedMs == null || fetchedMs <= 0L) return "—"
    return LastReadUtcFormatter.format(Instant.ofEpochMilli(fetchedMs).atOffset(ZoneOffset.UTC))
}

@Composable
private fun StatKpi(label: String, value: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    val colors = MuseHubTheme.colors
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MuseHubTextStyles.KpiValue, color = color)
        Text(label, style = MuseHubTextStyles.Meta, color = colors.textTertiary)
    }
}
