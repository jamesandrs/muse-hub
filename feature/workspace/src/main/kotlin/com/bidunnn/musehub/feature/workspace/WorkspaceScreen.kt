package com.bidunnn.musehub.feature.workspace

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bidunnn.musehub.core.database.AccountEntity
import com.bidunnn.musehub.core.database.AutoApproveLevel
import com.bidunnn.musehub.core.database.DownloadRecordEntity
import com.bidunnn.musehub.core.database.IsolationMode
import com.bidunnn.musehub.core.networkvpn.TunnelState
import com.bidunnn.musehub.core.ui.components.MuseChevronDownIcon
import com.bidunnn.musehub.core.ui.components.MuseLockIcon
import com.bidunnn.musehub.core.ui.components.MuseSwitch
import com.bidunnn.musehub.core.ui.components.QuotaRingAvatar
import com.bidunnn.musehub.core.ui.theme.MuseHubTextStyles
import com.bidunnn.musehub.core.ui.theme.MuseHubTheme
import com.bidunnn.musehub.core.webviewengine.IsolationModeGuard
import com.bidunnn.musehub.core.webviewengine.WebDiagEnvSnapshot
import com.bidunnn.musehub.core.webviewengine.WebDiagEvent
import com.bidunnn.musehub.core.webviewengine.WebDiagEvents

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
    val isDark = colors.isDark
    val context = LocalContext.current
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val accountsLoaded by viewModel.accountsLoaded.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val quickPrompts by viewModel.quickPrompts.collectAsStateWithLifecycle()
    val warmIds by viewModel.warmIds.collectAsStateWithLifecycle()
    val tunnelStates by viewModel.tunnelStates.collectAsStateWithLifecycle()
    val progressMap by viewModel.loadingProgress.collectAsStateWithLifecycle()
    val errorMap by viewModel.pageErrors.collectAsStateWithLifecycle()
    val currentUrlMap by viewModel.currentUrls.collectAsStateWithLifecycle()
    val externalPrompt by viewModel.externalPrompt.collectAsStateWithLifecycle()
    val viewEpoch by viewModel.viewEpoch.collectAsStateWithLifecycle()

    val account = accounts.firstOrNull { it.id == accountId }
    val tunnelState = workspaceTunnelState(accountId, tunnelStates)
    val progress = progressMap[accountId] ?: 100
    val pageError = errorMap[accountId]
    val currentHost = currentUrlMap[accountId]?.removePrefix("https://")?.substringBefore("/").orEmpty()

    var quickSheetUi by remember { mutableStateOf(QuickSheetUiState()) }
    var showDownloadsSheet by remember { mutableStateOf(false) }
    var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    val quickSheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = if (QuickAccountSheetPolicy.modalConfig.skipPartiallyExpanded) {
            setOf(SheetValue.Hidden, SheetValue.Expanded)
        } else {
            setOf(SheetValue.Hidden, SheetValue.PartiallyExpanded, SheetValue.Expanded)
        },
    )
    val diagSheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    var appliedDark by remember(accountId) { mutableStateOf(isDark) }
    LaunchedEffect(accountId, isDark) {
        if (appliedDark != isDark) {
            appliedDark = isDark
            viewModel.onThemeChanged()
        }
    }

    fun handleQuickSheetIntent(intent: QuickSheetIntent) {
        val reduction = QuickAccountSheetPolicy.reduce(quickSheetUi, intent)
        quickSheetUi = reduction.state
        when (val effect = reduction.effect) {
            null -> Unit
            QuickSheetEffect.OpenImportSession, QuickSheetEffect.OpenDiagnostics -> Unit
            is QuickSheetEffect.SwitchAccount -> {
                val current = account ?: return
                if (effect.accountId != current.id) {
                    viewModel.park(current.id)
                    onSwitchAccount(effect.accountId)
                }
            }
            QuickSheetEffect.ReloadPage -> account?.let { viewModel.reload(it.id) }
            QuickSheetEffect.GoHome -> account?.let { viewModel.goHome(it.id) }
            QuickSheetEffect.ResyncAvatar -> account?.let { viewModel.resyncAvatar(it.id) }
            QuickSheetEffect.OpenSpoof -> account?.let { onOpenSpoof(it.id) }
            QuickSheetEffect.OpenNetwork -> onOpenNetwork()
            QuickSheetEffect.KeepWarmHome -> account?.let { viewModel.park(it.id); onBackHome() }
            QuickSheetEffect.SleepAndClose -> account?.let { viewModel.sleep(it.id); onBackHome() }
            is QuickSheetEffect.SetAutoApprove -> account?.let { viewModel.setAutoApproveLevel(it, effect.level) }
            is QuickSheetEffect.SetWatched -> account?.let { viewModel.setWatched(it, effect.watched) }
        }
    }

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
        val uris = if (clip != null) Array(clip.itemCount) { i -> clip.getItemAt(i).uri } else data.data?.let { arrayOf(it) }
        cb.onReceiveValue(uris)
    }

    DisposableEffect(accountId) {
        viewModel.setFileChooserHandler { cb, params ->
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = cb
            val intent = params.createIntent().apply {
                if (params.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE) putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            }
            runCatching { filePicker.launch(intent) }.onFailure { pendingFileCallback = null; cb.onReceiveValue(null) }.isSuccess
        }
        onDispose {
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = null
            viewModel.setFileChooserHandler(null)
            viewModel.park(accountId)
        }
    }

    BackHandler { viewModel.park(accountId); onBackHome() }

    Column(
        modifier = Modifier.fillMaxSize().background(colors.bgCanvas).windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars)),
    ) {
        Row(Modifier.fillMaxWidth().height(52.dp).background(colors.bgSurface).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(CircleShape).clickable { viewModel.park(accountId); onBackHome() }, contentAlignment = Alignment.Center) {
                Text("<-", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
            }
            Row(Modifier.weight(1f).heightIn(min = 48.dp).clickable { handleQuickSheetIntent(QuickSheetIntent.OpenSheet) }.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (account != null) {
                    QuotaRingAvatar(account.displayName, account.quotaWeeklyPercent, account.isSleeping, WorkspacePalette[Math.floorMod(account.sortOrder, WorkspacePalette.size)], size = 30.dp, avatarUri = account.avatarUri, avatarLocalPath = account.avatarLocalPath, avatarCacheKey = account.avatarFetchedAtMs?.toString())
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(account.displayName, style = MuseHubTextStyles.RowTitle, color = colors.textPrimary, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                            MuseChevronDownIcon(tint = colors.textSecondary, size = 14.dp)
                        }
                        val modeLabel = if (account.isolationMode == IsolationMode.DEDICATED_SLOT) "Slot" else "Shared"
                        val sub = if (currentHost.isNotBlank()) "$currentHost · ${account.regionPresetId.uppercase()}" else "${account.regionPresetId.uppercase()} · $modeLabel · ${account.autoApproveLevel.name}"
                        Text(sub, style = MuseHubTextStyles.Meta, color = colors.textTertiary, maxLines = 1)
                    }
                } else {
                    Text(if (accountId == "split") "Split view" else "Workspace", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
                }
            }
            if (account != null) {
                Box(Modifier.heightIn(min = 48.dp).clickable { viewModel.reload(accountId) }.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                    Text("Reload", style = MuseHubTextStyles.Control, color = colors.textSecondary)
                }
            }
            Box(Modifier.heightIn(min = 48.dp).clickable { showDownloadsSheet = true }.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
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
            Row(Modifier.fillMaxWidth().background(colors.statusDangerContainer).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(err, style = MuseHubTextStyles.Meta, color = colors.statusDanger, modifier = Modifier.weight(1f), maxLines = 2)
                Text("Reload", style = MuseHubTextStyles.Control, color = colors.textPrimary, modifier = Modifier.clickable { viewModel.reload(accountId) }.padding(4.dp))
                Text("Home", style = MuseHubTextStyles.Control, color = colors.statusOk, modifier = Modifier.clickable { viewModel.goHome(accountId) }.padding(4.dp))
            }
        }
        if (quickPrompts.isNotEmpty() && account != null) {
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

        when {
            tunnelState != null && tunnelState.blocksWebViewEgress -> FailClosedShield(
                state = tunnelState,
                onRetryTunnel = { account?.let(viewModel::retryTunnel) },
                onOpenNetwork = onOpenNetwork,
                onSleepProfile = { viewModel.sleep(accountId); onBackHome() },
            )
            !accountsLoaded -> WorkspaceMessageCard("Loading profile", "Restoring account state.")
            accountId == "split" -> SplitMonitorContent(
                accounts = accounts,
                tunnelStates = tunnelStates,
                viewModel = viewModel,
                onMaximize = onSwitchAccount,
                onOpenNetwork = onOpenNetwork,
            )
            account == null -> WorkspaceMessageCard("Account not found", "Return to Hub and select or create a profile.")
            !IsolationModeGuard.canOpenInSharedPool(account.isolationMode) -> WorkspaceMessageCard("Dedicated slot pending M3", IsolationModeGuard.blockedMessage(account.displayName))
            else -> {
                val canvasInt = colors.bgCanvas.toArgb()
                key(account.id, viewEpoch) {
                    AndroidView(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        factory = { ctx ->
                            val wv = viewModel.acquireWebView(account, ctx, canvasInt, isDark) ?: error("Shared pool unavailable")
                            (wv.parent as? ViewGroup)?.removeView(wv)
                            wv.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                            wv.onResume()
                            wv.resumeTimers()
                            wv
                        },
                        update = { wv -> wv.onResume(); wv.resumeTimers(); viewModel.setDarkMode(accountId, isDark) },
                    )
                }
            }
        }
    }

    if (quickSheetUi.importDialogVisible && account != null) {
        var jsonInput by remember { mutableStateOf("") }
        val jsonPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) { handleQuickSheetIntent(QuickSheetIntent.DismissImportSession); viewModel.importSessionFromUri(account, uri) }
        }
        AlertDialog(
            onDismissRequest = { handleQuickSheetIntent(QuickSheetIntent.DismissImportSession) },
            containerColor = colors.bgSurface,
            title = { Text("Import session", style = MuseHubTextStyles.SubTitle, color = colors.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Paste session=ses_…, {\"session\":\"ses_…\"}, Cookie-Editor JSON, or {hatch_sess:...}. Stored strictly in ${account.displayName}.", style = MuseHubTextStyles.Meta, color = colors.textTertiary)
                    OutlinedTextField(jsonInput, { jsonInput = it }, label = { Text("Session or cookie JSON") }, maxLines = 6, modifier = Modifier.fillMaxWidth())
                    TextButton(onClick = { jsonPicker.launch(arrayOf("application/json", "text/*", "*/*")) }) { Text("Pick .json file instead", color = colors.statusOk) }
                }
            },
            confirmButton = { TextButton(onClick = { handleQuickSheetIntent(QuickSheetIntent.DismissImportSession); viewModel.importSessionJson(account, jsonInput) }, enabled = jsonInput.isNotBlank()) { Text("Import & reload", color = colors.textPrimary) } },
            dismissButton = { TextButton(onClick = { handleQuickSheetIntent(QuickSheetIntent.DismissImportSession) }) { Text("Cancel", color = colors.textSecondary) } },
        )
    }

    if (quickSheetUi.sheetVisible && account != null) {
        ModalBottomSheet(
            onDismissRequest = { handleQuickSheetIntent(QuickSheetIntent.DismissSheet) },
            containerColor = colors.bgSurface,
            sheetState = quickSheetState,
            sheetGesturesEnabled = QuickAccountSheetPolicy.modalConfig.sheetGesturesEnabled,
        ) {
            QuickAccountSheetContent(
                current = account,
                accounts = accounts,
                warmIds = warmIds,
                onSwitch = { nextId -> handleQuickSheetIntent(QuickSheetIntent.SwitchAccount(nextId)) },
                onSleepAndClose = { handleQuickSheetIntent(QuickSheetIntent.SleepAndClose) },
                onKeepWarmHome = { handleQuickSheetIntent(QuickSheetIntent.KeepWarmHome) },
                onOpenSpoof = { handleQuickSheetIntent(QuickSheetIntent.OpenSpoof) },
                onOpenNetwork = { handleQuickSheetIntent(QuickSheetIntent.OpenNetwork) },
                onReload = { handleQuickSheetIntent(QuickSheetIntent.ReloadPage) },
                onGoHome = { handleQuickSheetIntent(QuickSheetIntent.GoHome) },
                onImportSession = { handleQuickSheetIntent(QuickSheetIntent.ImportSession) },
                onLevelChange = { lvl -> handleQuickSheetIntent(QuickSheetIntent.SetAutoApprove(lvl)) },
                onWatchChange = { w -> handleQuickSheetIntent(QuickSheetIntent.SetWatched(w)) },
                onResyncAvatar = { handleQuickSheetIntent(QuickSheetIntent.ResyncAvatar) },
                onDiagnostics = { handleQuickSheetIntent(QuickSheetIntent.OpenDiagnostics) },
            )
        }
    }

    if (quickSheetUi.diagnosticsVisible && account != null) {
        val diagEvents by viewModel.diagnostics.collectAsStateWithLifecycle()
        ModalBottomSheet(
            onDismissRequest = { handleQuickSheetIntent(QuickSheetIntent.DismissDiagnostics) },
            containerColor = colors.bgSurface,
            shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
            sheetState = diagSheetState,
            sheetGesturesEnabled = false,
        ) {
            WebDiagSheetContent(
                accountName = account.displayName,
                events = WebDiagEvents.forAccount(account.id, diagEvents),
                env = viewModel.diagnosticEnv(account),
                onCopy = { copyDiagLog(context, viewModel.diagnosticReport(account)) },
                onClear = { viewModel.clearDiagnostics(account.id) },
            )
        }
    }

    if (showDownloadsSheet) {
        ModalBottomSheet(onDismissRequest = { showDownloadsSheet = false }, containerColor = colors.bgSurface) {
            DownloadsSheetContent(downloads = downloads) { rec ->
                val open = Intent(Intent.ACTION_VIEW).apply { setDataAndType(Uri.parse(rec.safUri), rec.mimeType); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                try { context.startActivity(open) } catch (_: Exception) {}
            }
        }
    }

    externalPrompt?.let { prompt ->
        AlertDialog(
            onDismissRequest = viewModel::dismissExternalPrompt,
            containerColor = colors.bgSurface,
            title = { Text(if (prompt.isGoogleSso) "Open sign-in in browser" else "Open external link", style = MuseHubTextStyles.SubTitle, color = colors.textPrimary) },
            text = { Text(if (prompt.isGoogleSso) "Google blocks embedded WebView sign-in (disallowed_useragent). Open in Custom Tabs or use email/Meta login." else prompt.url, style = MuseHubTextStyles.Body, color = colors.textSecondary) },
            confirmButton = { TextButton(onClick = { viewModel.dismissExternalPrompt(); try { CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(prompt.url)) } catch (_: Exception) {} }) { Text("Open in browser", color = colors.textPrimary) } },
            dismissButton = { TextButton(onClick = { viewModel.dismissExternalPrompt(); if (currentHost.isBlank()) viewModel.goHome(accountId) }) { Text("Cancel", color = colors.textSecondary) } },
        )
    }
}

@Composable
private fun WorkspaceMessageCard(title: String, body: String) {
    val colors = MuseHubTheme.colors
    Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.bgSurface).border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp)).padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
    onResyncAvatar: () -> Unit,
    onDiagnostics: () -> Unit,
) {
    val colors = MuseHubTheme.colors
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
            MuseSwitch(checked = current.isWatched, onCheckedChange = onWatchChange)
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

@Composable
private fun DownloadsSheetContent(downloads: List<DownloadRecordEntity>, onOpen: (DownloadRecordEntity) -> Unit) {
    val colors = MuseHubTheme.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Downloads (Muse Hub)", style = MuseHubTextStyles.SubTitle, color = colors.textPrimary)
        if (downloads.isEmpty()) {
            Text("No downloads saved yet.", style = MuseHubTextStyles.Body, color = colors.textSecondary)
        } else {
            downloads.take(10).forEach { rec ->
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { onOpen(rec) }, verticalAlignment = Alignment.CenterVertically) {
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

@Composable
private fun WebDiagSheetContent(
    accountName: String,
    events: List<WebDiagEvent>,
    env: com.bidunnn.musehub.core.webviewengine.WebDiagEnvSnapshot,
    onCopy: () -> Unit,
    onClear: () -> Unit,
) {
    val colors = MuseHubTheme.colors
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("WebView diagnostics", style = MuseHubTextStyles.SubTitle, color = colors.textPrimary)
        Text("$accountName · redacted · last 50 events", style = MuseHubTextStyles.Meta, color = colors.textTertiary)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(colors.bgWell).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Environment", style = MuseHubTextStyles.Control, color = colors.textPrimary)
            Text("WebView ${env.webViewPackage} ${env.webViewVersion} · UA ${env.uaSummary}", style = MuseHubTextStyles.MonoData, color = colors.textSecondary, maxLines = 2)
            Text("transport ${env.transportKind} · loc ${env.verifiedLoc ?: "—"} · rtt ${env.rttMs?.let { "$it ms" } ?: "—"} · blocked ${env.failClosedBlocked}", style = MuseHubTextStyles.Meta, color = colors.textSecondary, maxLines = 2)
            Text("slot ${env.processSlot} · sw ${env.serviceWorkerState} · webrtc ${env.webRtcShieldMode} · preset ${env.spoofPresetId} · block ${env.activeBlockRule ?: "—"}", style = MuseHubTextStyles.Meta, color = colors.textSecondary, maxLines = 2)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp)).background(colors.bgWell).clickable(onClick = onCopy), contentAlignment = Alignment.Center) {
                Text("Copy redacted diagnostic report", style = MuseHubTextStyles.Control, color = colors.textPrimary)
            }
            Box(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp)).background(colors.bgWell).clickable(onClick = onClear), contentAlignment = Alignment.Center) {
                Text("Clear", style = MuseHubTextStyles.Control, color = colors.textPrimary)
            }
        }
        if (events.isEmpty()) {
            Text("No WebView errors captured. Open the failing Space, then return here.", style = MuseHubTextStyles.Body, color = colors.textSecondary)
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                events.forEach { e ->
                    val structured = listOfNotNull(
                        e.callbackSource.takeIf { it.isNotBlank() }?.let { "cb=$it" },
                        e.errorSymbol?.let { "sym=$it" },
                        e.errorCode?.let { "code=$it" },
                        e.httpMethod?.let { "method=$it" },
                        e.isForMainFrame?.let { "main=$it" },
                        e.resourceType?.let { "res=$it" },
                        e.redactedUrl?.takeIf { it != "unknown" }?.let { "url=$it" },
                        e.lineNumber?.takeIf { it > 0 }?.let { "line=$it" },
                    ).joinToString(" ")
                    Column(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 4.dp).semantics { contentDescription = "${e.kind.name} ${e.host} ${e.detail}" },
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${diagTime(e.atMs)} · ${e.kind.name} · ", style = MuseHubTextStyles.Control, color = colors.textPrimary)
                            Text(e.host, style = MuseHubTextStyles.MonoData, color = colors.textSecondary, maxLines = 1)
                            Text(" · ", style = MuseHubTextStyles.Meta, color = colors.textTertiary)
                            Text(e.detail, style = MuseHubTextStyles.MonoData, color = colors.textSecondary, maxLines = 2)
                        }
                        if (structured.isNotBlank()) {
                            Text(structured, style = MuseHubTextStyles.Meta, color = colors.textTertiary, maxLines = 3)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

private fun diagTime(atMs: Long): String =
    DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(atMs))

private fun copyDiagLog(context: Context, report: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("webview-diag", report))
}
