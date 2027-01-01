package com.bidunnn.musehub.feature.more

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedSecureTextField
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bidunnn.musehub.core.backup.BackupScope
import com.bidunnn.musehub.core.backup.RestoreMode
import com.bidunnn.musehub.core.backup.title
import com.bidunnn.musehub.core.ui.components.MuseChevronRightIcon
import com.bidunnn.musehub.core.ui.components.MuseSwitch
import com.bidunnn.musehub.core.ui.theme.MuseHubTextStyles
import com.bidunnn.musehub.core.ui.theme.MuseHubTheme
import com.bidunnn.musehub.core.ui.theme.ThemeMode
import com.bidunnn.musehub.core.ui.theme.appearanceLabel
import kotlin.math.roundToInt

private enum class BackupOp { EXPORT_APP, EXPORT_PROFILE, IMPORT }

@Composable
fun MoreRoute(
    themeMode: ThemeMode,
    flagSecureEnabled: Boolean,
    hideNotificationPreviews: Boolean,
    biometricLockEnabled: Boolean,
    isolationStatusLabel: String,
    isolationPassed: Boolean?,
    onThemeChange: (ThemeMode) -> Unit,
    onFlagSecureChange: (Boolean) -> Unit,
    onHidePreviewsChange: (Boolean) -> Unit,
    onBiometricLockChange: (Boolean) -> Unit,
    onRunIsolationSelfTest: () -> Unit,
    onOpenVault: () -> Unit,
    onOpenBroadcast: () -> Unit,
    onOpenDownloadsStats: () -> Unit,
    viewModel: MoreViewModel = hiltViewModel(),
) {
    val colors = MuseHubTheme.colors
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val backupProgress by viewModel.backupProgress.collectAsStateWithLifecycle()

    var restoreMode by remember { mutableStateOf(RestoreMode.MERGE) }
    var includeCookies by remember { mutableStateOf(false) }
    var pendingOp by remember { mutableStateOf<Pair<BackupOp, Uri>?>(null) }
    var showProfilePicker by remember { mutableStateOf(false) }
    var exportAccountId by remember { mutableStateOf<String?>(null) }

    val exportAppLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) pendingOp = BackupOp.EXPORT_APP to uri
    }
    val exportProfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) pendingOp = BackupOp.EXPORT_PROFILE to uri
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingOp = BackupOp.IMPORT to uri
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(colors.bgCanvas),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("More", style = MuseHubTextStyles.ScreenTitle, color = colors.textPrimary)
                Spacer(Modifier.weight(1f))
                Text(themeMode.appearanceLabel(), style = MuseHubTextStyles.Meta, color = colors.textTertiary)
            }
        }
        item { Text("Appearance", style = MuseHubTextStyles.SectionHeader, color = colors.textPrimary) }
        item {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colors.bgSurface).border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp)).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(ThemeMode.SYSTEM to "System", ThemeMode.LIGHT to "Light", ThemeMode.DARK to "Dark", ThemeMode.OLED to "OLED").forEach { (mode, label) ->
                    val sel = themeMode == mode
                    Box(Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(10.dp)).background(if (sel) colors.ctaContainer else colors.bgSurface).clickable { onThemeChange(mode) }, contentAlignment = Alignment.Center) {
                        Text(label, style = MuseHubTextStyles.Control, color = if (sel) colors.ctaOnContainer else colors.textSecondary)
                    }
                }
            }
        }
        item { Text("Backup & restore (.mhbak)", style = MuseHubTextStyles.SectionHeader, color = colors.textPrimary) }
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.bgSurface).border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp))) {
                MoreNavRow("Export all accounts (.mhbak)", "AES-256-GCM passphrase", onClick = { exportAppLauncher.launch("musehub_app.mhbak") })
                HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                MoreNavRow("Export single profile", "Pick 1 account to clone or migrate", onClick = { if (accounts.isNotEmpty()) showProfilePicker = true })
                HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                MoreNavRow("Import .mhbak backup", "Mode: ${restoreMode.name.lowercase().replaceFirstChar(Char::uppercase)}", onClick = { importLauncher.launch(arrayOf("*/*")) })
                HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                MoreSwitchRow("Replace on restore (off = Merge)", "Merge safely skips duplicates", restoreMode == RestoreMode.REPLACE) { rep -> restoreMode = if (rep) RestoreMode.REPLACE else RestoreMode.MERGE }
                HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                MoreSwitchRow("Include session cookies", "OFF by default (sensitive)", includeCookies) { includeCookies = it }
            }
        }
        item { Text("Vault, stats & security", style = MuseHubTextStyles.SectionHeader, color = colors.textPrimary) }
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.bgSurface).border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp))) {
                MoreNavRow("Skills, prompts & stock", "Import .md/.txt/.json", onClick = onOpenVault)
                HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                MoreNavRow("Broadcast, handoff & tasks", "Verified recipients only", onClick = onOpenBroadcast)
                HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                MoreNavRow("Downloads & 7-day stats", "On-device only · No ads", onClick = onOpenDownloadsStats)
                HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                MoreSwitchRow("Biometric app lock", "Fingerprint or device PIN", biometricLockEnabled, onBiometricLockChange)
                HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                MoreSwitchRow("Hide notification previews", "Mask host & details on lock screen", hideNotificationPreviews, onHidePreviewsChange)
                HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                MoreSwitchRow("Screen privacy (FLAG_SECURE)", "Block screenshots & recents preview", flagSecureEnabled, onFlagSecureChange)
                HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onRunIsolationSelfTest).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Isolation self-test", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
                        Text("Verify distinct ProfileStore jars", style = MuseHubTextStyles.Meta, color = colors.textTertiary)
                    }
                    val sc = when (isolationPassed) { true -> colors.statusOk; false -> colors.statusDanger; null -> colors.textSecondary }
                    Text(isolationStatusLabel, style = MuseHubTextStyles.Control, color = sc)
                }
            }
        }
    }

    if (showProfilePicker) {
        AlertDialog(
            onDismissRequest = { showProfilePicker = false },
            containerColor = colors.bgSurface,
            title = { Text("Choose profile to export", style = MuseHubTextStyles.SubTitle, color = colors.textPrimary) },
            text = {
                Column {
                    accounts.forEach { acc ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable {
                                exportAccountId = acc.id
                                showProfilePicker = false
                                val safe = acc.displayName.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim(95.toChar()).ifBlank { "profile" }
                                exportProfLauncher.launch("musehub_${safe}.mhbak")
                            },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(acc.displayName, style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showProfilePicker = false }) { Text("Close", color = colors.textSecondary) } },
        )
    }

    pendingOp?.let { (op, uri) ->
        val passphraseState = rememberTextFieldState("")
        AlertDialog(
            onDismissRequest = { pendingOp = null },
            containerColor = colors.bgSurface,
            title = { Text(if (op == BackupOp.IMPORT) "Decrypt .mhbak" else "Encrypt .mhbak", style = MuseHubTextStyles.SubTitle, color = colors.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedSecureTextField(
                        state = passphraseState,
                        label = { Text("Passphrase") },
                        textObfuscationMode = TextObfuscationMode.System,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text("Passphrase is never stored.", style = MuseHubTextStyles.Meta, color = colors.textTertiary)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val pw = passphraseState.text.toString()
                        pendingOp = null
                        when (op) {
                            BackupOp.EXPORT_APP -> viewModel.exportBackup(uri, pw, BackupScope.APP, null, includeCookies)
                            BackupOp.EXPORT_PROFILE -> viewModel.exportBackup(uri, pw, BackupScope.PROFILE, exportAccountId ?: accounts.firstOrNull()?.id, includeCookies)
                            BackupOp.IMPORT -> viewModel.importBackup(uri, pw, restoreMode)
                        }
                    },
                    enabled = passphraseState.text.isNotBlank(),
                ) { Text("Continue", color = colors.textPrimary) }
            },
            dismissButton = { TextButton(onClick = { pendingOp = null }) { Text("Cancel", color = colors.textSecondary) } },
        )
    }

    backupProgress?.let { progress ->
        val fraction = progress.fraction
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(colors.bgSurface)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(progress.title, style = MuseHubTextStyles.SubTitle, color = colors.textPrimary)
                if (fraction != null) {
                    val clamped = fraction.coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { clamped },
                        color = colors.statusOk,
                        trackColor = colors.bgWell,
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                    )
                    Text(
                        text = "${(clamped * 100).roundToInt()}%",
                        style = MuseHubTextStyles.MonoData,
                        color = colors.textTertiary,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.End,
                    )
                } else {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        color = colors.statusOk,
                        strokeWidth = 2.5.dp,
                    )
                }
                Text(progress.phase.label, style = MuseHubTextStyles.Body, color = colors.textSecondary)
            }
        }
    }
}

@Composable
private fun MoreNavRow(title: String, subtitle: String, onClick: () -> Unit) {
    val colors = MuseHubTheme.colors
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
            Text(subtitle, style = MuseHubTextStyles.Meta, color = colors.textTertiary)
        }
        MuseChevronRightIcon(tint = colors.textTertiary)
    }
}

@Composable
private fun MoreSwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val colors = MuseHubTheme.colors
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
            Text(subtitle, style = MuseHubTextStyles.Meta, color = colors.textTertiary)
        }
        Spacer(Modifier.width(8.dp))
        MuseSwitch(checked = checked, onCheckedChange = onChange)
    }
}