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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bidunnn.musehub.core.common.SupportedRegionRegistry
import com.bidunnn.musehub.core.database.IsolationMode
import com.bidunnn.musehub.core.database.VpnConflictPolicy
import com.bidunnn.musehub.core.networkvpn.TunnelMutationScope
import com.bidunnn.musehub.core.networkvpn.TunnelState
import com.bidunnn.musehub.core.ui.components.SharedConfigActionSheet
import com.bidunnn.musehub.core.ui.components.MuseSwitch
import com.bidunnn.musehub.core.ui.theme.MuseHubTextStyles
import com.bidunnn.musehub.core.ui.theme.MuseHubTheme

private enum class PendingAction { CONNECT, CONF, MANUAL, RETRY }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkRoute(viewModel: NetworkViewModel = hiltViewModel()) {
    val colors = MuseHubTheme.colors
    val registry = remember { SupportedRegionRegistry.loadBundled() }
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val states by viewModel.states.collectAsStateWithLifecycle()
    val pickedConfName by viewModel.pickedConfName.collectAsStateWithLifecycle()
    val sharedGroups by viewModel.sharedGroups.collectAsStateWithLifecycle()
    val pendingSharedAction by viewModel.pendingSharedAction.collectAsStateWithLifecycle()
    val openPorts by viewModel.openLocalPorts.collectAsStateWithLifecycle()
    val allowAny by viewModel.allowAnySupported.collectAsStateWithLifecycle()
    val killSwitch by viewModel.killSwitch.collectAsStateWithLifecycle()
    val warpPlusMasked by viewModel.warpPlusMasked.collectAsStateWithLifecycle()
    val warpDeviceTag by viewModel.warpDeviceTag.collectAsStateWithLifecycle()
    val bootstrapHandshake by viewModel.bootstrapHandshake.collectAsStateWithLifecycle()

    var selectedId by remember { mutableStateOf(accounts.firstOrNull()?.id) }
    var proxyInput by remember { mutableStateOf("") }
    var wgInput by remember { mutableStateOf("") }
    var showProxyPanel by remember { mutableStateOf(false) }
    var showManualWg by remember { mutableStateOf(false) }
    var showRegionSheet by remember { mutableStateOf(false) }
    val warpPlusState = rememberTextFieldState()
    var pendingAction by remember { mutableStateOf<PendingAction?>(null) }
    var pendingConfUri by remember { mutableStateOf<Uri?>(null) }

    LaunchedEffect(accounts) {
        if (selectedId == null || accounts.none { it.id == selectedId }) {
            selectedId = accounts.firstOrNull()?.id
        }
    }

    val selectedAccount = accounts.firstOrNull { it.id == selectedId } ?: accounts.firstOrNull()
    val state = selectedAccount?.let { states[it.id] } ?: TunnelState.Idle

    LaunchedEffect(selectedAccount?.id) {
        selectedAccount?.let(viewModel::restorePickedConf)
    }

    val vpnConsent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val acc = selectedAccount
        if (res.resultCode == Activity.RESULT_OK && acc != null) {
            when (pendingAction) {
                PendingAction.CONNECT -> viewModel.connectSelected(acc)
                PendingAction.CONF -> pendingConfUri?.let { viewModel.importWireGuardConfFile(acc, it) }
                PendingAction.MANUAL -> viewModel.connectWireGuard(acc, wgInput, "pasted.conf")
                PendingAction.RETRY -> viewModel.retryTunnel(acc)
                null -> Unit
            }
        }
        pendingAction = null
        pendingConfUri = null
    }

    val confPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val acc = selectedAccount ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        val consent = viewModel.prepareVpnConsent()
        if (consent != null) {
            pendingConfUri = uri
            pendingAction = PendingAction.CONF
            vpnConsent.launch(consent)
        } else {
            viewModel.importWireGuardConfFile(acc, uri)
        }
    }

    fun startConnect() {
        val acc = selectedAccount ?: return
        val consent = viewModel.prepareVpnConsent()
        if (consent != null) {
            pendingAction = PendingAction.CONNECT
            vpnConsent.launch(consent)
        } else {
            viewModel.connectSelected(acc)
        }
    }

    fun startRetry() {
        val acc = selectedAccount ?: return
        val consent = viewModel.prepareVpnConsent()
        if (consent != null) {
            pendingAction = PendingAction.RETRY
            vpnConsent.launch(consent)
        } else {
            viewModel.retryTunnel(acc)
        }
    }

    val isVerified = state is TunnelState.VerifiedConnected
    val isBlocked = state is TunnelState.FailedBlocked
    val isBusy = state is TunnelState.Connecting || state is TunnelState.Verifying
    val isActive = isVerified || isBusy || isBlocked
    val statusColor = when {
        isVerified -> colors.statusOk
        isBlocked -> colors.statusDanger
        isBusy -> colors.statusReview
        else -> colors.textTertiary
    }
    val statusContainer = when {
        isVerified -> colors.statusOkContainer
        isBlocked -> colors.statusDangerContainer
        isBusy -> colors.statusReviewContainer
        else -> colors.bgWell
    }
    val heroBorder = when {
        isVerified -> colors.statusOk
        isBlocked -> colors.statusDanger
        else -> colors.borderSubtle
    }
    val selectedCountry = selectedAccount?.let { registry.findById(it.regionPresetId)?.countryCode }
    val pills = NetworkStateMapper.exitPills(registry, selectedCountry)
    val allCountries = remember(registry) { registry.allRegions().distinctBy { it.countryCode }.sortedBy { it.countryName } }
    val rttLine = buildString {
        append(if (state is TunnelState.VerifiedConnected) "${state.rttMs} ms" else "— ms")
        append(" · ")
        append(if (state is TunnelState.VerifiedConnected) NetworkStateMapper.transportLabel(state.trace.httpVersion) else "—")
        append(" · Free WARP ID ")
        append(NetworkStateMapper.warpIdLabel(warpDeviceTag))
    }

    LazyColumn(
        Modifier.fillMaxSize().background(colors.bgCanvas)
            .statusBarsPadding().imePadding().padding(top = 8.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Network", style = MuseHubTextStyles.ScreenTitle, color = colors.textPrimary)
                Spacer(Modifier.weight(1f))
                Text("WARP · MASQUE", style = MuseHubTextStyles.Meta, color = colors.textTertiary)
            }
        }

        if (accounts.isNotEmpty()) {
            item {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    accounts.forEach { acc ->
                        val active = acc.id == selectedAccount?.id
                        Box(
                            Modifier.heightIn(min = 48.dp).clickable { selectedId = acc.id },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier.height(32.dp).clip(RoundedCornerShape(999.dp))
                                    .background(if (active) colors.ctaContainer else colors.bgSurface)
                                    .padding(horizontal = 14.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    acc.displayName,
                                    style = MuseHubTextStyles.Control,
                                    color = if (active) colors.ctaOnContainer else colors.textSecondary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.bgSurface)
                    .border(1.dp, heroBorder, RoundedCornerShape(18.dp)).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(statusColor).semantics { contentDescription = NetworkStateMapper.heroStatus(state) })
                    Column(Modifier.weight(1f)) {
                        Text(NetworkStateMapper.heroStatus(state), style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
                        Text(selectedAccount?.displayName ?: "No account selected", style = MuseHubTextStyles.Meta, color = colors.textTertiary, maxLines = 1)
                    }
                    Box(
                        Modifier.clip(RoundedCornerShape(999.dp)).background(statusContainer).padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            when {
                                isVerified -> "Verified"
                                isBlocked -> "Blocked"
                                isBusy -> "Connecting"
                                else -> "Idle"
                            },
                            style = MuseHubTextStyles.Meta,
                            color = statusColor,
                        )
                    }
                }
                Text(
                    rttLine,
                    style = MuseHubTextStyles.Control.copy(fontFeatureSettings = "tnum"),
                    color = colors.textSecondary,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionButton(
                        label = "Connect",
                        bg = colors.ctaContainer,
                        fg = colors.ctaOnContainer,
                        enabled = selectedAccount != null && !isActive,
                        modifier = Modifier.weight(1f),
                        onClick = ::startConnect,
                    )
                    ActionButton(
                        label = "Disconnect",
                        bg = colors.bgWell,
                        fg = colors.statusDanger,
                        enabled = selectedAccount != null && isActive,
                        modifier = Modifier.weight(1f),
                        onClick = { selectedAccount?.let { viewModel.disconnect(it.id) } },
                    )
                }
                if (state is TunnelState.FailedBlocked) {
                    Text(state.reason, style = MuseHubTextStyles.Meta, color = colors.statusDanger)
                    Box(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = ::startRetry),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Retry tunnel", style = MuseHubTextStyles.Control, color = colors.statusOk)
                    }
                }
                pickedConfName?.let { name ->
                    Text("Active .conf: $name", style = MuseHubTextStyles.MonoData, color = colors.textSecondary, maxLines = 1)
                }
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    pills.forEach { pill ->
                        ExitPillButton(
                            pill = pill,
                            onClick = {
                                val country = pill.countryCode
                                if (country != null) {
                                    selectedAccount?.let { viewModel.selectRegion(it, country) }
                                } else {
                                    showRegionSheet = true
                                }
                            },
                        )
                    }
                }
                Text(
                    "Exit verified via cdn-cgi/trace before page loads",
                    style = MuseHubTextStyles.Meta,
                    color = colors.textTertiary,
                )
            }
        }

        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton("Scan nodes", colors.bgWell, colors.textPrimary, true, Modifier.weight(1f)) { viewModel.scanLocalPorts() }
                ActionButton("Reset WARP", colors.bgWell, colors.textPrimary, selectedAccount != null, Modifier.weight(1f)) {
                    selectedAccount?.let(viewModel::resetWarpId)
                }
                ActionButton("Proxy / WG", colors.bgWell, colors.textPrimary, true, Modifier.weight(1f)) { showProxyPanel = !showProxyPanel }
            }
        }

        if (showProxyPanel) {
            item {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.bgSurface)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp)).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("WireGuard .conf file", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary, modifier = Modifier.weight(1f))
                        pickedConfName?.let { Text(it, style = MuseHubTextStyles.MonoData, color = colors.statusOk, maxLines = 1) }
                    }
                    Text("Per-account .conf stays bound through logout/relogin.", style = MuseHubTextStyles.Meta, color = colors.textSecondary)
                    ActionButton("Import .conf file", colors.ctaContainer, colors.ctaOnContainer, selectedAccount != null, Modifier.fillMaxWidth()) {
                        if (selectedAccount != null) confPicker.launch(arrayOf("*/*"))
                    }
                    if (pickedConfName != null) {
                        ActionButton("Remove .conf", colors.bgWell, colors.statusDanger, selectedAccount != null, Modifier.fillMaxWidth()) {
                            selectedAccount?.let(viewModel::removeConf)
                        }
                    }
                    Text(
                        if (showManualWg) "Hide manual paste" else "Paste text instead",
                        style = MuseHubTextStyles.Meta,
                        color = colors.textTertiary,
                        modifier = Modifier.clickable { showManualWg = !showManualWg }.padding(vertical = 8.dp),
                    )
                    if (showManualWg) {
                        MuseOutlinedField(
                            value = wgInput,
                            onValueChange = { wgInput = it },
                            label = "[Interface] ... [Peer] ...",
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = false,
                            maxLines = 4,
                        )
                        ActionButton("Connect pasted config", colors.bgWell, colors.textPrimary, selectedAccount != null, Modifier.fillMaxWidth()) {
                            val acc = selectedAccount ?: return@ActionButton
                            val consent = viewModel.prepareVpnConsent()
                            if (consent != null) {
                                pendingAction = PendingAction.MANUAL
                                vpnConsent.launch(consent)
                            } else {
                                viewModel.connectWireGuard(acc, wgInput, "pasted.conf")
                            }
                        }
                    }
                }
            }
            item {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.bgSurface)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp)).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Proxy relay (SOCKS5 / HTTP / HTTPS)", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
                    MuseOutlinedField(
                        value = proxyInput,
                        onValueChange = { proxyInput = it },
                        label = "URL or host:port:user:pass",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActionButton("Connect & verify", colors.ctaContainer, colors.ctaOnContainer, selectedAccount != null, Modifier.weight(1f)) {
                            selectedAccount?.let { viewModel.connectProxy(it, proxyInput) }
                        }
                        ActionButton("Scan Clash", colors.bgWell, colors.textPrimary, true, Modifier.weight(1f)) { viewModel.scanLocalPorts() }
                    }
                    if (openPorts.isNotEmpty()) {
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            openPorts.forEach { port ->
                                ActionButton("127.0.0.1:$port", colors.statusOkContainer, colors.statusOk, true, Modifier, expand = false) {
                                    proxyInput = "http://127.0.0.1:$port"
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.bgSurface)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp)),
            ) {
                SwitchRow("Fail-closed kill switch", "Block egress until cdn-cgi/trace verifies exit", killSwitch, viewModel::setKillSwitch)
                HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Transport fallback", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
                        Text(NetworkStateMapper.TRANSPORT_FALLBACK_LADDER, style = MuseHubTextStyles.Control, color = colors.textSecondary)
                    }
                }
                HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("WARP+ license key", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
                    Text(
                        warpPlusMasked?.let { "Saved: $it" } ?: "Not set — stored encrypted, never logged",
                        style = MuseHubTextStyles.Meta,
                        color = colors.textSecondary,
                    )
                    MuseSecureField(
                        state = warpPlusState,
                        label = "Key",
                        placeholder = "XXXXXXXX-XXXXXXXX-XXXXXXXX",
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
                    )
                    ActionButton(
                        "Save",
                        colors.ctaContainer,
                        colors.ctaOnContainer,
                        selectedAccount != null && warpPlusState.text.isNotBlank(),
                        Modifier.fillMaxWidth(),
                    ) {
                        selectedAccount?.let {
                            viewModel.saveWarpPlusLicense(it, warpPlusState.text.toString()) {
                                warpPlusState.setTextAndPlaceCursorAtEnd("")
                            }
                        }
                    }
                }
                HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                SwitchRow(
                    "Bootstrap handshake",
                    "Temporary bootstrap for country exit selection",
                    bootstrapHandshake,
                    viewModel::setBootstrapHandshake,
                )
                HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                SwitchRow(
                    "Accept any Muse-supported country",
                    "OFF by default (strict target country check)",
                    allowAny,
                    viewModel::setAllowAnySupported,
                )
                selectedAccount?.let { acc ->
                    HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                    SwitchRow(
                        "Auto-switch on open",
                        "When another profile opens, switch tunnel and fail-close the old one",
                        acc.vpnConflictPolicy == VpnConflictPolicy.AUTO_SWITCH_ON_OPEN,
                    ) { on ->
                        viewModel.setConflictPolicy(
                            acc,
                            if (on) VpnConflictPolicy.AUTO_SWITCH_ON_OPEN else VpnConflictPolicy.ASK_ON_CONFLICT,
                        )
                    }
                }
            }
        }

        item { Text("Routes by account", style = MuseHubTextStyles.SectionHeader, color = colors.textPrimary) }
        item {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.bgSurface)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp)),
            ) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Account", style = MuseHubTextStyles.Meta, color = colors.textTertiary, modifier = Modifier.weight(1.4f))
                    Text("Exit & RTT", style = MuseHubTextStyles.Meta, color = colors.textTertiary, modifier = Modifier.weight(1f))
                    Text("Status", style = MuseHubTextStyles.Meta, color = colors.textTertiary, modifier = Modifier.weight(0.9f), textAlign = TextAlign.End)
                }
                HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                if (accounts.isEmpty()) {
                    Text("Add an account in Hub to configure routes.", style = MuseHubTextStyles.Body, color = colors.textSecondary, modifier = Modifier.padding(16.dp))
                } else {
                    accounts.forEachIndexed { idx, acc ->
                        if (idx > 0) HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                        val st = states[acc.id] ?: TunnelState.Idle
                        val statusColorForRow = when (st) {
                            is TunnelState.VerifiedConnected -> colors.statusOk
                            is TunnelState.FailedBlocked -> colors.statusDanger
                            TunnelState.Connecting, TunnelState.Verifying -> colors.statusReview
                            TunnelState.Idle -> colors.textTertiary
                        }
                        val sharedBadge = sharedGroups[acc.id]?.badge()
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = if (sharedBadge != null) 64.dp else 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1.4f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(acc.displayName, style = MuseHubTextStyles.RowTitle, color = colors.textPrimary, maxLines = 1)
                                if (sharedBadge != null) {
                                    Text(
                                        sharedBadge,
                                        style = MuseHubTextStyles.Meta,
                                        color = colors.textSecondary,
                                        maxLines = 1,
                                        modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(colors.bgWell).padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }
                                if (acc.isolationMode == IsolationMode.DEDICATED_SLOT) {
                                    Text(":slot${acc.assignedSlotIndex ?: 1}", style = MuseHubTextStyles.MonoData, color = colors.textTertiary, maxLines = 1)
                                } else {
                                    Text("Shared pool", style = MuseHubTextStyles.Meta, color = colors.textTertiary, maxLines = 1)
                                }
                            }
                            Text(
                                NetworkStateMapper.exitRtt(st),
                                style = MuseHubTextStyles.Control.copy(fontFeatureSettings = "tnum"),
                                color = colors.textSecondary,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                NetworkStateMapper.routeStatus(st),
                                style = MuseHubTextStyles.Control,
                                color = statusColorForRow,
                                modifier = Modifier.weight(0.9f),
                                textAlign = TextAlign.End,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showRegionSheet && selectedAccount != null) {
        ModalBottomSheet(onDismissRequest = { showRegionSheet = false }, containerColor = colors.bgSurface) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text("Supported exits", style = MuseHubTextStyles.SubTitle, color = colors.textPrimary)
                Text("${allCountries.size} Muse-supported countries · editable registry", style = MuseHubTextStyles.Meta, color = colors.textTertiary)
                allCountries.forEach { region ->
                    val selected = region.countryCode.equals(selectedCountry, ignoreCase = true)
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable {
                            showRegionSheet = false
                            viewModel.selectRegion(selectedAccount, region.countryCode)
                        },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("${region.countryName} · ${region.cityName}", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary, modifier = Modifier.weight(1f), maxLines = 1)
                        Text(
                            NetworkStateMapper.displayLabel(region.countryCode),
                            style = MuseHubTextStyles.MonoData,
                            color = if (selected) colors.statusOk else colors.textSecondary,
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    pendingSharedAction?.let { action ->
        SharedConfigActionSheet(
            title = action.title,
            affectedNames = action.affectedNames,
            actingName = action.actingName,
            onApplyToAll = { viewModel.applyPendingSharedAction(TunnelMutationScope.APPLY_TO_ALL) },
            onCloneSeparate = { viewModel.applyPendingSharedAction(TunnelMutationScope.CLONE_SEPARATE) },
            onCancel = { viewModel.applyPendingSharedAction(TunnelMutationScope.CANCEL) },
        )
    }
}

@Composable
private fun ExitPillButton(pill: ExitPill, onClick: () -> Unit) {
    val colors = MuseHubTheme.colors
    Box(
        Modifier.heightIn(min = 48.dp).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.height(32.dp).clip(RoundedCornerShape(999.dp))
                .background(if (pill.isSelected) colors.ctaContainer else colors.bgWell)
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                pill.label,
                style = MuseHubTextStyles.Control,
                color = if (pill.isSelected) colors.ctaOnContainer else colors.textSecondary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun MuseOutlinedField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier,
    placeholder: String? = null,
    singleLine: Boolean = true,
    maxLines: Int = if (singleLine) 1 else 4,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        singleLine = singleLine,
        maxLines = maxLines,
        keyboardOptions = keyboardOptions,
        colors = museFieldColors(),
        modifier = modifier,
    )
}

@Composable
private fun MuseSecureField(
    state: TextFieldState,
    label: String,
    modifier: Modifier,
    placeholder: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    OutlinedSecureTextField(
        state = state,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        keyboardOptions = keyboardOptions,
        colors = museFieldColors(),
        modifier = modifier,
    )
}

@Composable
private fun museFieldColors(): TextFieldColors {
    val colors = MuseHubTheme.colors
    return OutlinedTextFieldDefaults.colors(
        focusedTextColor = colors.textPrimary,
        unfocusedTextColor = colors.textPrimary,
        disabledTextColor = colors.textTertiary,
        focusedContainerColor = colors.bgWell,
        unfocusedContainerColor = colors.bgWell,
        disabledContainerColor = colors.bgWell,
        cursorColor = colors.textPrimary,
        focusedBorderColor = colors.borderStrong,
        unfocusedBorderColor = colors.borderSubtle,
        disabledBorderColor = colors.borderSubtle,
        focusedLabelColor = colors.textSecondary,
        unfocusedLabelColor = colors.textTertiary,
        focusedPlaceholderColor = colors.textTertiary,
        unfocusedPlaceholderColor = colors.textTertiary,
    )
}

@Composable
private fun ActionButton(
    label: String,
    bg: Color,
    fg: Color,
    enabled: Boolean,
    modifier: Modifier,
    expand: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = MuseHubTheme.colors
    val effectiveBg = if (enabled) bg else colors.bgWell
    val effectiveFg = if (enabled) fg else colors.textTertiary
    Box(
        modifier.heightIn(min = 48.dp).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .then(if (expand) Modifier.fillMaxWidth() else Modifier)
                .height(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(effectiveBg)
                .then(if (enabled) Modifier else Modifier.border(1.dp, colors.borderSubtle, RoundedCornerShape(10.dp)))
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(label, style = MuseHubTextStyles.Control, color = effectiveFg, maxLines = 2, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val colors = MuseHubTheme.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
            Text(subtitle, style = MuseHubTextStyles.Meta, color = colors.textTertiary)
        }
        MuseSwitch(checked = checked, onCheckedChange = onChange)
    }
}
