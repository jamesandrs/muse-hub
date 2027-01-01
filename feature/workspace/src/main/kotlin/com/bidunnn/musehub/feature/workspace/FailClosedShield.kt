package com.bidunnn.musehub.feature.workspace

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.bidunnn.musehub.core.networkvpn.TunnelState
import com.bidunnn.musehub.core.ui.theme.MuseHubTextStyles
import com.bidunnn.musehub.core.ui.theme.MuseHubTheme

fun workspaceTunnelState(accountId: String, states: Map<String, TunnelState>): TunnelState? =
    if (accountId == "split") null else states[accountId] ?: TunnelState.Idle

@Composable
fun FailClosedShield(
    state: TunnelState,
    onRetryTunnel: () -> Unit,
    onOpenNetwork: () -> Unit,
    onSleepProfile: () -> Unit,
) {
    val colors = MuseHubTheme.colors
    val title = when (state) {
        TunnelState.Idle -> "Connection paused"
        TunnelState.Connecting -> "Connecting…"
        TunnelState.Verifying -> "Verifying exit…"
        is TunnelState.VerifiedConnected -> "Connection verified"
        is TunnelState.FailedBlocked -> "Connection paused"
    }
    Box(Modifier.fillMaxSize().background(colors.bgCanvas).padding(20.dp), contentAlignment = Alignment.Center) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(colors.bgSurface).border(1.dp, colors.statusDanger, RoundedCornerShape(20.dp)).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = MuseHubTextStyles.SubTitle, color = colors.textPrimary)
            Text("Fail-Closed Guard stopped traffic before your real IP could leak (0 B leaked).", style = MuseHubTextStyles.Body, color = colors.textSecondary)
            when (state) {
                is TunnelState.FailedBlocked -> {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(colors.bgWell)) {
                        DiffRow("Expected", state.expectedRegion, colors.statusOk)
                        HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                        DiffRow("Detected", state.detectedRegion ?: "Blocked", colors.statusDanger)
                    }
                    Text(state.reason, style = MuseHubTextStyles.Meta, color = colors.statusDanger)
                }
                TunnelState.Idle -> Text("No verified tunnel exit is active for this profile.", style = MuseHubTextStyles.Meta, color = colors.textSecondary)
                TunnelState.Connecting -> Text("Waiting for tunnel handshake and exit verification.", style = MuseHubTextStyles.Meta, color = colors.textSecondary)
                TunnelState.Verifying -> Text("Checking exit location against the expected region.", style = MuseHubTextStyles.Meta, color = colors.textSecondary)
                is TunnelState.VerifiedConnected -> Unit
            }
            Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).background(colors.ctaContainer).clickable(onClick = onRetryTunnel), contentAlignment = Alignment.Center) {
                Text("Retry tunnel", style = MuseHubTextStyles.Control, color = colors.ctaOnContainer)
            }
            Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).background(colors.bgWell).clickable(onClick = onOpenNetwork), contentAlignment = Alignment.Center) {
                Text("Switch endpoint / region", style = MuseHubTextStyles.Control, color = colors.textPrimary)
            }
            Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onSleepProfile), contentAlignment = Alignment.Center) {
                Text("Sleep profile", style = MuseHubTextStyles.Control, color = colors.textSecondary)
            }
        }
    }
}

@Composable
private fun DiffRow(label: String, value: String, valueColor: androidx.compose.ui.graphics.Color) {
    val colors = MuseHubTheme.colors
    androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MuseHubTextStyles.Meta, color = colors.textTertiary)
        Text(value, style = MuseHubTextStyles.MonoData, color = valueColor)
    }
}
