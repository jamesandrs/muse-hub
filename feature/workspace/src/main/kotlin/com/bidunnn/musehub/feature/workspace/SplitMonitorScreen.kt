package com.bidunnn.musehub.feature.workspace

import android.app.ActivityManager
import android.content.Context
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.bidunnn.musehub.core.database.AccountEntity
import com.bidunnn.musehub.core.networkvpn.TunnelState
import com.bidunnn.musehub.core.ui.theme.MuseHubTextStyles
import com.bidunnn.musehub.core.ui.theme.MuseHubTheme
import com.bidunnn.musehub.core.webviewengine.IsolationModeGuard

@Composable
fun SplitMonitorContent(
    accounts: List<AccountEntity>,
    tunnelStates: Map<String, TunnelState>,
    viewModel: WorkspaceViewModel,
    onMaximize: (String) -> Unit,
    onOpenNetwork: () -> Unit,
) {
    val colors = MuseHubTheme.colors
    val context = LocalContext.current
    val memInfo = remember {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        ActivityManager.MemoryInfo().also(am::getMemoryInfo)
    }
    val totalGb = (memInfo.totalMem / 1_073_741_824.0).coerceAtLeast(1.0)
    val usedGb = ((memInfo.totalMem - memInfo.availMem) / 1_073_741_824.0).coerceIn(0.0, totalGb)
    val usedFrac = (usedGb / totalGb).toFloat()

    var slot1Id by remember(accounts) { mutableStateOf(accounts.getOrNull(0)?.id) }
    var slot2Id by remember(accounts) { mutableStateOf(accounts.getOrNull(1)?.id ?: accounts.getOrNull(0)?.id) }
    var activePane by remember { mutableIntStateOf(0) }
    val slot1 = accounts.firstOrNull { it.id == slot1Id }
    val slot2 = accounts.firstOrNull { it.id == slot2Id }

    Column(Modifier.fillMaxSize().background(colors.bgCanvas).padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Compact live RAM meter bar
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (activePane == 0) "Editing S1" else "Editing S2", style = MuseHubTextStyles.Control, color = colors.textSecondary)
            Spacer(Modifier.weight(1f))
            Text("%.1f / %.1f GB RAM".format(usedGb, totalGb), style = MuseHubTextStyles.Meta, color = colors.textTertiary)
            Box(Modifier.width(72.dp).height(5.dp).clip(RoundedCornerShape(3.dp)).background(colors.bgWell)) {
                Box(Modifier.fillMaxWidth(usedFrac).fillMaxHeight().background(if (usedFrac > 0.85f) colors.statusDanger else colors.statusOk))
            }
        }

        if (accounts.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Add accounts in Hub to use Split View.", style = MuseHubTextStyles.Body, color = colors.textSecondary)
            }
        } else {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val sideBySide = maxWidth >= 600.dp
                if (sideBySide) {
                    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SplitPane("S1", slot1, tunnelStates[slot1?.id], activePane == 0, colors.statusOk, viewModel, { activePane = 0 }, onMaximize, onOpenNetwork, Modifier.weight(1f).fillMaxHeight())
                        SplitPane("S2", slot2, tunnelStates[slot2?.id], activePane == 1, colors.statusStreamAlt, viewModel, { activePane = 1 }, onMaximize, onOpenNetwork, Modifier.weight(1f).fillMaxHeight())
                    }
                } else {
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SplitPane("S1", slot1, tunnelStates[slot1?.id], activePane == 0, colors.statusOk, viewModel, { activePane = 0 }, onMaximize, onOpenNetwork, Modifier.weight(1f).fillMaxWidth())
                        SplitPane("S2", slot2, tunnelStates[slot2?.id], activePane == 1, colors.statusStreamAlt, viewModel, { activePane = 1 }, onMaximize, onOpenNetwork, Modifier.weight(1f).fillMaxWidth())
                    }
                }
            }
        }

        // Bottom horizontal slot-swapper strip
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            accounts.forEachIndexed { idx, acc ->
                val inS1 = acc.id == slot1Id
                val inS2 = acc.id == slot2Id
                val border = when { inS1 -> colors.statusOk; inS2 -> colors.statusStreamAlt; else -> colors.borderSubtle }
                Column(
                    Modifier.width(96.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).background(colors.bgSurface).border(1.dp, border, RoundedCornerShape(10.dp)).clickable {
                        if (activePane == 0) slot1Id = acc.id else slot2Id = acc.id
                    }.padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text("S${idx + 1} · ${acc.regionPresetId.substringBefore("-").uppercase()}", style = MuseHubTextStyles.Meta, color = colors.textTertiary, maxLines = 1)
                    Text(acc.displayName, style = MuseHubTextStyles.Control, color = colors.textPrimary, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun SplitPane(
    slotLabel: String,
    account: AccountEntity?,
    tunnelState: TunnelState?,
    focused: Boolean,
    accent: Color,
    viewModel: WorkspaceViewModel,
    onFocus: () -> Unit,
    onMaximize: (String) -> Unit,
    onOpenNetwork: () -> Unit,
    modifier: Modifier,
) {
    val colors = MuseHubTheme.colors
    val border = if (focused) accent else colors.borderSubtle
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(colors.bgSurface).border(1.dp, border, RoundedCornerShape(14.dp)).clickable(onClick = onFocus)) {
        Row(Modifier.fillMaxWidth().height(34.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(accent))
            Text("$slotLabel · ${account?.displayName ?: "Empty"}", style = MuseHubTextStyles.Control, color = colors.textPrimary, maxLines = 1, modifier = Modifier.weight(1f))
            if (account != null) {
                Text(account.regionPresetId.substringBefore("-").uppercase(), style = MuseHubTextStyles.MonoData, color = colors.textTertiary)
                Text("Full", style = MuseHubTextStyles.Control, color = colors.textSecondary, modifier = Modifier.clickable { onMaximize(account.id) }.padding(horizontal = 6.dp, vertical = 4.dp))
            }
        }
        HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
        when {
            account == null -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Text("Select an account below", style = MuseHubTextStyles.Meta, color = colors.textTertiary) }
            tunnelState is TunnelState.FailedBlocked -> Box(Modifier.weight(1f).fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Blocked (${tunnelState.detectedRegion ?: "err"})", style = MuseHubTextStyles.Control, color = colors.statusDanger)
                    Text("Fix route", style = MuseHubTextStyles.Control, color = colors.textPrimary, modifier = Modifier.clickable(onClick = onOpenNetwork))
                }
            }
            !IsolationModeGuard.canOpenInSharedPool(account.isolationMode) -> Box(Modifier.weight(1f).fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                Text("Dedicated :slot${account.assignedSlotIndex ?: 1} process isolates proxy outside main WebViewPool.", style = MuseHubTextStyles.Meta, color = colors.textSecondary)
            }
            else -> {
                val canvasInt = colors.bgCanvas.toArgb()
                val isDark = colors.isDark
                key(account.id) {
                    AndroidView(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        factory = { ctx ->
                            val wv = viewModel.acquireWebView(account, ctx, canvasInt, isDark) ?: error("Shared pool unavailable")
                            (wv.parent as? ViewGroup)?.removeView(wv)
                            wv
                        },
                        update = { wv -> viewModel.setDarkMode(account.id, isDark) },
                    )
                }
            }
        }
    }
}
