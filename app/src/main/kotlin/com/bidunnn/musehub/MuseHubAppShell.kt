package com.bidunnn.musehub

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bidunnn.musehub.core.networkvpn.TunnelConflictDecision
import com.bidunnn.musehub.core.networkvpn.TunnelState
import com.bidunnn.musehub.core.ui.components.MuseGridIcon
import com.bidunnn.musehub.core.ui.components.TunnelConflictSheet
import com.bidunnn.musehub.core.ui.components.TunnelConflictUi
import com.bidunnn.musehub.core.ui.components.MuseInboxIcon
import com.bidunnn.musehub.core.ui.components.MuseMoreIcon
import com.bidunnn.musehub.core.ui.components.MuseShieldIcon
import com.bidunnn.musehub.core.ui.theme.MuseHubTextStyles
import com.bidunnn.musehub.core.ui.theme.MuseHubTheme
import com.bidunnn.musehub.core.ui.theme.ThemeMode
import com.bidunnn.musehub.feature.hub.HubRoute
import com.bidunnn.musehub.feature.more.DownloadsStatsRoute
import com.bidunnn.musehub.feature.more.MoreRoute
import com.bidunnn.musehub.feature.network.NetworkRoute
import com.bidunnn.musehub.feature.queue.QueueRoute
import com.bidunnn.musehub.feature.spoof.SpoofRoute
import com.bidunnn.musehub.feature.vault.BroadcastRoute
import com.bidunnn.musehub.feature.vault.VaultRoute
import com.bidunnn.musehub.feature.workspace.WorkspaceRoute

private enum class TopTab(val label: String) { HUB("Hub"), QUEUE("Queue"), NETWORK("Network"), MORE("More") }

private sealed interface AppRoute {
    data class Tab(val tab: TopTab) : AppRoute
    data class Workspace(val accountId: String) : AppRoute
    data class Spoof(val accountId: String) : AppRoute
    data object Vault : AppRoute
    data object Broadcast : AppRoute
    data object DownloadsStats : AppRoute
}

@Composable
fun MuseHubAppShell(
    themeMode: ThemeMode,
    flagSecureEnabled: Boolean,
    hideNotificationPreviews: Boolean,
    biometricLockEnabled: Boolean,
    pendingCount: Int,
    deepLinkAccountId: String?,
    onDeepLinkConsumed: () -> Unit,
    isolationStatusLabel: String,
    isolationPassed: Boolean?,
    onThemeChange: (ThemeMode) -> Unit,
    onFlagSecureChange: (Boolean) -> Unit,
    onHidePreviewsChange: (Boolean) -> Unit,
    onBiometricLockChange: (Boolean) -> Unit,
    onRunIsolationSelfTest: () -> Unit,
    viewModel: AppShellViewModel = hiltViewModel(),
) {
    val backStack = remember { mutableStateListOf<AppRoute>(AppRoute.Tab(TopTab.HUB)) }
    val tunnelStates by viewModel.tunnelStates.collectAsStateWithLifecycle()
    val pendingConflict by viewModel.pendingConflict.collectAsStateWithLifecycle()
    val accountNames by viewModel.accountNames.collectAsStateWithLifecycle()
    val current = backStack.last()
    val activeTab = (current as? AppRoute.Tab)?.tab
    val colors = MuseHubTheme.colors
    val networkShieldTint: Color? = when {
        tunnelStates.values.any { it is TunnelState.FailedBlocked } -> colors.statusDanger
        tunnelStates.values.any { it is TunnelState.VerifiedConnected } -> colors.statusOk
        else -> null
    }

    LaunchedEffect(deepLinkAccountId) {
        if (!deepLinkAccountId.isNullOrBlank()) {
            backStack.clear()
            backStack.add(AppRoute.Tab(TopTab.HUB))
            backStack.add(AppRoute.Workspace(deepLinkAccountId))
            onDeepLinkConsumed()
        }
    }

    fun pop() { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) else { backStack.clear(); backStack.add(AppRoute.Tab(TopTab.HUB)) } }
    fun selectTab(tab: TopTab) { backStack.clear(); backStack.add(AppRoute.Tab(tab)) }
    BackHandler(enabled = backStack.size > 1) { pop() }

    val body: @Composable () -> Unit = {
        when (current) {
            is AppRoute.Tab -> when (current.tab) {
                TopTab.HUB -> HubRoute(
                    onOpenAccount = { id -> backStack.add(AppRoute.Workspace(id)) },
                    onOpenSplit = { backStack.add(AppRoute.Workspace("split")) },
                    onOpenNetwork = { selectTab(TopTab.NETWORK) },
                    onOpenBroadcast = { backStack.add(AppRoute.Broadcast) },
                    // BroadcastRoute in :feature:vault currently accepts only onBack; source/target pre-selection is unlinked.
                    onHandoffClick = { _, _ -> backStack.add(AppRoute.Broadcast) },
                )
                TopTab.QUEUE -> QueueRoute(onOpenAccount = { id -> backStack.add(AppRoute.Workspace(id)) })
                TopTab.NETWORK -> NetworkRoute()
                TopTab.MORE -> MoreRoute(
                    themeMode = themeMode,
                    flagSecureEnabled = flagSecureEnabled,
                    hideNotificationPreviews = hideNotificationPreviews,
                    biometricLockEnabled = biometricLockEnabled,
                    isolationStatusLabel = isolationStatusLabel,
                    isolationPassed = isolationPassed,
                    onThemeChange = onThemeChange,
                    onFlagSecureChange = onFlagSecureChange,
                    onHidePreviewsChange = onHidePreviewsChange,
                    onBiometricLockChange = onBiometricLockChange,
                    onRunIsolationSelfTest = onRunIsolationSelfTest,
                    onOpenVault = { backStack.add(AppRoute.Vault) },
                    onOpenBroadcast = { backStack.add(AppRoute.Broadcast) },
                    onOpenDownloadsStats = { backStack.add(AppRoute.DownloadsStats) },
                )
            }
            is AppRoute.Workspace -> WorkspaceRoute(
                accountId = current.accountId,
                onBackHome = ::pop,
                onSwitchAccount = { nextId -> backStack[backStack.lastIndex] = AppRoute.Workspace(nextId) },
                onOpenSpoof = { id -> backStack.add(AppRoute.Spoof(id)) },
                onOpenNetwork = { selectTab(TopTab.NETWORK) },
            )
            is AppRoute.Spoof -> SpoofRoute(accountId = current.accountId, onBack = ::pop)
            AppRoute.Vault -> VaultRoute(onBack = ::pop, onOpenBroadcast = { backStack.add(AppRoute.Broadcast) })
            AppRoute.Broadcast -> BroadcastRoute(onBack = ::pop)
            AppRoute.DownloadsStats -> DownloadsStatsRoute(onBack = ::pop)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(colors.bgCanvas).windowInsetsPadding(WindowInsets.statusBars)) {
        val useRail = maxWidth >= 600.dp && activeTab != null
        if (useRail) {
            Row(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars)) {
                Column(Modifier.width(80.dp).fillMaxHeight().background(colors.bgSurface).padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TopTab.entries.forEach { tab -> NavItem(tab, activeTab == tab, if (tab == TopTab.QUEUE) pendingCount else 0, if (tab == TopTab.NETWORK) networkShieldTint else null) { selectTab(tab) } }
                }
                VerticalDivider(color = colors.borderSubtle, thickness = 1.dp)
                Box(Modifier.weight(1f).fillMaxHeight()) { body() }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth()) { body() }
                if (activeTab != null) {
                    Column(Modifier.fillMaxWidth().background(colors.bgSurface).windowInsetsPadding(WindowInsets.navigationBars)) {
                        HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                        Row(Modifier.fillMaxWidth().height(68.dp), verticalAlignment = Alignment.CenterVertically) {
                            TopTab.entries.forEach { tab -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { NavItem(tab, activeTab == tab, if (tab == TopTab.QUEUE) pendingCount else 0, if (tab == TopTab.NETWORK) networkShieldTint else null) { selectTab(tab) } } }
                        }
                    }
                }
            }
        }
        pendingConflict?.let { conflict ->
            val activeNames = conflict.activeAccountIds.map { accountNames[it] ?: it }.joinToString(", ")
            val requestedName = accountNames[conflict.requestedAccountId] ?: conflict.requestedAccountId
            TunnelConflictSheet(
                conflict = TunnelConflictUi(
                    activeNames = activeNames,
                    requestedName = requestedName,
                    activeExit = conflict.activeRegionPresetId.uppercase(),
                    requestedExit = conflict.requestedRegionPresetId.uppercase(),
                ),
                onSwitch = { viewModel.resolveConflict(TunnelConflictDecision.SwitchTunnel) },
                onShare = { viewModel.resolveConflict(TunnelConflictDecision.ShareActiveExit) },
                onKeep = { viewModel.resolveConflict(TunnelConflictDecision.KeepActive) },
                onCancel = { viewModel.dismissConflict() },
            )
        }
    }
}

@Composable
private fun NavItem(tab: TopTab, selected: Boolean, badgeCount: Int, networkTint: Color?, onClick: () -> Unit) {
    val colors = MuseHubTheme.colors
    val iconTint: Color = when {
        tab == TopTab.NETWORK && networkTint != null -> networkTint
        selected -> colors.textPrimary
        else -> colors.textTertiary
    }
    Column(modifier = Modifier.clickable(onClick = onClick).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(contentAlignment = Alignment.TopEnd) {
            Box(Modifier.width(48.dp).height(28.dp).clip(RoundedCornerShape(14.dp)).background(if (selected) colors.navIndicator else Color.Transparent), contentAlignment = Alignment.Center) {
                when (tab) {
                    TopTab.HUB -> MuseGridIcon(iconTint)
                    TopTab.QUEUE -> MuseInboxIcon(iconTint)
                    TopTab.NETWORK -> MuseShieldIcon(iconTint)
                    TopTab.MORE -> MuseMoreIcon(iconTint)
                }
            }
            if (badgeCount > 0) {
                Box(Modifier.size(16.dp).clip(CircleShape).background(colors.statusReview), contentAlignment = Alignment.Center) {
                    Text(if (badgeCount > 9) "9+" else badgeCount.toString(), color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Text(tab.label, style = MuseHubTextStyles.Meta, color = if (selected) colors.textPrimary else colors.textTertiary, maxLines = 1)
    }
}
