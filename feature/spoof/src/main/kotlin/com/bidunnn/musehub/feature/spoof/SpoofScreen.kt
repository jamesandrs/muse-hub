package com.bidunnn.musehub.feature.spoof

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.bidunnn.musehub.core.ui.components.MuseSwitch
import com.bidunnn.musehub.core.ui.theme.MuseHubTextStyles
import com.bidunnn.musehub.core.ui.theme.MuseHubTheme
import com.bidunnn.musehub.core.webviewengine.DevicePresetKind

@Composable
fun SpoofRoute(
    accountId: String,
    onBack: () -> Unit,
    viewModel: SpoofViewModel = hiltViewModel(),
) {
    val colors = MuseHubTheme.colors
    val context = LocalContext.current
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val account = accounts.firstOrNull { it.id == accountId }
    var copied by remember { mutableStateOf(false) }
    val leakCheck by viewModel.leakCheck.collectAsStateWithLifecycle()

    if (account == null) {
        Box(Modifier.fillMaxSize().background(colors.bgCanvas).padding(16.dp), contentAlignment = Alignment.Center) {
            Text("Account not found", style = MuseHubTextStyles.Body, color = colors.textSecondary)
        }
        return
    }

    var regionId by remember(account.id) { mutableStateOf(account.regionPresetId) }
    val region = viewModel.regionById(regionId)
    var cfg by remember(account.id) { mutableStateOf(viewModel.decodeConfig(account, region)) }
    val quickRegions = remember { viewModel.regions.filter { it.id in setOf("sg-sin", "us-nyc", "jp-tyo", "gb-lon", "de-fra", "au-syd", "kr-sel", "tw-tpe", "ca-tor") } }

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
                Column(Modifier.weight(1f)) {
                    Text("Spoof & identity", style = MuseHubTextStyles.SubTitle, color = colors.textPrimary)
                    Text("${account.displayName} · ${region.cityName}, ${region.countryCode}", style = MuseHubTextStyles.Meta, color = colors.textTertiary)
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(colors.bgSurface).border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Region preset (${viewModel.regions.size} Muse-supported)", style = MuseHubTextStyles.Meta, color = colors.textTertiary)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    quickRegions.forEach { r ->
                        val active = r.id == regionId
                        Box(Modifier.heightIn(min = 48.dp).clickable { regionId = r.id; copied = false }, contentAlignment = Alignment.Center) {
                            Box(Modifier.height(30.dp).clip(RoundedCornerShape(8.dp)).background(if (active) colors.ctaContainer else colors.bgWell).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                                Text("${r.countryCode} · ${r.cityName}", style = MuseHubTextStyles.Control, color = if (active) colors.ctaOnContainer else colors.textSecondary)
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(DevicePresetKind.ANDROID_FLAGSHIP to "Android 15", DevicePresetKind.DESKTOP_CHROME to "Desktop Chrome").forEach { (preset, label) ->
                        val active = cfg.devicePreset == preset
                        Box(Modifier.heightIn(min = 48.dp).clickable { cfg = viewModel.switchPreset(region, preset) }, contentAlignment = Alignment.Center) {
                            Box(Modifier.height(30.dp).clip(RoundedCornerShape(8.dp)).background(if (active) colors.statusOkContainer else colors.bgWell).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                                Text(label, style = MuseHubTextStyles.Control, color = if (active) colors.statusOk else colors.textSecondary)
                            }
                        }
                    }
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.bgSurface).border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp))) {
                SpoofToggle("Enable identity spoofing", "Document-start JS overrides", cfg.enabled) { cfg = cfg.copy(enabled = it) }
                HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                SpoofToggle("Timezone (IANA)", region.ianaTimezone, cfg.spoofTimezone, mono = true) { cfg = cfg.copy(spoofTimezone = it) }
                HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                SpoofToggle("Language / Locale", region.languages.joinToString(", "), cfg.spoofLanguage) { cfg = cfg.copy(spoofLanguage = it) }
                HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                SpoofToggle("Mock GPS coords", "${region.latitude}, ${region.longitude} (jittered)", cfg.spoofGeolocation, mono = true) { cfg = cfg.copy(spoofGeolocation = it) }
                HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                SpoofToggle("WebRTC leak shield", "Relay only (protects real IP)", cfg.webRtcRelayOnly) { cfg = cfg.copy(webRtcRelayOnly = it) }
                HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                SpoofToggle("Canvas / Audio noise", "Off by default (avoids tampering flags)", cfg.canvasNoiseEnabled) { cfg = cfg.copy(canvasNoiseEnabled = it) }
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(14.dp)).background(colors.bgSurface).border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp)).clickable {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("tz_prompt", viewModel.tzPrompt(region)))
                    copied = true
                }.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Copy Muse timezone sync prompt", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
                    Text(viewModel.tzPrompt(region), style = MuseHubTextStyles.MonoData, color = colors.textTertiary, maxLines = 1)
                }
                Text(if (copied) "Copied" else "Copy", style = MuseHubTextStyles.Control, color = colors.statusOk)
            }
        }
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(colors.bgSurface).border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Live leak check", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary, modifier = Modifier.weight(1f))
                    Text(
                        text = if (leakCheck.testing) "Testing..." else "Run check",
                        style = MuseHubTextStyles.Control,
                        color = colors.statusOk,
                        modifier = Modifier.clickable(enabled = !leakCheck.testing) { viewModel.runLeakCheck(account.id) }.padding(6.dp),
                    )
                }
                leakCheck.trace?.let { tr ->
                    val match = tr.countryCode == region.countryCode
                    Text("Detected: ${tr.countryCode} (${tr.colo}) · ${leakCheck.rttMs ?: 0} ms · WARP=${if (tr.warpOn) "on" else "off"}", style = MuseHubTextStyles.MonoData, color = if (match) colors.statusOk else colors.statusDanger)
                    Text("Expected: ${region.countryCode} · TZ ${region.ianaTimezone} · WebRTC ${if (cfg.webRtcRelayOnly) "relay-only" else "default"}", style = MuseHubTextStyles.Meta, color = colors.textSecondary)
                }
                leakCheck.error?.let { err ->
                    Text(err, style = MuseHubTextStyles.Meta, color = colors.statusDanger)
                }
            }
        }
        item {
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colors.bgWell).padding(14.dp)) {
                Text(
                    text = "Honest limit: stock Android System WebView cannot rewrite HTTP Sec-CH-UA-* request headers or conceal GPU-level Canvas/WebGL reads.",
                    style = MuseHubTextStyles.Meta,
                    color = colors.textSecondary,
                )
            }
        }
        item {
            Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).background(colors.ctaContainer).clickable { viewModel.saveAndReload(account, regionId, cfg, onBack) }, contentAlignment = Alignment.Center) {
                Text("Save & reload ${account.displayName}", style = MuseHubTextStyles.Control, color = colors.ctaOnContainer)
            }
        }
    }
}

@Composable
private fun SpoofToggle(title: String, subtitle: String, checked: Boolean, mono: Boolean = false, onChange: (Boolean) -> Unit) {
    val colors = MuseHubTheme.colors
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
            Text(subtitle, style = if (mono) MuseHubTextStyles.MonoData else MuseHubTextStyles.Meta, color = colors.textTertiary, maxLines = 1)
        }
        MuseSwitch(checked = checked, onCheckedChange = onChange)
    }
}
