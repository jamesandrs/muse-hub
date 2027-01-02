package com.bidunnn.musehub.feature.workspace

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bidunnn.musehub.core.database.AccountEntity
import com.bidunnn.musehub.core.database.AutoApproveLevel
import com.bidunnn.musehub.core.ui.components.MuseLockIcon
import com.bidunnn.musehub.core.ui.components.MuseSwitch
import com.bidunnn.musehub.core.ui.components.QuotaRingAvatar
import com.bidunnn.musehub.core.ui.theme.MuseHubTextStyles
import com.bidunnn.musehub.core.ui.theme.MuseHubTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickAccountSheet(
    current: AccountEntity,
    accounts: List<AccountEntity>,
    warmIds: Set<String>,
    onDismissRequest: () -> Unit,
    onSwitch: (String) -> Unit,
    onSleepAndClose: () -> Unit,
    onKeepWarmHome: () -> Unit,
    onOpenSpoof: () -> Unit,
    onOpenNetwork: () -> Unit,
    onReload: () -> Unit,
    onGoHome: () -> Unit,
    onImportSession: () -> Unit,
    onLevelChange: (AutoApproveLevel) -> Unit,
    onWatchChange: (Boolean) -> Unit,
    onResyncAvatar: () -> Unit,
    onDiagnostics: () -> Unit,
) {
    val colors = MuseHubTheme.colors
    val windowHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        containerColor = colors.bgSurface,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
        sheetState = sheetState,
        sheetGesturesEnabled = QuickAccountSheetPolicy.modalConfig.sheetGesturesEnabled,
        dragHandle = null,
        contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom) },
    ) {
        // The cap belongs on the sheet content: Material 3 measures the sheet inside a full-height,
        // top-aligned container and only then offsets it downward, so capping the sheet node itself
        // would shrink that container and pin the sheet to the top of the window.
        Column(Modifier.fillMaxWidth().heightIn(max = QuickAccountSheetPolicy.sheetMaxHeight(windowHeight))) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag(QuickAccountSheetPolicy.QUICK_SHEET_HANDLE_TAG),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .width(32.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(colors.borderStrong),
                )
            }
            QuickAccountSheetContent(
                current = current,
                accounts = accounts,
                warmIds = warmIds,
                onSwitch = onSwitch,
                onSleepAndClose = onSleepAndClose,
                onKeepWarmHome = onKeepWarmHome,
                onOpenSpoof = onOpenSpoof,
                onOpenNetwork = onOpenNetwork,
                onReload = onReload,
                onGoHome = onGoHome,
                onImportSession = onImportSession,
                onLevelChange = onLevelChange,
                onWatchChange = onWatchChange,
                onResyncAvatar = onResyncAvatar,
                onDiagnostics = onDiagnostics,
            )
        }
    }
}

@Composable
private fun QuickAccountSheetContent(
    current: AccountEntity,
    accounts: List<AccountEntity>,
    warmIds: Set<String>,
    onSwitch: (String) -> Unit,
    onSleepAndClose: () -> Unit,
    onKeepWarmHome: () -> Unit,
    onOpenSpoof: () -> Unit,
    onOpenNetwork: () -> Unit,
    onReload: () -> Unit,
    onGoHome: () -> Unit,
    onImportSession: () -> Unit,
    onLevelChange: (AutoApproveLevel) -> Unit,
    onWatchChange: (Boolean) -> Unit,
    onResyncAvatar: () -> Unit,
    onDiagnostics: () -> Unit,
) {
    val colors = MuseHubTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .testTag(QuickAccountSheetPolicy.QUICK_SHEET_BODY_TAG)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Warm accounts (no reload)", style = MuseHubTextStyles.SectionHeader, color = colors.textPrimary)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            accounts.forEach { acc ->
                val isCurrent = acc.id == current.id
                val isWarm = acc.id in warmIds
                Column(
                    modifier = Modifier
                        .widthIn(min = 56.dp, max = 84.dp)
                        .heightIn(min = 48.dp)
                        .clickable { onSwitch(acc.id) }
                        .padding(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    QuotaRingAvatar(acc.displayName, acc.quotaWeeklyPercent, acc.isSleeping && !isWarm, WorkspacePalette[Math.floorMod(acc.sortOrder, WorkspacePalette.size)], size = 42.dp, avatarUri = acc.avatarUri, avatarLocalPath = acc.avatarLocalPath, avatarCacheKey = acc.avatarFetchedAtMs?.toString())
                    Text(
                        text = QuickAccountSheetPolicy.warmChipLabel(acc.displayName),
                        style = if (isCurrent) MuseHubTextStyles.Control else MuseHubTextStyles.Meta,
                        color = if (isCurrent) colors.textPrimary else colors.textSecondary,
                        maxLines = QuickAccountSheetPolicy.WARM_LABEL_MAX_LINES,
                        overflow = QuickAccountSheetPolicy.WARM_LABEL_OVERFLOW,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Auto-approve", style = MuseHubTextStyles.Control, color = colors.textPrimary, modifier = Modifier.weight(1f))
            MuseLockIcon(tint = colors.statusDanger, size = 12.dp)
            Spacer(Modifier.width(4.dp))
            Text("Payments blocked", style = MuseHubTextStyles.Meta, color = colors.statusDanger)
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(colors.bgWell).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(AutoApproveLevel.L0_OFF to "Off", AutoApproveLevel.L1_WATCH to "Watch", AutoApproveLevel.L2_TRUST to "Trust", AutoApproveLevel.L3_AUTO to "Auto").forEach { (lvl, lbl) ->
                val sel = current.autoApproveLevel == lvl
                Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp)).background(if (sel) colors.ctaContainer else colors.bgWell).clickable { onLevelChange(lvl) }, contentAlignment = Alignment.Center) {
                    Text(lbl, style = MuseHubTextStyles.Control, color = if (sel) colors.ctaOnContainer else colors.textSecondary)
                }
            }
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Watch in background", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
                Text("Monitor unopened approval cards", style = MuseHubTextStyles.Meta, color = colors.textTertiary)
            }
            MuseSwitch(
                checked = current.isWatched,
                onCheckedChange = onWatchChange,
                modifier = Modifier.testTag(QuickAccountSheetPolicy.QUICK_SHEET_WATCH_TAG),
            )
        }
        HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
        SheetRow("Reload page", onClick = onReload)
        SheetRow("Reset blank & go to muse.ai", onClick = onGoHome)
        SheetRow("Import session (JSON)", color = colors.statusOk, onClick = onImportSession)
        SheetRow("Re-sync avatar", onClick = onResyncAvatar)
        SheetRow("Region & device spoof", onClick = onOpenSpoof)
        SheetRow("Network & WARP / proxy", onClick = onOpenNetwork)
        SheetRow("WebView diagnostics", onClick = onDiagnostics)
        SheetRow("Return to Hub (keep warm)", onClick = onKeepWarmHome)
        SheetRow("Sleep & keep login (free RAM)", color = colors.statusDanger, onClick = onSleepAndClose)
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun SheetRow(label: String, color: Color = MuseHubTheme.colors.textPrimary, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MuseHubTextStyles.RowTitle, color = color)
    }
}
