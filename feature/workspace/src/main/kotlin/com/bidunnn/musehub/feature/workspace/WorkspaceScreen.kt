package com.bidunnn.musehub.feature.workspace

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.webkit.ValueCallback
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bidunnn.musehub.core.database.AccountEntity
import com.bidunnn.musehub.core.database.DownloadRecordEntity
import com.bidunnn.musehub.core.database.AutoApproveLevel
import com.bidunnn.musehub.core.database.IsolationMode
import com.bidunnn.musehub.core.ui.components.MuseLockIcon
import com.bidunnn.musehub.core.ui.components.MuseSwitch
import com.bidunnn.musehub.core.ui.components.QuotaRingAvatar
import com.bidunnn.musehub.core.ui.theme.MuseHubTextStyles
import com.bidunnn.musehub.core.ui.theme.MuseHubTheme
import com.bidunnn.musehub.core.networkvpn.TunnelState
import com.bidunnn.musehub.core.webviewengine.IsolationModeGuard

private val WorkspacePalette = listOf(
    Color(0xFF3E5C52), Color(0xFF2E547A), Color(0xFF6B5344),
    Color(0xFF534868), Color(0xFF4F5D6B), Color(0xFF6B5B3E),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceRoute(
    accountId: String,
    onBackHome: () -> Unit,
    onSwitchAccount: (String) -> Unit,
    onOpenSpoof: (String) -> Unit,
    onOpenNetwork: () -> Unit,
    viewModel: WorkspaceViewModel = hiltViewModel(),
) {
    val colors = MuseHubTheme.colors
    val context = LocalContext.current
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val quickPrompts by viewModel.quickPrompts.collectAsStateWithLifecycle()
    val warmIds by viewModel.warmIds.collectAsStateWithLifecycle()
    val tunnelStates by viewModel.tunnelStates.collectAsStateWithLifecycle()
    val progressMap by viewModel.loadingProgress.collectAsStateWithLifecycle()
    val errorMap by viewModel.pageErrors.collectAsStateWithLifecycle()
    val progress = progressMap[accountId] ?: 100
    val pageError = errorMap[accountId]
    val tunnelState = tunnelStates[accountId]
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val externalPrompt by viewModel.externalPrompt.collectAsStateWithLifecycle()

    val account = accounts.firstOrNull { it.id == accountId }
    var showQuickSheet by remember { mutableStateOf(false) }
    var showDownloadsSheet by remember { mutableStateOf(false) }
    var showImportSession by remember { mutableStateOf(false) }
    var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val cb = pendingFileCallback
        pendingFileCallback = null
        if (cb == null) return@rememberLauncherForActivityResult
        if (result.resultCode != Activity.RESULT_OK || result.data == null) {
            cb.onReceiveValue(null)
            return@rememberLauncherForActivityResult
        }
        val data = result.data!!
        val clip = data.clipData
        val uris = if (clip != null) {
            Array(clip.itemCount) { i -> clip.getItemAt(i).uri }
        } else {
            data.data?.let { arrayOf(it) }
        }
        cb.onReceiveValue(uris)
    }

    DisposableEffect(accountId) {
        viewModel.setFileChooserHandler { cb, params ->
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = cb
            val intent = params.createIntent().apply {
                if (params.mode == android.webkit.WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE) {
                    putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                }
            }
            runCatching { filePicker.launch(intent) }.onFailure {
                pendingFileCallback = null
                cb.onReceiveValue(null)
            }.isSuccess
        }
        onDispose {
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = null
            viewModel.setFileChooserHandler(null)
            viewModel.park(accountId)
        }
    }

    BackHandler {
        viewModel.park(accountId)
        onBackHome()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bgCanvas)
            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars)),
    ) {
        // Slim honest 52dp top bar (DESIGN.md §6.2 — zero floating edge pill)
        Row(
            modifier = Modifier.fillMaxWidth().height(52.dp).background(colors.bgSurface).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(48.dp).clip(CircleShape).clickable {
                    viewModel.park(accountId)
                    onBackHome()
                },
                contentAlignment = Alignment.Center,
            ) {
                Text("<-", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
            }
            Row(
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).clickable { showQuickSheet = true }.padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (account != null) {
                    QuotaRingAvatar(
                        displayName = account.displayName,
                        quotaPercent = account.quotaWeeklyPercent,
                        isSleeping = account.isSleeping,
                        avatarTint = WorkspacePalette[Math.floorMod(account.sortOrder, WorkspacePalette.size)],
                        size = 30.dp,
                    )
                    Column(Modifier.weight(1f)) {
                        Text("${account.displayName} v", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary, maxLines = 1)
                        val modeLabel = if (account.isolationMode == IsolationMode.DEDICATED_SLOT) "Slot" else "Shared"
                        Text("${account.regionPresetId.uppercase()} · $modeLabel · ${account.autoApproveLevel.name}", style = MuseHubTextStyles.Meta, color = colors.textTertiary, maxLines = 1)
                    }
                } else {
                    Text(if (accountId == "split") "Split view" else "Workspace", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
                }
            }
            if (account != null) {
                Box(
                    modifier = Modifier.heightIn(min = 48.dp).clickable { viewModel.reload(accountId) }.padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Reload", style = MuseHubTextStyles.Control, color = colors.textSecondary)
                }
            }
            Box(
                modifier = Modifier.heightIn(min = 48.dp).clickable { showDownloadsSheet = true }.padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("Files", style = MuseHubTextStyles.Control, color = colors.textSecondary)
            }
        }
        HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
        if (progress in 1..99) {
            Box(Modifier.fillMaxWidth().height(2.dp).background(colors.bgWell)) {
                Box(Modifier.fillMaxWidth(progress / 100f).height(2.dp).background(colors.statusOk))
            }
        }
        pageError?.let { err ->
            Row(
                Modifier.fillMaxWidth().background(colors.statusDangerContainer).padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Load issue: $err", style = MuseHubTextStyles.Meta, color = colors.statusDanger, modifier = Modifier.weight(1f), maxLines = 2)
                Text("Reload", style = MuseHubTextStyles.Control, color = colors.textPrimary, modifier = Modifier.clickable { viewModel.reload(accountId) }.padding(4.dp))
                Text("Home", style = MuseHubTextStyles.Control, color = colors.statusOk, modifier = Modifier.clickable { viewModel.goHome(accountId) }.padding(4.dp))
            }
        }
        if (quickPrompts.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().background(colors.bgSurface).horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                quickPrompts.take(8).forEach { sp ->
                    Box(Modifier.clip(RoundedCornerShape(8.dp)).background(colors.bgWell).clickable {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("prompt", sp.body))
                    }.padding(horizontal = 10.dp, vertical = 6.dp)) {
                        Text(sp.slashCommand ?: sp.title, style = MuseHubTextStyles.MonoData, color = colors.textSecondary, maxLines = 1)
                    }
                }
            }
        }

        notice?.let { n ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (n.isError) colors.statusDangerContainer else colors.statusOkContainer)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(n.text, style = MuseHubTextStyles.Meta, color = if (n.isError) colors.statusDanger else colors.statusOk, modifier = Modifier.weight(1f))
                Text("Dismiss", style = MuseHubTextStyles.Control, color = colors.textPrimary, modifier = Modifier.clickable(onClick = viewModel::dismissNotice).padding(horizontal = 6.dp, vertical = 4.dp))
            }
        }

        when {
            tunnelState is TunnelState.FailedBlocked -> FailClosedShield(
                state = tunnelState,
                onOpenNetwork = onOpenNetwork,
                onSleepProfile = { viewModel.sleep(accountId); onBackHome() },
            )
            accountId == "split" -> SplitMonitorContent(
                accounts = accounts,
                tunnelStates = tunnelStates,
                viewModel = viewModel,
                onMaximize = onSwitchAccount,
                onOpenNetwork = onOpenNetwork,
            )
            account == null -> WorkspaceMessageCard(
                title = "Account not found",
                body = "Return to Hub and select or create a profile.",
            )
            !IsolationModeGuard.canOpenInSharedPool(account.isolationMode) -> WorkspaceMessageCard(
                title = "Dedicated slot pending M3",
                body = IsolationModeGuard.blockedMessage(account.displayName),
            )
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
                    )
                }
            }
        }
    }


    if (showImportSession && account != null) {
        var jsonInput by remember { mutableStateOf("") }
        val jsonPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                showImportSession = false
                viewModel.importSessionFromUri(account, uri)
            }
        }
        AlertDialog(
            onDismissRequest = { showImportSession = false },
            containerColor = colors.bgSurface,
            title = { Text("Import session (JSON)", style = MuseHubTextStyles.SubTitle, color = colors.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Paste Cookie-Editor JSON array, {cookies:[...]}, or {hatch_sess:...}. Stored strictly inside ${account.displayName} ProfileStore.",
                        style = MuseHubTextStyles.Meta,
                        color = colors.textTertiary,
                    )
                    OutlinedTextField(
                        value = jsonInput,
                        onValueChange = { jsonInput = it },
                        label = { Text("Cookie JSON") },
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(onClick = { jsonPicker.launch(arrayOf("application/json", "text/*", "*/*")) }) {
                        Text("Pick .json file instead", color = colors.statusOk)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showImportSession = false; viewModel.importSessionJson(account, jsonInput) },
                    enabled = jsonInput.isNotBlank(),
                ) { Text("Import & reload", color = colors.textPrimary) }
            },
            dismissButton = { TextButton(onClick = { showImportSession = false }) { Text("Cancel", color = colors.textSecondary) } },
        )
    }

    if (showQuickSheet && account != null) {
        ModalBottomSheet(
            onDismissRequest = { showQuickSheet = false },
            containerColor = colors.bgSurface,
        ) {
            QuickAccountSheetContent(
                current = account,
                accounts = accounts,
                warmIds = warmIds,
                onSwitch = { nextId ->
                    showQuickSheet = false
                    if (nextId != account.id) {
                        viewModel.park(account.id)
                        onSwitchAccount(nextId)
                    }
                },
                onSleepAndClose = {
                    showQuickSheet = false
                    viewModel.sleep(account.id)
                    onBackHome()
                },
                onKeepWarmHome = {
                    showQuickSheet = false
                    viewModel.park(account.id)
                    onBackHome()
                },
                onOpenSpoof = { showQuickSheet = false; onOpenSpoof(account.id) },
                onOpenNetwork = { showQuickSheet = false; onOpenNetwork() },
                onReload = { showQuickSheet = false; viewModel.reload(account.id) },
                onGoHome = { showQuickSheet = false; viewModel.goHome(account.id) },
                onImportSession = { showQuickSheet = false; showImportSession = true },
                onLevelChange = { lvl -> viewModel.setAutoApproveLevel(account, lvl) },
                onWatchChange = { w -> viewModel.setWatched(account, w) },
            )
        }
    }

    if (showDownloadsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showDownloadsSheet = false },
            containerColor = colors.bgSurface,
        ) {
            DownloadsSheetContent(
                downloads = downloads,
                onOpen = { rec ->
                    val open = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(Uri.parse(rec.safUri), rec.mimeType)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    try { context.startActivity(open) } catch (_: Exception) {}
                },
            )
        }
    }

    externalPrompt?.let { prompt ->
        AlertDialog(
            onDismissRequest = viewModel::dismissExternalPrompt,
            containerColor = colors.bgSurface,
            title = {
                Text(
                    text = if (prompt.isGoogleSso) "Open sign-in in browser" else "Open external link",
                    style = MuseHubTextStyles.SubTitle,
                    color = colors.textPrimary,
                )
            },
            text = {
                Text(
                    text = if (prompt.isGoogleSso) {
                        "Google blocks embedded WebView sign-in (disallowed_useragent). Open this link in Custom Tabs or use email login inside Muse."
                    } else prompt.url,
                    style = MuseHubTextStyles.Body,
                    color = colors.textSecondary,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.dismissExternalPrompt()
                    try { CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(prompt.url)) } catch (_: Exception) {}
                }) { Text("Open in browser", color = colors.textPrimary) }
            },
            dismissButton = { TextButton(onClick = viewModel::dismissExternalPrompt) { Text("Cancel", color = colors.textSecondary) } },
        )
    }
}

@Composable
private fun WorkspaceMessageCard(title: String, body: String) {
    val colors = MuseHubTheme.colors
    Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(colors.bgSurface)
                .border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(title, style = MuseHubTextStyles.SubTitle, color = colors.textPrimary)
            Text(body, style = MuseHubTextStyles.Body, color = colors.textSecondary)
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
) {
    val colors = MuseHubTheme.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Warm accounts (no reload)", style = MuseHubTextStyles.SectionHeader, color = colors.textPrimary)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            accounts.forEach { acc ->
                val isCurrent = acc.id == current.id
                val isWarm = acc.id in warmIds
                Column(
                    modifier = Modifier.clickable { onSwitch(acc.id) }.padding(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    QuotaRingAvatar(
                        displayName = acc.displayName,
                        quotaPercent = acc.quotaWeeklyPercent,
                        isSleeping = acc.isSleeping && !isWarm,
                        avatarTint = WorkspacePalette[Math.floorMod(acc.sortOrder, WorkspacePalette.size)],
                        size = 42.dp,
                    )
                    Text(acc.displayName.take(8), style = if (isCurrent) MuseHubTextStyles.Control else MuseHubTextStyles.Meta, color = if (isCurrent) colors.textPrimary else colors.textSecondary)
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
                Box(Modifier.weight(1f).height(34.dp).clip(RoundedCornerShape(8.dp)).background(if (sel) colors.ctaContainer else colors.bgWell).clickable { onLevelChange(lvl) }, contentAlignment = Alignment.Center) {
                    Text(lbl, style = MuseHubTextStyles.Control, color = if (sel) colors.ctaOnContainer else colors.textSecondary)
                }
            }
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Watch in background", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
                Text("Monitor unopened approval cards", style = MuseHubTextStyles.Meta, color = colors.textTertiary)
            }
            MuseSwitch(checked = current.isWatched, onCheckedChange = onWatchChange)
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onReload), verticalAlignment = Alignment.CenterVertically) {
            Text("Reload page", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onGoHome), verticalAlignment = Alignment.CenterVertically) {
            Text("Go to muse.ai home", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onImportSession), verticalAlignment = Alignment.CenterVertically) {
            Text("Import session (JSON)", style = MuseHubTextStyles.RowTitle, color = colors.statusOk)
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onOpenSpoof), verticalAlignment = Alignment.CenterVertically) {
            Text("Region & device spoof", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onOpenNetwork), verticalAlignment = Alignment.CenterVertically) {
            Text("Network & proxy / WireGuard", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onKeepWarmHome), verticalAlignment = Alignment.CenterVertically) {
            Text("Return to Hub (keep warm)", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onSleepAndClose), verticalAlignment = Alignment.CenterVertically) {
            Text("Sleep & keep login (free RAM)", style = MuseHubTextStyles.RowTitle, color = colors.statusDanger)
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun DownloadsSheetContent(
    downloads: List<DownloadRecordEntity>,
    onOpen: (DownloadRecordEntity) -> Unit,
) {
    val colors = MuseHubTheme.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Downloads (Muse Hub)", style = MuseHubTextStyles.SubTitle, color = colors.textPrimary)
        if (downloads.isEmpty()) {
            Text("No downloads saved yet.", style = MuseHubTextStyles.Body, color = colors.textSecondary)
        } else {
            downloads.take(10).forEach { rec ->
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { onOpen(rec) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(rec.filename, style = MuseHubTextStyles.MonoData, color = colors.textPrimary, maxLines = 1)
                        Text("${rec.bytesLoaded / 1024} KB · ${rec.sourceKind.name}", style = MuseHubTextStyles.Meta, color = colors.textTertiary)
                    }
                    Text("Open", style = MuseHubTextStyles.Control, color = colors.statusOk)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
