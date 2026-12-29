package com.bidunnn.musehub.feature.hub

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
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
import com.bidunnn.musehub.core.database.IsolationMode
import com.bidunnn.musehub.core.ui.components.MusePinIcon
import com.bidunnn.musehub.core.ui.components.MusePlusIcon
import com.bidunnn.musehub.core.ui.components.MuseSplitIcon
import com.bidunnn.musehub.core.ui.components.QuotaRingAvatar
import com.bidunnn.musehub.core.ui.components.RouteStatusPill
import com.bidunnn.musehub.core.ui.components.SlimSearchBar
import com.bidunnn.musehub.core.ui.theme.MuseHubTextStyles
import com.bidunnn.musehub.core.ui.theme.MuseHubTheme

private val AvatarPalette = listOf(
    Color(0xFF3E5C52), Color(0xFF2E547A), Color(0xFF6B5344),
    Color(0xFF534868), Color(0xFF4F5D6B), Color(0xFF6B5B3E),
)

@Composable
fun HubRoute(
    onOpenAccount: (String) -> Unit,
    onOpenSplit: () -> Unit,
    onOpenNetwork: () -> Unit,
    viewModel: HubViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = MuseHubTheme.colors

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(colors.bgCanvas),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Muse Hub", style = MuseHubTextStyles.ScreenTitle, color = colors.textPrimary)
                Spacer(Modifier.weight(1f))
                RouteStatusPill(label = "No tunnel", isVerified = false, onClick = onOpenNetwork)
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier.size(36.dp).clip(CircleShape).background(colors.ctaContainer).clickable(onClick = viewModel::openAddDialog),
                    contentAlignment = Alignment.Center,
                ) {
                    MusePlusIcon(tint = colors.ctaOnContainer, size = 16.dp)
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SlimSearchBar(
                    query = state.query,
                    onQueryChange = viewModel::onQueryChange,
                    placeholder = "Search chats, accounts, /skills",
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(colors.bgSurface)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(11.dp))
                        .clickable(onClick = onOpenSplit),
                    contentAlignment = Alignment.Center,
                ) {
                    MuseSplitIcon(tint = colors.textSecondary, size = 16.dp)
                }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilterChipPill("All", state.filter == HubFilter.All) { viewModel.onFilterChange(HubFilter.All) }
                state.folders.forEach { folder ->
                    FilterChipPill(folder.name, state.filter == HubFilter.Folder(folder.id)) {
                        viewModel.onFilterChange(HubFilter.Folder(folder.id))
                    }
                }
                FilterChipPill("Pinned", state.filter == HubFilter.Pinned) { viewModel.onFilterChange(HubFilter.Pinned) }
                FilterChipPill("Sleep", state.filter == HubFilter.Sleeping) { viewModel.onFilterChange(HubFilter.Sleeping) }
            }
        }
        state.notice?.let { msg ->
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.bgSurface)
                        .border(1.dp, colors.borderStrong, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(msg, style = MuseHubTextStyles.Meta, color = colors.textPrimary, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Dismiss",
                        style = MuseHubTextStyles.Control,
                        color = colors.textSecondary,
                        modifier = Modifier.clickable(onClick = viewModel::clearNotice).padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }
            }
        }
        if (state.visibleAccounts.isEmpty()) {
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
                    Text(
                        text = if (state.allAccounts.isEmpty()) "No accounts yet" else "No matching accounts",
                        style = MuseHubTextStyles.RowTitle,
                        color = colors.textPrimary,
                    )
                    Text(
                        text = "Add an isolated Muse profile to start. WebView engine wires up in Milestone 2.",
                        style = MuseHubTextStyles.Body,
                        color = colors.textSecondary,
                    )
                    if (state.allAccounts.isEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .height(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.ctaContainer)
                                .clickable(onClick = viewModel::openAddDialog)
                                .padding(horizontal = 18.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("Add account", style = MuseHubTextStyles.Control, color = colors.ctaOnContainer)
                        }
                    }
                }
            }
        } else {
            item {
                Text("Accounts", style = MuseHubTextStyles.SectionHeader, color = colors.textPrimary)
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
                        if (idx > 0) {
                            HorizontalDivider(modifier = Modifier.padding(start = 68.dp), color = colors.borderSubtle, thickness = 1.dp)
                        }
                        AccountRow(
                            account = acc,
                            tint = AvatarPalette[Math.floorMod(acc.sortOrder, AvatarPalette.size)],
                            onOpen = { onOpenAccount(acc.id) },
                            onToggleSleep = { viewModel.toggleSleep(acc) },
                        )
                    }
                }
            }
        }
    }

    if (state.showAddDialog) {
        AddAccountDialog(
            defaultRegion = state.regionPresets.firstOrNull { it.id == "sg-sin" }?.id ?: "us-nyc",
            onDismiss = viewModel::dismissAddDialog,
            onCreate = viewModel::createAccount,
        )
    }
}

@Composable
private fun FilterChipPill(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MuseHubTheme.colors
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = Modifier
            .height(28.dp)
            .clip(shape)
            .background(if (selected) colors.ctaContainer else colors.bgSurface)
            .then(if (selected) Modifier else Modifier.border(1.dp, colors.borderSubtle, shape))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MuseHubTextStyles.Control, color = if (selected) colors.ctaOnContainer else colors.textSecondary, maxLines = 1)
    }
}

@Composable
private fun AccountRow(
    account: AccountEntity,
    tint: Color,
    onOpen: () -> Unit,
    onToggleSleep: () -> Unit,
) {
    val colors = MuseHubTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(onClick = onOpen).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        QuotaRingAvatar(
            displayName = account.displayName,
            quotaPercent = account.quotaWeeklyPercent,
            isSleeping = account.isSleeping,
            avatarTint = tint,
            size = 40.dp,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = account.displayName,
                    style = MuseHubTextStyles.RowTitle,
                    color = if (account.isSleeping) colors.textTertiary else colors.textPrimary,
                    maxLines = 1,
                )
                if (account.isPinnedKeepAlive) MusePinIcon(tint = colors.textTertiary)
            }
            val modeTag = if (account.isolationMode == IsolationMode.DEDICATED_SLOT) "Slot ${account.assignedSlotIndex ?: 1}" else "Shared"
            Text(
                text = "${account.regionPresetId.uppercase()} · $modeTag · ${if (account.isSleeping) "Sleeping" else "Ready"}",
                style = MuseHubTextStyles.Meta,
                color = colors.textTertiary,
                maxLines = 1,
            )
        }
        Box(
            modifier = Modifier
                .height(30.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(colors.bgWell)
                .clickable(onClick = onToggleSleep)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (account.isSleeping) "Wake" else (account.quotaWeeklyPercent?.let { "$it%" } ?: "—"),
                style = MuseHubTextStyles.Control,
                color = colors.textSecondary,
            )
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
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Display name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("sg-sin", "us-nyc", "jp-tyo", "gb-lon").forEach { preset ->
                        FilterChipPill(preset.substringBefore("-").uppercase(), region == preset) { region = preset }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChipPill("Shared pool", !dedicated) { dedicated = false }
                    FilterChipPill("Dedicated slot", dedicated) { dedicated = true }
                }
                Text(
                    text = "Dedicated slot isolates proxy/VPN routing in its own OS process.",
                    style = MuseHubTextStyles.Meta,
                    color = colors.textTertiary,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onCreate(name, region, if (dedicated) IsolationMode.DEDICATED_SLOT else IsolationMode.SHARED_POOL) },
                enabled = name.isNotBlank(),
            ) { Text("Create", color = colors.textPrimary) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = colors.textSecondary) } },
    )
}
