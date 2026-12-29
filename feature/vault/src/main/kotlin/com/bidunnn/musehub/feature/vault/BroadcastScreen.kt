package com.bidunnn.musehub.feature.vault

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.bidunnn.musehub.core.database.TaskStatus
import com.bidunnn.musehub.core.ui.theme.MuseHubTextStyles
import com.bidunnn.musehub.core.ui.theme.MuseHubTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BroadcastRoute(
    onBack: () -> Unit,
    viewModel: VaultViewModel = hiltViewModel(),
) {
    val colors = MuseHubTheme.colors
    val context = LocalContext.current
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    var tab by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf("") }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var handoffContext by remember { mutableStateOf("") }
    var copiedDraft by remember { mutableStateOf(false) }
    val names = remember(accounts) { accounts.associate { it.id to it.displayName } }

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
                Text("Broadcast & tasks", style = MuseHubTextStyles.SubTitle, color = colors.textPrimary)
            }
        }
        notice?.let { msg ->
            item {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(colors.bgSurface).border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(msg, style = MuseHubTextStyles.Meta, color = colors.textSecondary, modifier = Modifier.weight(1f))
                    Text("Dismiss", style = MuseHubTextStyles.Control, color = colors.textPrimary, modifier = Modifier.clickable(onClick = viewModel::clearNotice).padding(start = 8.dp))
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).background(colors.bgSurface).border(1.dp, colors.borderSubtle, RoundedCornerShape(11.dp)).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("Broadcast", "Handoff", "Tasks ${tasks.size}").forEachIndexed { i, lbl ->
                    val sel = tab == i
                    Box(Modifier.weight(1f).heightIn(min = 40.dp).clip(RoundedCornerShape(8.dp)).background(if (sel) colors.ctaContainer else colors.bgSurface).clickable { tab = i }, contentAlignment = Alignment.Center) {
                        Text(lbl, style = MuseHubTextStyles.Control, color = if (sel) colors.ctaOnContainer else colors.textSecondary)
                    }
                }
            }
        }
        when (tab) {
            0 -> item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.bgSurface).border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Queue message to verified accounts", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
                    OutlinedTextField(message, { message = it }, label = { Text("Prompt or checklist") }, maxLines = 4, modifier = Modifier.fillMaxWidth())
                    Text("Verify destinations (${selectedIds.size} selected)", style = MuseHubTextStyles.Meta, color = colors.textTertiary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        accounts.forEach { acc ->
                            val checked = acc.id in selectedIds
                            val low = (acc.quotaWeeklyPercent ?: 100) < 20
                            val bg = if (checked) colors.statusOkContainer else if (low) colors.statusReviewContainer else colors.bgWell
                            val fg = if (checked) colors.statusOk else if (low) colors.statusReview else colors.textSecondary
                            Box(Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(8.dp)).background(bg).clickable { selectedIds = if (checked) selectedIds - acc.id else selectedIds + acc.id }.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                                val qText = acc.quotaWeeklyPercent?.let { " $it%" } ?: ""
                                Text("${if (checked) "[x] " else ""}${acc.displayName}$qText", style = MuseHubTextStyles.Control, color = fg)
                            }
                        }
                    }
                    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).background(colors.ctaContainer).clickable { viewModel.queueBroadcast(message, selectedIds); message = ""; selectedIds = emptySet() }, contentAlignment = Alignment.Center) {
                        Text("Queue for ${selectedIds.size} verified account(s)", style = MuseHubTextStyles.Control, color = colors.ctaOnContainer)
                    }
                }
            }
            1 -> item {
                val lowAcc = accounts.firstOrNull { !it.isSleeping && (it.quotaWeeklyPercent ?: 100) < HandoffAdvisor.LOW_QUOTA_THRESHOLD }
                val targetAcc = lowAcc?.let { HandoffAdvisor.suggestBestTarget(it, accounts) }
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.bgSurface).border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Continue in another account", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
                    if (lowAcc != null && targetAcc != null) {
                        Text("${lowAcc.displayName} (${lowAcc.quotaWeeklyPercent}%) -> ${targetAcc.displayName} (${targetAcc.quotaWeeklyPercent}%)", style = MuseHubTextStyles.Control, color = colors.statusReview)
                        OutlinedTextField(handoffContext, { handoffContext = it; copiedDraft = false }, label = { Text("Context snippet to carry over") }, maxLines = 4, modifier = Modifier.fillMaxWidth())
                        Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).background(colors.ctaContainer).clickable {
                            val draft = HandoffAdvisor.buildDraft(lowAcc, targetAcc, handoffContext.ifBlank { lowAcc.lastSnippet })
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("handoff", draft))
                            copiedDraft = true
                        }, contentAlignment = Alignment.Center) {
                            Text(if (copiedDraft) "Draft copied — paste in ${targetAcc.displayName}" else "Copy trimmed handoff draft", style = MuseHubTextStyles.Control, color = colors.ctaOnContainer)
                        }
                    } else {
                        Text("No low-quota handoff needed right now. Suggestions appear automatically when an active account falls below 20%.", style = MuseHubTextStyles.Body, color = colors.textSecondary)
                    }
                }
            }
            else -> item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.bgSurface).border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp))) {
                    if (tasks.isEmpty()) {
                        Text("No tasks queued yet.", style = MuseHubTextStyles.Body, color = colors.textSecondary, modifier = Modifier.padding(16.dp))
                    } else {
                        tasks.forEachIndexed { idx, tk ->
                            if (idx > 0) HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { viewModel.cycleTaskStatus(tk) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(tk.title, style = MuseHubTextStyles.RowTitle, color = colors.textPrimary, maxLines = 1)
                                    Text(names[tk.accountId] ?: "Account", style = MuseHubTextStyles.Meta, color = colors.textTertiary)
                                }
                                val stColor = when (tk.status) { TaskStatus.DONE -> colors.statusOk; TaskStatus.REVIEW -> colors.statusReview; TaskStatus.FAILED -> colors.statusDanger; else -> colors.textSecondary }
                                Text(tk.status.name, style = MuseHubTextStyles.Control, color = stColor)
                                Spacer(Modifier.width(10.dp))
                                Text("X", style = MuseHubTextStyles.Control, color = colors.statusDanger, modifier = Modifier.clickable { viewModel.deleteTask(tk.id) }.padding(4.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
