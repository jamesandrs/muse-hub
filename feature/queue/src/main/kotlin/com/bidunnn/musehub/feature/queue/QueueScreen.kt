package com.bidunnn.musehub.feature.queue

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bidunnn.musehub.core.automation.PendingApproval
import com.bidunnn.musehub.core.database.ApprovalSource
import com.bidunnn.musehub.core.database.AuditEventEntity
import com.bidunnn.musehub.core.database.TaskStatus
import com.bidunnn.musehub.core.ui.components.ApprovalRowAction
import com.bidunnn.musehub.core.ui.components.InlineApprovalRow
import com.bidunnn.musehub.core.ui.theme.MuseHubTextStyles
import com.bidunnn.musehub.core.ui.theme.MuseHubTheme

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
    var tabIndex by remember { mutableIntStateOf(0) }

    val accountNames = remember(accounts) { accounts.associate { it.id to it.displayName } }
    val watchingCount = accounts.count { it.isWatched && !it.isSleeping }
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
                Text("$watchingCount watching", style = MuseHubTextStyles.Control, color = if (watchingCount > 0) colors.statusOk else colors.textTertiary)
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
                            onAllow = { viewModel.allow(item.request.approvalId) },
                            onAlways = { viewModel.alwaysAllow(item.request.approvalId) },
                            onDeny = { viewModel.deny(item.request.approvalId) },
                            onOpenChat = { onOpenAccount(item.request.accountId) },
                        )
                    }
                }
            }
            1 -> {
                if (audit.isEmpty()) {
                    item {
                        EmptyQueueCard("No activity yet", "Automatic and manual approval decisions are logged locally here.")
                    }
                } else {
                    item {
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(colors.bgSurface).border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp))) {
                            audit.forEachIndexed { idx, ev ->
                                if (idx > 0) HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                                AuditRow(ev, accountNames[ev.accountId] ?: "Account", onUndo = { viewModel.undo(ev) })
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
        val action = if (item.isHardBlocked) {
            ApprovalRowAction.HardBlocked("Review in ${item.accountName}", onOpenChat, onDeny)
        } else {
            ApprovalRowAction.Standard(onAllow, onAlways, onDeny)
        }
        InlineApprovalRow(
            host = item.request.host,
            subtitle = if (item.isHardBlocked) item.reason else item.request.summary.ifBlank { item.reason },
            action = action,
        )
    }
}

@Composable
private fun AuditRow(ev: AuditEventEntity, accountName: String, onUndo: () -> Unit) {
    val colors = MuseHubTheme.colors
    val tagColor = when (ev.source) {
        ApprovalSource.AUTO_L2, ApprovalSource.AUTO_L3 -> colors.statusOk
        ApprovalSource.HARD_BLOCKED -> colors.statusDanger
        else -> colors.textSecondary
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(accountName, style = MuseHubTextStyles.Control, color = colors.textPrimary)
                Text(ev.host, style = MuseHubTextStyles.MonoData, color = colors.textSecondary, maxLines = 1)
            }
            Text("${ev.source.name} · ${ev.decision.name}", style = MuseHubTextStyles.Meta, color = tagColor)
        }
        if (ev.canUndo && ev.source != ApprovalSource.UNDONE) {
            Spacer(Modifier.width(8.dp))
            Text("Undo", style = MuseHubTextStyles.Control, color = colors.textPrimary, modifier = Modifier.clickable(onClick = onUndo).padding(horizontal = 8.dp, vertical = 8.dp))
        }
    }
}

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
