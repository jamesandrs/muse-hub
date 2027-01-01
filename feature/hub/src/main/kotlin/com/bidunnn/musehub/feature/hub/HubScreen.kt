package com.bidunnn.musehub.feature.hub

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bidunnn.musehub.core.database.AccountEntity
import com.bidunnn.musehub.core.database.AuthState
import com.bidunnn.musehub.core.database.IsolationMode
import com.bidunnn.musehub.core.automation.PendingApproval
import com.bidunnn.musehub.core.common.quota.QuotaHealth
import com.bidunnn.musehub.core.common.quota.QuotaRolloverEvaluator
import com.bidunnn.musehub.core.common.quota.QuotaSourceStatus
import com.bidunnn.musehub.core.ui.components.ApprovalRowAction
import com.bidunnn.musehub.core.ui.components.InlineApprovalRow
import com.bidunnn.musehub.core.ui.components.MuseAlertTriangleIcon
import com.bidunnn.musehub.core.ui.components.MuseChevronRightIcon
import com.bidunnn.musehub.core.ui.components.MusePinIcon
import com.bidunnn.musehub.core.ui.components.MusePlusIcon
import com.bidunnn.musehub.core.ui.components.MuseSplitIcon
import com.bidunnn.musehub.core.ui.components.MuseSwapIcon
import com.bidunnn.musehub.core.ui.components.QuotaAttributionSheet
import com.bidunnn.musehub.core.ui.components.QuotaExceededBanner
import com.bidunnn.musehub.core.ui.components.QuotaRingAvatar
import com.bidunnn.musehub.core.ui.components.RouteStatusPill
import com.bidunnn.musehub.core.ui.components.SlimSearchBar
import com.bidunnn.musehub.core.ui.components.rememberQuotaClockMs
import com.bidunnn.musehub.core.ui.theme.MuseHubTextStyles
import com.bidunnn.musehub.core.ui.theme.MuseHubTheme
import com.bidunnn.musehub.core.webviewengine.inlineSheetStatus
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

private val AvatarPalette = listOf(
    Color(0xFF3E5C52), Color(0xFF2E547A), Color(0xFF6B5344),
    Color(0xFF534868), Color(0xFF4F5D6B), Color(0xFF6B5B3E),
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HubRoute(
    onOpenAccount: (String) -> Unit,
    onOpenSplit: () -> Unit,
    onOpenNetwork: () -> Unit,
    onOpenBroadcast: () -> Unit = {},
    onHandoffClick: (sourceId: String, targetId: String) -> Unit = { _, _ -> onOpenBroadcast() },
    viewModel: HubViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val inFlightPendingIds by viewModel.inFlightPendingIds.collectAsStateWithLifecycle()
    val colors = MuseHubTheme.colors
    var menuAccount by remember { mutableStateOf<AccountEntity?>(null) }
    var confirmDelete by remember { mutableStateOf<AccountEntity?>(null) }
    var attributionAccountId by remember { mutableStateOf<String?>(null) }
    var quotaRefreshNotice by remember { mutableStateOf<String?>(null) }

    val resetTimestamps = remember(state.allAccounts, state.quotaSnapshotsByAccount) {
        state.allAccounts.map { acc ->
            state.quotaSnapshotsByAccount[acc.id]?.resetAtUtcMs ?: acc.quotaResetAtUtcMs
        }
    }
    val tickNowMs = rememberQuotaClockMs(resetTimestamps, viewModel.clock)
    val tickClock = remember(tickNowMs) { Clock.fixed(Instant.ofEpochMilli(tickNowMs), ZoneOffset.UTC) }
    val quotaSummary = remember(state.allAccounts, state.quotaSnapshotsByAccount, tickClock) {
        HubQuotaMapper.buildSummary(state.allAccounts, state.quotaSnapshotsByAccount, emptyMap(), tickClock)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(colors.bgCanvas),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Muse Hub", style = MuseHubTextStyles.ScreenTitle, color = colors.textPrimary)
                Spacer(Modifier.weight(1f))
                Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                    RouteStatusPill(label = state.routePill.label, isVerified = state.routePill.isVerified, isBlocked = state.routePill.isBlocked, onClick = onOpenNetwork)
                }
                Box(
                    modifier = Modifier.size(48.dp).clickable(onClick = viewModel::openAddDialog),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(36.dp).clip(CircleShape).background(colors.ctaContainer), contentAlignment = Alignment.Center) {
                        MusePlusIcon(tint = colors.ctaOnContainer, size = 16.dp)
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                SlimSearchBar(
                    query = state.query,
                    onQueryChange = viewModel::onQueryChange,
                    placeholder = "Search chats, accounts, /skills",
                    modifier = Modifier.weight(1f),
                )
                Box(Modifier.size(48.dp).clickable(onClick = onOpenSplit), contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(colors.bgSurface)
                            .border(1.dp, colors.borderSubtle, RoundedCornerShape(11.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        MuseSplitIcon(tint = colors.textSecondary, size = 16.dp)
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                FilterChipPill("All", state.filter == HubFilter.All) { viewModel.onFilterChange(HubFilter.All) }
                state.folders.forEach { folder ->
                    FilterChipPill(folder.name, state.filter == HubFilter.Folder(folder.id)) {
                        viewModel.onFilterChange(HubFilter.Folder(folder.id))
                    }
                }
                if (state.pendingTotal > 0) { FilterChipPill("Review ${state.pendingTotal}", state.filter == HubFilter.Review) { viewModel.onFilterChange(HubFilter.Review) } }
                FilterChipPill("Pinned", state.filter == HubFilter.Pinned) { viewModel.onFilterChange(HubFilter.Pinned) }
                FilterChipPill("Sleep", state.filter == HubFilter.Sleeping) { viewModel.onFilterChange(HubFilter.Sleeping) }
            }
        }
        if (state.warmAccounts.isNotEmpty()) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Warm in RAM", style = MuseHubTextStyles.SectionHeader, color = colors.textPrimary)
                    Spacer(Modifier.weight(1f))
                    Text("${state.warmAccounts.size} warm · No reload", style = MuseHubTextStyles.Meta, color = colors.textTertiary)
                }
            }
            item {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    state.warmAccounts.forEach { acc ->
                        Column(
                            modifier = Modifier
                                .width(164.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(colors.bgSurface)
                                .border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp))
                                .clickable { onOpenAccount(acc.id) }
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val warmSnap = state.quotaSnapshotsByAccount[acc.id]
                            val warmPct = warmSnap?.weeklyFreePercent ?: acc.quotaWeeklyPercent
                            val warmEval = QuotaRolloverEvaluator(tickClock).evaluate(
                                warmPct,
                                warmSnap?.resetAtUtcMs ?: acc.quotaResetAtUtcMs,
                                warmSnap?.capturedAtMs ?: acc.quotaFetchedAtMs,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                QuotaRingAvatar(
                                    acc.displayName,
                                    warmPct,
                                    false,
                                    AvatarPalette[Math.floorMod(acc.sortOrder, AvatarPalette.size)],
                                    size = 28.dp,
                                    avatarUri = acc.avatarUri,
                                    avatarLocalPath = acc.avatarLocalPath,
                                    avatarCacheKey = acc.avatarFetchedAtMs?.toString(),
                                    isAwaitingResetSync = acc.id in quotaSummary.awaitingResetAccountIds,
                                    isStale = warmEval.sourceStatus == QuotaSourceStatus.STALE,
                                )
                                Text(acc.displayName, style = MuseHubTextStyles.Control, color = colors.textPrimary, maxLines = 1, modifier = Modifier.weight(1f))
                            }
                            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(colors.bgWell).padding(horizontal = 8.dp, vertical = 6.dp)) {
                                Text(acc.lastSnippet.ifBlank { acc.lastChatUrl.removePrefix("https://") }, style = MuseHubTextStyles.Meta, color = colors.textSecondary, maxLines = 2)
                            }
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(if (acc.lastAuthState == AuthState.LOGGED_IN) "Live" else "Open", style = MuseHubTextStyles.Meta, color = colors.statusOk)
                                Spacer(Modifier.weight(1f))
                                Text("Resume", style = MuseHubTextStyles.Control, color = colors.textPrimary)
                            }
                        }
                    }
                }
            }
        }
        quotaSummary.exceeded.forEach { banner ->
            item(key = "exceeded_${banner.accountId}") {
                QuotaExceededBanner(
                    banner = banner,
                    onClick = { attributionAccountId = banner.accountId },
                )
            }
        }
        if (!state.accountsLoaded) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.bgSurface)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp))
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Loading profiles", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
                    Text("Restoring account state.", style = MuseHubTextStyles.Body, color = colors.textSecondary)
                }
            }
        } else if (state.visibleAccounts.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.bgSurface)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp))
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(if (state.allAccounts.isEmpty()) "No accounts yet" else "No matching accounts", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
                    Text("Add an isolated Muse profile to open and resume chats without reloading.", style = MuseHubTextStyles.Body, color = colors.textSecondary)
                    if (state.allAccounts.isEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Box(
                            modifier = Modifier.heightIn(min = 48.dp).clickable(onClick = viewModel::openAddDialog),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(Modifier.height(38.dp).clip(RoundedCornerShape(10.dp)).background(colors.ctaContainer).padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
                                Text("Add account", style = MuseHubTextStyles.Control, color = colors.ctaOnContainer)
                            }
                        }
                    }
                }
            }
        } else {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Accounts", style = MuseHubTextStyles.SectionHeader, color = colors.textPrimary)
                    Spacer(Modifier.weight(1f))
                    Text("Hold row for options", style = MuseHubTextStyles.Meta, color = colors.textTertiary)
                }
            }
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.bgSurface)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp)),
                ) {
                    state.visibleAccounts.forEachIndexed { idx, acc ->
                        if (idx > 0) HorizontalDivider(modifier = Modifier.padding(start = 68.dp), color = colors.borderSubtle, thickness = 1.dp)
                        val pendingItem = state.pendingByAccount[acc.id]
                        val rowSnap = state.quotaSnapshotsByAccount[acc.id]
                        val rowPct = rowSnap?.weeklyFreePercent ?: acc.quotaWeeklyPercent
                        val rowEval = QuotaRolloverEvaluator(tickClock).evaluate(
                            rowPct,
                            rowSnap?.resetAtUtcMs ?: acc.quotaResetAtUtcMs,
                            rowSnap?.capturedAtMs ?: acc.quotaFetchedAtMs,
                        )
                        AccountRow(
                            account = acc,
                            pending = pendingItem,
                            sharedBadge = state.sharedBadges[acc.id],
                            quotaPercent = rowPct,
                            isStale = rowEval.sourceStatus == QuotaSourceStatus.STALE,
                            isAwaitingResetSync = acc.id in quotaSummary.awaitingResetAccountIds,
                            pendingInFlight = pendingItem?.request?.approvalId in inFlightPendingIds,
                            tint = AvatarPalette[Math.floorMod(acc.sortOrder, AvatarPalette.size)],
                            onOpen = { onOpenAccount(acc.id) },
                            onLongPress = { menuAccount = acc },
                            onToggleSleep = { viewModel.toggleSleep(acc) },
                            onOpenQuota = { attributionAccountId = acc.id; quotaRefreshNotice = null },
                            onAllow = { pendingItem?.let { viewModel.allowPending(it.request.approvalId) } },
                            onAlways = { pendingItem?.let { viewModel.alwaysPending(it.request.approvalId) } },
                            onDeny = { pendingItem?.let { viewModel.denyPending(it.request.approvalId) } },
                        )
                    }
                }
            }
        }
        quotaSummary.handoff?.let { handoff ->
            item {
                val isExceeded = handoff.sourcePercent == 0
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.bgSurface)
                        .border(1.dp, if (isExceeded) colors.statusDanger else colors.borderSubtle, RoundedCornerShape(12.dp))
                        .clickable { onHandoffClick(handoff.sourceId, handoff.targetId) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (isExceeded) {
                        MuseAlertTriangleIcon(tint = colors.statusDanger, size = 15.dp)
                    } else {
                        MuseSwapIcon(tint = colors.statusReview, size = 15.dp)
                    }
                    Text(
                        "${handoff.sourceName} ${handoff.sourcePercent}% -> Move chat to ${handoff.targetName} (${handoff.targetPercent}%)",
                        style = MuseHubTextStyles.Meta.copy(fontFeatureSettings = "tnum"),
                        color = colors.textSecondary,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                    )
                    MuseChevronRightIcon(tint = colors.textTertiary, size = 14.dp)
                }
            }
        }
    }

    attributionAccountId?.let { id ->
        val target = state.allAccounts.firstOrNull { it.id == id }
        if (target != null) {
            val snap = state.quotaSnapshotsByAccount[target.id]
            val itemsFlow = remember(snap?.id) {
                snap?.id?.let { viewModel.observeAttributionItems(it) } ?: kotlinx.coroutines.flow.flowOf(emptyList())
            }
            val items by itemsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
            QuotaAttributionSheet(
                ui = HubQuotaMapper.buildAttributionSheet(target, snap, items, tickClock),
                onDismiss = { attributionAccountId = null; quotaRefreshNotice = null },
                onRefreshClick = {
                    quotaRefreshNotice = viewModel.refreshQuota(target).inlineSheetStatus(target.displayName)
                },
                statusMessage = quotaRefreshNotice,
            )
        }
    }

    if (state.showAddDialog) {
        AddAccountDialog(
            defaultRegion = state.regionPresets.firstOrNull { it.id == "sg-sin" }?.id ?: "us-nyc",
            onDismiss = viewModel::dismissAddDialog,
            onCreate = viewModel::createAccount,
        )
    }

    menuAccount?.let { target ->
        ModalBottomSheet(onDismissRequest = { menuAccount = null }, containerColor = colors.bgSurface) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(target.displayName, style = MuseHubTextStyles.SubTitle, color = colors.textPrimary, modifier = Modifier.padding(bottom = 8.dp))
                SheetRow("Resume latest chat") { menuAccount = null; onOpenAccount(target.id) }
                SheetRow(if (target.isWatched) "Stop background watch" else "Watch in background") { menuAccount = null; viewModel.toggleWatch(target) }
                SheetRow(if (target.isPinnedKeepAlive) "Unpin Keep-Alive" else "Pin Keep-Alive (max 4)") { menuAccount = null; viewModel.togglePin(target) }
                SheetRow(if (target.isSleeping) "Wake account" else "Sleep & keep login") { menuAccount = null; viewModel.toggleSleep(target) }
                SheetRow("Delete profile", isDanger = true) { menuAccount = null; confirmDelete = target }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    confirmDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            containerColor = colors.bgSurface,
            title = { Text("Delete ${target.displayName}?", style = MuseHubTextStyles.SubTitle, color = colors.textPrimary) },
            text = { Text("Removes account from Hub now and purges its Chromium profile on next cold start (two-phase safe delete).", style = MuseHubTextStyles.Body, color = colors.textSecondary) },
            confirmButton = { TextButton(onClick = { confirmDelete = null; viewModel.requestDelete(target) }) { Text("Delete", color = colors.statusDanger) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel", color = colors.textSecondary) } },
        )
    }
}

@Composable
private fun SheetRow(label: String, isDanger: Boolean = false, onClick: () -> Unit) {
    val colors = MuseHubTheme.colors
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MuseHubTextStyles.RowTitle, color = if (isDanger) colors.statusDanger else colors.textPrimary)
    }
}

@Composable
private fun FilterChipPill(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MuseHubTheme.colors
    val shape = RoundedCornerShape(999.dp)
    Box(Modifier.heightIn(min = 48.dp).clickable(onClick = onClick).padding(horizontal = 2.dp), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .height(28.dp)
                .clip(shape)
                .background(if (selected) colors.ctaContainer else colors.bgSurface)
                .then(if (selected) Modifier else Modifier.border(1.dp, colors.borderSubtle, shape))
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(label, style = MuseHubTextStyles.Control, color = if (selected) colors.ctaOnContainer else colors.textSecondary, maxLines = 1)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AccountRow(
    account: AccountEntity,
    pending: PendingApproval?,
    sharedBadge: String? = null,
    quotaPercent: Int?,
    isStale: Boolean,
    isAwaitingResetSync: Boolean,
    pendingInFlight: Boolean = false,
    tint: Color,
    onOpen: () -> Unit,
    onLongPress: () -> Unit,
    onToggleSleep: () -> Unit,
    onOpenQuota: () -> Unit,
    onAllow: () -> Unit,
    onAlways: () -> Unit,
    onDeny: () -> Unit,
) {
    val colors = MuseHubTheme.colors
    val pct = quotaPercent?.coerceIn(0, 100)
    val badgeColor = when {
        account.isSleeping -> colors.textSecondary
        pct == null -> colors.textTertiary
        pct == 0 -> colors.statusDanger
        isAwaitingResetSync -> colors.statusReview
        pct < QuotaRolloverEvaluator.LOW_QUOTA_THRESHOLD -> colors.statusReview
        else -> colors.statusOk
    }
    Column(Modifier.fillMaxWidth().combinedClickable(onClick = onOpen, onLongClick = onLongPress)) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            QuotaRingAvatar(
                account.displayName,
                quotaPercent,
                account.isSleeping,
                tint,
                size = 40.dp,
                avatarUri = account.avatarUri,
                avatarLocalPath = account.avatarLocalPath,
                avatarCacheKey = account.avatarFetchedAtMs?.toString(),
                isAwaitingResetSync = isAwaitingResetSync,
                isStale = isStale,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(account.displayName, style = MuseHubTextStyles.RowTitle, color = if (account.isSleeping) colors.textTertiary else colors.textPrimary, maxLines = 1)
                    if (account.isPinnedKeepAlive) MusePinIcon(tint = colors.textTertiary)
                    if (!account.isSleeping && pct == 0) MuseAlertTriangleIcon(tint = colors.statusDanger, size = 13.dp)
                }
                val modeTag = if (account.isolationMode == IsolationMode.DEDICATED_SLOT) "Slot ${account.assignedSlotIndex ?: 1}" else "Shared"
                val watchTag = if (account.isWatched && !account.isSleeping) " · Watch" else ""
                val authTag = when (account.lastAuthState) { AuthState.LOGGED_IN -> "Signed in"; AuthState.LOGGED_OUT -> "Sign in"; AuthState.UNKNOWN -> "Checking" }
                val syncTag = if (!account.isSleeping && isAwaitingResetSync) " · Sync due" else ""
                val sharedTag = if (sharedBadge != null) " · $sharedBadge" else ""
                Text("${account.regionPresetId.uppercase()} · $modeTag · ${if (account.isSleeping) "Sleeping" else authTag}$watchTag$syncTag$sharedTag", style = MuseHubTextStyles.Meta, color = colors.textTertiary, maxLines = 2)
            }
            Box(
                Modifier.heightIn(min = 48.dp).clickable(onClick = if (account.isSleeping) onToggleSleep else onOpenQuota),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.height(30.dp).clip(RoundedCornerShape(8.dp)).background(if (!account.isSleeping && pct == 0) colors.statusDangerContainer else colors.bgWell).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (account.isSleeping) "Wake" else (pct?.let { "$it%" } ?: "—"),
                        style = MuseHubTextStyles.Control.copy(fontFeatureSettings = "tnum"),
                        color = badgeColor,
                    )
                }
            }
        }
        if (pending != null) {
            Box(Modifier.fillMaxWidth().padding(start = 66.dp, end = 14.dp, bottom = 12.dp)) {
                val action = when {
                    pending.isHardBlocked -> ApprovalRowAction.HardBlocked("Open", onOpen, onDeny)
                    !pending.allowQuickActions -> ApprovalRowAction.ReviewOnly("Open", onOpen, onDeny)
                    else -> ApprovalRowAction.Standard(onAllow, onAlways, onDeny)
                }
                InlineApprovalRow(
                    host = pending.request.targetHost,
                    subtitle = if (pending.isHardBlocked) pending.reason else pending.request.summary.ifBlank { pending.reason },
                    action = action,
                    inFlight = pendingInFlight,
                )
            }
        }
    }
}

@Composable
private fun AddAccountDialog(
    defaultRegion: String,
    onDismiss: () -> Unit,
    onCreate: (String, String, IsolationMode) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var region by remember { mutableStateOf(defaultRegion) }
    var dedicated by remember { mutableStateOf(false) }
    val colors = MuseHubTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.bgSurface,
        title = { Text("Add account", style = MuseHubTextStyles.SubTitle, color = colors.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Display name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("sg-sin", "us-nyc", "jp-tyo", "gb-lon").forEach { preset ->
                        FilterChipPill(preset.substringBefore("-").uppercase(), region == preset) { region = preset }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChipPill("Shared pool", !dedicated) { dedicated = false }
                    FilterChipPill("Dedicated slot", dedicated) { dedicated = true }
                }
                Text("Dedicated slot isolates proxy/VPN routing in its own OS process (activates in M3).", style = MuseHubTextStyles.Meta, color = colors.textTertiary)
            }
        },
        confirmButton = { TextButton(onClick = { onCreate(name, region, if (dedicated) IsolationMode.DEDICATED_SLOT else IsolationMode.SHARED_POOL) }, enabled = name.isNotBlank()) { Text("Create", color = colors.textPrimary) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = colors.textSecondary) } },
    )
}
