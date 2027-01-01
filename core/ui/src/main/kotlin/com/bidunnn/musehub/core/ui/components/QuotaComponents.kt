package com.bidunnn.musehub.core.ui.components

import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.bidunnn.musehub.core.ui.theme.MuseHubTextStyles
import com.bidunnn.musehub.core.ui.theme.MuseHubTheme
import java.time.Clock
import kotlinx.coroutines.delay

data class QuotaExceededBannerUi(
    val accountId: String,
    val accountName: String,
    val bonusText: String,
    val lastSyncedText: String,
    val resetCountdownText: String,
)

data class QuotaAttributionItemUi(
    val label: String,
    val valueText: String,
    val isEstimated: Boolean = false,
)

data class QuotaAttributionSheetUi(
    val accountId: String,
    val accountName: String,
    val weeklyPercentText: String,
    val isExceeded: Boolean,
    val isAwaitingResetSync: Boolean,
    val sourceStatusLabel: String,
    val attributionTierLabel: String,
    val bonusText: String,
    val bonusStale: Boolean = false,
    val lastSyncedText: String,
    val resetCountdownText: String,
    val resetUtcText: String,
    val items: List<QuotaAttributionItemUi>,
)

@Composable
fun rememberQuotaClockMs(
    resetTimestampsUtcMs: List<Long?>,
    clock: Clock = Clock.systemUTC(),
): Long {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var nowMs by remember { mutableLongStateOf(clock.millis()) }

    LaunchedEffect(lifecycleOwner, resetTimestampsUtcMs, clock) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            nowMs = clock.millis()
            val reducedMotion = runCatching {
                Settings.Global.getFloat(
                    context.contentResolver,
                    Settings.Global.ANIMATOR_DURATION_SCALE,
                    1f,
                ) == 0f
            }.getOrDefault(false)
            while (true) {
                val current = clock.millis()
                nowMs = current
                val nearestRemaining = resetTimestampsUtcMs
                    .filterNotNull()
                    .map { it - current }
                    .filter { it > 0L }
                    .minOrNull()
                val waitMs = when {
                    reducedMotion -> 60_000L
                    nearestRemaining != null && nearestRemaining <= 3_600_000L -> 1_000L
                    else -> 60_000L
                }
                delay(waitMs)
            }
        }
    }
    return nowMs
}

@Composable
fun QuotaExceededBanner(
    banner: QuotaExceededBannerUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MuseHubTheme.colors
    val shape = RoundedCornerShape(14.dp)
    val tnumMeta = MuseHubTextStyles.Meta.copy(fontFeatureSettings = "tnum")
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(shape)
            .background(colors.statusDangerContainer)
            .border(1.dp, colors.statusDanger, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        MuseAlertTriangleIcon(tint = colors.statusDanger, size = 18.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "${banner.accountName} · Quota exceeded (0%)",
                style = MuseHubTextStyles.Control.copy(fontFeatureSettings = "tnum"),
                color = colors.statusDanger,
            )
            Text(
                text = "Bonus: ${banner.bonusText} · Read ${banner.lastSyncedText} · ${banner.resetCountdownText}",
                style = tnumMeta,
                color = colors.textPrimary,
            )
        }
        MuseChevronRightIcon(tint = colors.statusDanger, size = 14.dp)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuotaAttributionSheet(
    ui: QuotaAttributionSheetUi,
    onDismiss: () -> Unit,
    onRefreshClick: (() -> Unit)? = null,
    refreshUnavailableNote: String? = null,
    statusMessage: String? = null,
) {
    val colors = MuseHubTheme.colors
    val tnumControl = MuseHubTextStyles.Control.copy(fontFeatureSettings = "tnum")
    val tnumBody = MuseHubTextStyles.Body.copy(fontFeatureSettings = "tnum")
    val tnumMeta = MuseHubTextStyles.Meta.copy(fontFeatureSettings = "tnum")

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.bgSurface,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(ui.accountName, style = MuseHubTextStyles.SubTitle, color = colors.textPrimary)
                    Text(
                        text = "${ui.sourceStatusLabel} · ${ui.attributionTierLabel}",
                        style = MuseHubTextStyles.Meta,
                        color = if (ui.isAwaitingResetSync) colors.statusReview else colors.textTertiary,
                    )
                }
                val pctColor = when {
                    ui.isExceeded -> colors.statusDanger
                    ui.isAwaitingResetSync -> colors.statusReview
                    ui.weeklyPercentText == "—" -> colors.textTertiary
                    else -> colors.textPrimary
                }
                Text(ui.weeklyPercentText, style = MuseHubTextStyles.KpiValue, color = pctColor)
            }

            if (ui.isExceeded) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.statusDangerContainer)
                        .border(1.dp, colors.statusDanger, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MuseAlertTriangleIcon(tint = colors.statusDanger, size = 16.dp)
                    Text(
                        text = "Weekly free quota reached 0%",
                        style = MuseHubTextStyles.Control,
                        color = colors.statusDanger,
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.bgWell)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                QuotaDetailRow("Free weekly remaining", ui.weeklyPercentText, tnumBody)
                HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                QuotaDetailRow("Bonus / additional", ui.bonusText, tnumBody)
                HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                QuotaDetailRow("Reset countdown", ui.resetCountdownText, tnumBody)
                HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                QuotaDetailRow("Reset time (UTC)", ui.resetUtcText, tnumMeta)
                HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                QuotaDetailRow("Last read", ui.lastSyncedText, tnumMeta)
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Attribution breakdown", style = MuseHubTextStyles.SectionHeader, color = colors.textPrimary)
                if (ui.items.isEmpty()) {
                    Text(
                        text = "Unavailable (—). Muse did not expose itemized usage buckets for this account.",
                        style = MuseHubTextStyles.Meta,
                        color = colors.textTertiary,
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.bgSurface)
                            .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp)),
                    ) {
                        ui.items.forEachIndexed { idx, item ->
                            if (idx > 0) HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = item.label,
                                    style = MuseHubTextStyles.Body,
                                    color = if (item.isEstimated) colors.statusReview else colors.textPrimary,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(item.valueText, style = tnumControl, color = colors.textSecondary)
                            }
                        }
                    }
                }
            }

            if (!statusMessage.isNullOrBlank()) {
                Text(
                    text = statusMessage,
                    style = tnumMeta,
                    color = colors.textSecondary,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (onRefreshClick != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.ctaContainer)
                        .clickable(onClick = onRefreshClick),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Refresh quota (no reload)", style = MuseHubTextStyles.Control, color = colors.ctaOnContainer)
                }
            } else if (!refreshUnavailableNote.isNullOrBlank()) {
                Text(refreshUnavailableNote, style = MuseHubTextStyles.Meta, color = colors.textTertiary)
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun QuotaDetailRow(
    label: String,
    value: String,
    valueStyle: androidx.compose.ui.text.TextStyle,
) {
    val colors = MuseHubTheme.colors
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MuseHubTextStyles.Meta, color = colors.textSecondary, modifier = Modifier.weight(1f))
        Text(value, style = valueStyle, color = colors.textPrimary)
    }
}
