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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bidunnn.musehub.core.ui.theme.MuseHubTextStyles
import com.bidunnn.musehub.core.ui.theme.MuseHubTheme
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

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

    val today = remember { LocalDate.now() }
    val byDay = remember(stats) { stats.groupBy { it.dateEpochDay }.mapValues { e -> e.value.sumOf { it.tasksRun } } }
    val days = remember(today) { (6L downTo 0L).map { today.minusDays(it) } }
    val maxBar = (days.maxOfOrNull { byDay[it.toEpochDay()] ?: 0 } ?: 1).coerceAtLeast(1)
    val totalTasks = stats.sumOf { it.tasksRun }
    val totalAuto = stats.sumOf { it.autoApproved }
    val totalBlocked = stats.sumOf { it.hardBlocked }
    val accountNames = remember(accounts) { accounts.associate { it.id to it.displayName } }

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
                                Text("${rec.bytesLoaded / 1024} KB · ${accountNames[rec.accountId] ?: "Account"} · ${rec.sourceKind.name}", style = MuseHubTextStyles.Meta, color = colors.textTertiary)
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
                            Text(v.toString(), style = MuseHubTextStyles.Meta, color = colors.textTertiary)
                            Box(Modifier.width(22.dp).height(barH).clip(RoundedCornerShape(4.dp)).background(if (isPeak) colors.statusOk else colors.borderStrong))
                            Text(d.dayOfWeek.name.take(1), style = MuseHubTextStyles.Meta, color = colors.textTertiary)
                        }
                    }
                }
            }
        }
        item { Text("Weekly resets (UTC-aware)", style = MuseHubTextStyles.SectionHeader, color = colors.textPrimary) }
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(colors.bgSurface).border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp))) {
                val now = Instant.now()
                if (accounts.isEmpty()) {
                    Text("No accounts yet.", style = MuseHubTextStyles.Body, color = colors.textSecondary, modifier = Modifier.padding(16.dp))
                } else {
                    accounts.forEachIndexed { idx, acc ->
                        if (idx > 0) HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                        val resetText = acc.quotaResetAtUtcMs?.let { ms ->
                            val dur = Duration.between(now, Instant.ofEpochMilli(ms))
                            if (dur.isNegative) "Due now" else "Resets in ${dur.toDays()}d ${dur.toHours() % 24}h"
                        } ?: "—"
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(acc.displayName, style = MuseHubTextStyles.RowTitle, color = colors.textPrimary, modifier = Modifier.weight(1f))
                            Text(acc.quotaWeeklyPercent?.let { "$it%" } ?: "—", style = MuseHubTextStyles.Control, color = if ((acc.quotaWeeklyPercent ?: 100) < 20) colors.statusReview else colors.statusOk)
                            Spacer(Modifier.width(12.dp))
                            Text(resetText, style = MuseHubTextStyles.Meta, color = colors.textTertiary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatKpi(label: String, value: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    val colors = MuseHubTheme.colors
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MuseHubTextStyles.KpiValue, color = color)
        Text(label, style = MuseHubTextStyles.Meta, color = colors.textTertiary)
    }
}
