package com.bidunnn.musehub.feature.network

import android.app.Activity
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import com.bidunnn.musehub.core.networkvpn.TunnelState
import com.bidunnn.musehub.core.ui.components.MuseSwitch
import com.bidunnn.musehub.core.ui.theme.MuseHubTextStyles
import com.bidunnn.musehub.core.ui.theme.MuseHubTheme

@Composable
fun NetworkRoute(viewModel: NetworkViewModel = hiltViewModel()) {
    val colors = MuseHubTheme.colors
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val states by viewModel.states.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val pickedConfName by viewModel.pickedConfName.collectAsStateWithLifecycle()
    val openPorts by viewModel.openLocalPorts.collectAsStateWithLifecycle()
    val allowAny by viewModel.allowAnySupported.collectAsStateWithLifecycle()
    val killSwitch by viewModel.killSwitch.collectAsStateWithLifecycle()

    var selectedId by remember(accounts) { mutableStateOf(accounts.firstOrNull()?.id) }
    var proxyInput by remember { mutableStateOf("") }
    var wgInput by remember { mutableStateOf("") }
    var showManualWg by remember { mutableStateOf(false) }
    var pendingAutoWarp by remember { mutableStateOf(false) }
    var pendingConfUri by remember { mutableStateOf<Uri?>(null) }
    var pendingManualWg by remember { mutableStateOf(false) }
    val selectedAccount = accounts.firstOrNull { it.id == selectedId } ?: accounts.firstOrNull()

    val vpnConsent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val acc = selectedAccount
        if (res.resultCode == Activity.RESULT_OK && acc != null) {
            when {
                pendingAutoWarp -> viewModel.connectAutoWarp(acc)
                pendingConfUri != null -> viewModel.importWireGuardConfFile(acc, pendingConfUri!!)
                pendingManualWg -> viewModel.connectWireGuard(acc, wgInput)
            }
        }
        pendingAutoWarp = false
        pendingConfUri = null
        pendingManualWg = false
    }

    val confPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val acc = selectedAccount ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        val consent = viewModel.prepareVpnConsent()
        if (consent != null) {
            pendingConfUri = uri
            vpnConsent.launch(consent)
        } else {
            viewModel.importWireGuardConfFile(acc, uri)
        }
    }

    LazyColumn(Modifier.fillMaxSize().background(colors.bgCanvas), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Network", style = MuseHubTextStyles.ScreenTitle, color = colors.textPrimary)
                Spacer(Modifier.weight(1f))
                Text("WARP, .conf & Proxy", style = MuseHubTextStyles.Meta, color = colors.textTertiary)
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
        if (accounts.isNotEmpty()) {
            item {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    accounts.forEach { acc ->
                        val active = acc.id == selectedAccount?.id
                        Box(Modifier.heightIn(min = 48.dp).clickable { selectedId = acc.id }, contentAlignment = Alignment.Center) {
                            Box(Modifier.height(30.dp).clip(RoundedCornerShape(999.dp)).background(if (active) colors.ctaContainer else colors.bgSurface).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                                Text(acc.displayName, style = MuseHubTextStyles.Control, color = if (active) colors.ctaOnContainer else colors.textSecondary)
                            }
                        }
                    }
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.bgSurface).border(1.dp, colors.statusOk, RoundedCornerShape(18.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Cloudflare WARP (automatic)", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
                Text("Registers a free WARP key, sweeps endpoints, verifies exit via cdn-cgi/trace, and aligns your spoof preset.", style = MuseHubTextStyles.Meta, color = colors.textSecondary)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionButton("Auto-connect WARP", colors.ctaContainer, colors.ctaOnContainer, Modifier.weight(1.4f)) {
                        val acc = selectedAccount ?: return@ActionButton
                        val consent = viewModel.prepareVpnConsent()
                        if (consent != null) { pendingAutoWarp = true; vpnConsent.launch(consent) }
                        else viewModel.connectAutoWarp(acc)
                    }
                    ActionButton("Reset ID", colors.bgWell, colors.textPrimary, Modifier.weight(1f)) {
                        selectedAccount?.let(viewModel::resetWarpId)
                    }
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.bgSurface).border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("WireGuard .conf file", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary, modifier = Modifier.weight(1f))
                    pickedConfName?.let { Text(it, style = MuseHubTextStyles.MonoData, color = colors.statusOk, maxLines = 1) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionButton("Import .conf file", colors.ctaContainer, colors.ctaOnContainer, Modifier.weight(1.4f)) {
                        if (selectedAccount != null) confPicker.launch(arrayOf("*/*"))
                    }
                    ActionButton("Disconnect", colors.bgWell, colors.statusDanger, Modifier.weight(1f)) {
                        selectedAccount?.let { viewModel.disconnect(it.id) }
                    }
                }
                Text(if (showManualWg) "Hide manual paste" else "Paste text instead", style = MuseHubTextStyles.Meta, color = colors.textTertiary, modifier = Modifier.clickable { showManualWg = !showManualWg }.padding(vertical = 4.dp))
                if (showManualWg) {
                    OutlinedTextField(wgInput, { wgInput = it }, label = { Text("[Interface] ... [Peer] ...") }, maxLines = 4, modifier = Modifier.fillMaxWidth())
                    ActionButton("Connect pasted config", colors.bgWell, colors.textPrimary, Modifier.fillMaxWidth()) {
                        val acc = selectedAccount ?: return@ActionButton
                        val consent = viewModel.prepareVpnConsent()
                        if (consent != null) { pendingManualWg = true; vpnConsent.launch(consent) }
                        else viewModel.connectWireGuard(acc, wgInput)
                    }
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.bgSurface).border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Proxy relay (SOCKS5 / HTTP / HTTPS)", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
                OutlinedTextField(proxyInput, { proxyInput = it }, label = { Text("URL or host:port:user:pass") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionButton("Connect & verify", colors.ctaContainer, colors.ctaOnContainer, Modifier.weight(1f)) { selectedAccount?.let { viewModel.connectProxy(it, proxyInput) } }
                    ActionButton("Scan Clash", colors.bgWell, colors.textPrimary, Modifier.weight(1f)) { viewModel.scanLocalPorts() }
                }
                if (openPorts.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        openPorts.forEach { port -> ActionButton("127.0.0.1:$port", colors.statusOkContainer, colors.statusOk, Modifier) { proxyInput = "http://127.0.0.1:$port" } }
                    }
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.bgSurface).border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp))) {
                SwitchRow("Fail-closed kill switch", "Block egress until cdn-cgi/trace verifies exit", killSwitch, viewModel::setKillSwitch)
                HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                SwitchRow("Accept any Muse-supported country", "OFF by default (strict target country check)", allowAny, viewModel::setAllowAnySupported)
            }
        }
        item { Text("Routes by account", style = MuseHubTextStyles.SectionHeader, color = colors.textPrimary) }
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.bgSurface).border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp))) {
                if (accounts.isEmpty()) {
                    Text("Add an account in Hub to configure routes.", style = MuseHubTextStyles.Body, color = colors.textSecondary, modifier = Modifier.padding(16.dp))
                } else {
                    accounts.forEachIndexed { idx, acc ->
                        if (idx > 0) HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                        val st = states[acc.id] ?: TunnelState.Idle
                        val (label, col) = when (st) {
                            is TunnelState.VerifiedConnected -> "${st.trace.countryCode} · ${st.rttMs} ms" to colors.statusOk
                            is TunnelState.FailedBlocked -> "Blocked (${st.detectedRegion ?: "err"})" to colors.statusDanger
                            TunnelState.Connecting -> "Connecting" to colors.statusReview
                            TunnelState.Verifying -> "Verifying" to colors.statusReview
                            TunnelState.Idle -> "Idle" to colors.textTertiary
                        }
                        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(acc.displayName, style = MuseHubTextStyles.RowTitle, color = colors.textPrimary, modifier = Modifier.weight(1f))
                            Text(label, style = MuseHubTextStyles.Control, color = col)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionButton(label: String, bg: Color, fg: Color, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.heightIn(min = 48.dp).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxWidth().height(38.dp).clip(RoundedCornerShape(10.dp)).background(bg).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
            Text(label, style = MuseHubTextStyles.Control, color = fg, maxLines = 1)
        }
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val colors = MuseHubTheme.colors
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
            Text(subtitle, style = MuseHubTextStyles.Meta, color = colors.textTertiary)
        }
        MuseSwitch(checked = checked, onCheckedChange = onChange)
    }
}
