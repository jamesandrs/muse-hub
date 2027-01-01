package com.bidunnn.musehub.feature.queue

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bidunnn.musehub.core.automation.ApprovalRequest
import com.bidunnn.musehub.core.automation.AuditDiagnosticFormatter
import com.bidunnn.musehub.core.automation.PendingApproval
import com.bidunnn.musehub.core.database.ApprovalDecision
import com.bidunnn.musehub.core.database.AuditEventEntity
import com.bidunnn.musehub.core.database.TaskStatus
import com.bidunnn.musehub.core.ui.components.ApprovalRowAction
import com.bidunnn.musehub.core.ui.components.InlineApprovalRow
import com.bidunnn.musehub.core.ui.theme.MuseHubTextStyles
import com.bidunnn.musehub.core.ui.theme.MuseHubTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun QueueRoute(
    onOpenAccount: (String) -> Unit,
    viewModel: QueueViewModel = hiltViewModel(),
) {
    val colors = MuseHubTheme.colors
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val pending by viewModel.pending.collectAsStateWithLifecycle()
    val audit by viewModel.auditEvents.collectAsStateWithLifecycle()
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val inFlightIds by viewModel.inFlightIds.collectAsStateWithLifecycle()
    val warmIds by viewModel.warmAccountIds.collectAsStateWithLifecycle()
    var tabIndex by remember { mutableIntStateOf(0) }
    var activityFilter by remember { mutableStateOf(ActivityFilter.ALL) }
    val filteredAudit = remember(audit, activityFilter) { audit.filter { activityFilter.matches(it) } }

    val accountNames = remember(accounts) { accounts.associate { it.id to it.displayName } }
    val watchedConfigured = accounts.count { it.isWatched && !it.isSleeping }
    val watchingCount = accounts.count { it.isWatched && !it.isSleeping && it.id in warmIds }
    val sleepingCount = accounts.count { it.isSleeping }
    val blockedCount = pending.count { it.isHardBlocked }
    val reviewCount = pending.count { !it.isHardBlocked }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(colors.bgCanvas),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Queue", style = MuseHubTextStyles.ScreenTitle, color = colors.textPrimary)
                Spacer(Modifier.weight(1f))
                val watchLabel = if (watchedConfigured > watchingCount) "$watchingCount active · $watchedConfigured configured" else "$watchingCount watching"
                Text(watchLabel, style = MuseHubTextStyles.Control, color = if (watchingCount > 0) colors.statusOk else colors.textTertiary)
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).background(colors.bgSurface).border(1.dp, colors.borderSubtle, RoundedCornerShape(11.dp)).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                listOf("Pending ${pending.size}", "Activity", "Tasks").forEachIndexed { idx, label ->
                    val active = tabIndex == idx
                    Box(
                        Modifier.weight(1f).heightIn(min = 40.dp).clip(RoundedCornerShape(8.dp)).background(if (active) colors.ctaContainer else colors.bgSurface).clickable { tabIndex = idx },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(label, style = MuseHubTextStyles.Control, color = if (active) colors.ctaOnContainer else colors.textSecondary, maxLines = 1)
                    }
                }
            }
        }
        item {
            // Agent radar 4-column KPI strip (DESIGN.md §6.3)
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(colors.bgSurface).border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp)).padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadarCell("Watching", watchingCount.toString(), colors.statusOk, Modifier.weight(1f))
                VerticalDivider(Modifier.height(30.dp), color = colors.borderSubtle)
                RadarCell("Review", reviewCount.toString(), colors.statusReview, Modifier.weight(1f))
                VerticalDivider(Modifier.height(30.dp), color = colors.borderSubtle)
                RadarCell("Blocked", blockedCount.toString(), colors.statusDanger, Modifier.weight(1f))
                VerticalDivider(Modifier.height(30.dp), color = colors.borderSubtle)
                RadarCell("Sleeping", sleepingCount.toString(), colors.textTertiary, Modifier.weight(1f))
            }
        }
        when (tabIndex) {
            0 -> {
                if (pending.isEmpty()) {
                    item {
                        EmptyQueueCard("All clear", "Pending approvals from open or watched background chats appear here.")
                    }
                } else {
                    items(pending, key = { it.request.approvalId }) { item ->
                        PendingCard(
                            item = item,
                            inFlight = item.request.approvalId in inFlightIds,
                            onAllow = { viewModel.allow(item.request.approvalId) },
                            onAlways = { viewModel.alwaysAllow(item.request.approvalId) },
                            onDeny = { viewModel.deny(item.request.approvalId) },
                            onOpenChat = { onOpenAccount(item.request.accountId) },
                        )
                    }
                }
            }
            1 -> {
                item {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ActivityFilter.entries.forEach { option ->
                            val selected = activityFilter == option
                            Box(
                                Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(999.dp))
                                    .background(if (selected) colors.ctaContainer else colors.bgWell)
                                    .clickable { activityFilter = option }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    option.label,
                                    style = MuseHubTextStyles.Control,
                                    color = if (selected) colors.ctaOnContainer else colors.textSecondary,
                                )
                            }
                        }
                    }
                }
                item {
                    val context = LocalContext.current
                    Box(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                            .background(colors.bgWell)
                            .clickable {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(
                                    ClipData.newPlainText("muse_audit_log", AuditDiagnosticFormatter.recentLog(audit.take(50))),
                                )
                            }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text("Copy recent log (redacted)", style = MuseHubTextStyles.Control, color = colors.textPrimary)
                    }
                }
                if (filteredAudit.isEmpty()) {
                    item {
                        EmptyQueueCard("No matching activity", "No audit rows match this filter.")
                    }
                } else {
                    item {
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(colors.bgSurface).border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp))) {
                            filteredAudit.forEachIndexed { idx, ev ->
                                if (idx > 0) HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                                AuditRow(
                                    ev = ev,
                                    accountName = ev.accountDisplayName.ifBlank { accountNames[ev.accountId] ?: "Account" },
                                    onRevokeTrust = { viewModel.revokeTrust(ev) },
                                )
                            }
                        }
                    }
                }
            }
            else -> {
                if (tasks.isEmpty()) {
                    item {
                        EmptyQueueCard("No tasks queued", "Cross-account Broadcast and Task Board arrive in Milestone 5.")
                    }
                } else {
                    item {
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(colors.bgSurface).border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp))) {
                            tasks.forEachIndexed { idx, task ->
                                if (idx > 0) HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(task.title, style = MuseHubTextStyles.RowTitle, color = colors.textPrimary, maxLines = 1)
                                        Text(accountNames[task.accountId] ?: "Account", style = MuseHubTextStyles.Meta, color = colors.textTertiary)
                                    }
                                    val c = when (task.status) { TaskStatus.DONE -> colors.statusOk; TaskStatus.REVIEW -> colors.statusReview; TaskStatus.FAILED -> colors.statusDanger; else -> colors.textSecondary }
                                    Text(task.status.name.lowercase().replaceFirstChar(Char::uppercase), style = MuseHubTextStyles.Control, color = c)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RadarCell(label: String, value: String, color: Color, modifier: Modifier) {
    val colors = MuseHubTheme.colors
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MuseHubTextStyles.KpiValue, color = color)
        Text(label, style = MuseHubTextStyles.Meta, color = colors.textTertiary)
    }
}

@Composable
private fun PendingCard(
    item: PendingApproval,
    inFlight: Boolean,
    onAllow: () -> Unit,
    onAlways: () -> Unit,
    onDeny: () -> Unit,
    onOpenChat: () -> Unit,
) {
    val colors = MuseHubTheme.colors
    val border = if (item.isHardBlocked) colors.statusDanger else colors.statusReviewBorder
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.bgSurface).border(1.dp, border, RoundedCornerShape(18.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(item.accountName, style = MuseHubTextStyles.RowTitle, color = colors.textPrimary, modifier = Modifier.weight(1f))
            val tagColor = if (item.isHardBlocked) colors.statusDanger else colors.statusReview
            Text(item.request.category.name.lowercase().replaceFirstChar(Char::uppercase), style = MuseHubTextStyles.Control, color = tagColor)
        }
        val action = when (quickActionKind(item)) {
            ApprovalQuickActionKind.HARD_BLOCKED ->
                ApprovalRowAction.HardBlocked("Review in ${item.accountName}", onOpenChat, onDeny)
            ApprovalQuickActionKind.REVIEW_ONLY ->
                ApprovalRowAction.ReviewOnly("Open in ${item.accountName}", onOpenChat, onDeny)
            ApprovalQuickActionKind.STANDARD ->
                ApprovalRowAction.Standard(onAllow, onAlways, onDeny)
        }
        InlineApprovalRow(
            host = item.request.targetHost,
            subtitle = if (item.isHardBlocked) item.reason else requestTargetLine(item.request).ifBlank { item.reason },
            action = action,
            inFlight = inFlight,
        )
    }
}

private fun requestTargetLine(request: ApprovalRequest): String {
    val parts = listOfNotNull(
        request.toolAction.takeIf { it.isNotBlank() },
        request.repository?.takeIf { it.isNotBlank() },
        request.branchRef?.takeIf { it.isNotBlank() },
        request.targetPath?.takeIf { it.isNotBlank() },
    )
    return parts.joinToString(" · ").ifBlank { request.summary }
}

@Composable
private fun AuditRow(ev: AuditEventEntity, accountName: String, onRevokeTrust: () -> Unit) {
    val colors = MuseHubTheme.colors
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    val decisionColor = when (ev.decision) {
        ApprovalDecision.ALLOW, ApprovalDecision.ALWAYS_ALLOW -> colors.statusOk
        ApprovalDecision.DENY, ApprovalDecision.SKIP -> colors.textSecondary
        ApprovalDecision.BLOCKED, ApprovalDecision.FAILED -> colors.statusDanger
    }
    Column(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { expanded = !expanded }.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                accountName,
                style = MuseHubTextStyles.Control,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Text(
                ev.toolAction.ifBlank { ev.category.name },
                style = MuseHubTextStyles.Body,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                formatTimestamp(ev.timestampMs),
                style = MuseHubTextStyles.Meta.copy(fontFeatureSettings = "tnum"),
                color = colors.textTertiary,
                maxLines = 1,
            )
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                targetSummary(ev),
                style = MuseHubTextStyles.MonoData,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                ev.targetHost,
                style = MuseHubTextStyles.MonoData,
                color = colors.textTertiary,
                maxLines = 1,
            )
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(ev.decision.name, style = MuseHubTextStyles.Meta, color = decisionColor)
            Text(triggerBadge(ev), style = MuseHubTextStyles.Meta, color = colors.textTertiary)
            Spacer(Modifier.weight(1f))
            if (shouldShowRevokeTrust(ev)) {
                Text(
                    "Revoke trust",
                    style = MuseHubTextStyles.Control,
                    color = colors.statusDanger,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clickable(onClick = onRevokeTrust)
                        .padding(horizontal = 8.dp, vertical = 12.dp),
                )
            }
        }
        if (expanded) {
            Column(Modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                DiagnosticLine("Approval ID", ev.approvalId, mono = true)
                DiagnosticLine("Category", ev.category.name)
                DiagnosticLine("Policy level", ev.policyLevel)
                DiagnosticLine("Match strategy", ev.matchStrategy)
                DiagnosticLine("Trigger source", ev.triggerSource)
                DiagnosticLine("App state", "${ev.appState} / ${ev.visibilityState}")
                if (ev.queuePosition != null || ev.queueTotal != null) {
                    DiagnosticLine("Queue", "${ev.queuePosition ?: "-"}/${ev.queueTotal ?: "-"}")
                }
                DiagnosticLine("Cooldown", ev.dedupeCooldownInfo, mono = true)
                DiagnosticLine("Outcome", ev.outcomeStatus)
                DiagnosticLine("Reason", ev.reason)
                DiagnosticLine("Error", ev.errorDetail)
                ev.durationMs?.let { DiagnosticLine("Duration", "${it} ms") }
                DiagnosticLine("Trust scope", ev.trustRuleScope, mono = true)
                Box(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                        .background(colors.bgWell)
                        .clickable {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(
                                ClipData.newPlainText("muse_audit_diag", AuditDiagnosticFormatter.toJson(ev)),
                            )
                        }
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text("Copy diagnostic JSON (redacted)", style = MuseHubTextStyles.Control, color = colors.textPrimary)
                }
            }
        }
    }
}

@Composable
private fun DiagnosticLine(label: String, value: String?, mono: Boolean = false) {
    if (value.isNullOrBlank()) return
    val colors = MuseHubTheme.colors
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MuseHubTextStyles.Meta, color = colors.textTertiary, modifier = Modifier.width(110.dp))
        Text(
            value,
            style = if (mono) MuseHubTextStyles.MonoData else MuseHubTextStyles.Meta,
            color = colors.textSecondary,
            modifier = Modifier.weight(1f),
        )
    }
}

private val timestampFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

private fun formatTimestamp(timestampMs: Long): String =
    Instant.ofEpochMilli(timestampMs).atZone(ZoneId.systemDefault()).format(timestampFormatter)

@Composable
private fun EmptyQueueCard(title: String, body: String) {
    val colors = MuseHubTheme.colors
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.bgSurface).border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp)).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(title, style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
        Text(body, style = MuseHubTextStyles.Body, color = colors.textSecondary)
    }
}
