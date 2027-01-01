package com.bidunnn.musehub.feature.workspace

import android.content.Context
import android.net.Uri
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bidunnn.musehub.core.automation.ApprovalCoordinator
import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.common.SupportedRegionRegistry
import com.bidunnn.musehub.core.database.AccountDao
import com.bidunnn.musehub.core.database.AccountEntity
import com.bidunnn.musehub.core.database.AuthState
import com.bidunnn.musehub.core.database.AutoApproveLevel
import com.bidunnn.musehub.core.database.DownloadRecordEntity
import com.bidunnn.musehub.core.database.DownloadStatsDao
import com.bidunnn.musehub.core.database.SkillPromptEntity
import com.bidunnn.musehub.core.database.VaultDao
import com.bidunnn.musehub.core.networkvpn.ProfileNetworkBindingStore
import com.bidunnn.musehub.core.networkvpn.TunnelManager
import com.bidunnn.musehub.core.networkvpn.TunnelState
import com.bidunnn.musehub.core.ui.feedback.ToastManager
import com.bidunnn.musehub.core.ui.feedback.ToastSeverity
import com.bidunnn.musehub.core.webviewengine.LinkTarget
import com.bidunnn.musehub.core.webviewengine.SessionCookieImportParser
import com.bidunnn.musehub.core.webviewengine.WebDiagEnvSnapshot
import com.bidunnn.musehub.core.webviewengine.WebDiagEvents
import com.bidunnn.musehub.core.webviewengine.WebDiagnosticsStore
import com.bidunnn.musehub.core.webviewengine.WebDiagEvent
import com.bidunnn.musehub.core.webviewengine.WebDiagReportFormatter
import com.bidunnn.musehub.core.webviewengine.WebViewPool
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ExternalLinkPrompt(val url: String, val isGoogleSso: Boolean)

@HiltViewModel
class WorkspaceViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val accountDao: AccountDao,
    downloadStatsDao: DownloadStatsDao,
    vaultDao: VaultDao,
    private val webViewPool: WebViewPool,
    private val tunnelManager: TunnelManager,
    private val bindingStore: ProfileNetworkBindingStore,
    private val approvalCoordinator: ApprovalCoordinator,
    private val toastManager: ToastManager,
    private val diagnosticsStore: WebDiagnosticsStore,
) : ViewModel() {
    private val regionRegistry = SupportedRegionRegistry.loadBundled()
    val accounts: StateFlow<List<AccountEntity>> = accountDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val accountsLoaded: StateFlow<Boolean> = accountDao.observeAll()
        .map { true }
        .onStart { emit(false) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val quickPrompts: StateFlow<List<SkillPromptEntity>> = vaultDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val downloads: StateFlow<List<DownloadRecordEntity>> = downloadStatsDao.observeDownloads()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val warmIds: StateFlow<Set<String>> = webViewPool.warmAccountIds
    val loadingProgress: StateFlow<Map<String, Int>> = webViewPool.loadingProgress
    val pageErrors: StateFlow<Map<String, String?>> = webViewPool.pageErrors
    val currentUrls: StateFlow<Map<String, String>> = webViewPool.currentUrls
    val tunnelStates: StateFlow<Map<String, TunnelState>> = tunnelManager.states
    val diagnostics: StateFlow<Map<String, List<WebDiagEvent>>> = diagnosticsStore.events

    private val _externalPrompt = MutableStateFlow<ExternalLinkPrompt?>(null)
    val externalPrompt: StateFlow<ExternalLinkPrompt?> = _externalPrompt.asStateFlow()

    private val _viewEpoch = MutableStateFlow(0)
    val viewEpoch: StateFlow<Int> = _viewEpoch.asStateFlow()

    init {
        webViewPool.shouldBlockEgress = { id ->
            tunnelManager.stateFor(id).blocksWebViewEgress
        }
        webViewPool.onUrlChanged = { id, url ->
            viewModelScope.launch {
                val current = accountDao.getById(id) ?: return@launch
                accountDao.updateChatState(id, url, current.lastSnippet, System.currentTimeMillis())
            }
        }
        webViewPool.onAuthState = { id, state ->
            viewModelScope.launch {
                accountDao.updateAuthState(id, state)
                when (state) {
                    AuthState.LOGGED_OUT -> bindingStore.onSessionCleared(id)
                    AuthState.LOGGED_IN -> {
                        val account = accountDao.getById(id) ?: return@launch
                        val targetCountry = regionRegistry.findById(account.regionPresetId)?.countryCode ?: "SG"
                        tunnelManager.restoreActiveConf(id, targetCountry, allowAnySupported = false)
                    }
                    AuthState.UNKNOWN -> Unit
                }
            }
        }
        webViewPool.onExternalUrl = { _, target, url ->
            _externalPrompt.value = ExternalLinkPrompt(url = url, isGoogleSso = target == LinkTarget.GOOGLE_SSO)
        }
        webViewPool.onGoogleSsoBlocked = { _, url ->
            _externalPrompt.value = ExternalLinkPrompt(url = url, isGoogleSso = true)
        }
        webViewPool.onDownloadComplete = { _, rec -> toastManager.show("Saved ${rec.filename}", ToastSeverity.SUCCESS) }
        webViewPool.onDownloadError = { _, msg -> toastManager.show(msg, ToastSeverity.ERROR) }
        webViewPool.onRendererGone = { id ->
            toastManager.show("WebView renderer stopped — tap Reload", ToastSeverity.ERROR)
            if (webViewPool.isWarm(id)) Unit else _viewEpoch.value = _viewEpoch.value + 1
        }
        viewModelScope.launch {
            tunnelManager.states.collect { states ->
                states.forEach { (id, state) ->
                    webViewPool.setTunnelVerified(id, state is TunnelState.VerifiedConnected)
                }
            }
        }
    }

    fun setFileChooserHandler(handler: ((ValueCallback<Array<Uri>>, WebChromeClient.FileChooserParams) -> Boolean)?) {
        webViewPool.onFileChooser = handler
    }

    fun acquireWebView(account: AccountEntity, hostContext: Context, canvasColorInt: Int, isDark: Boolean): WebView? {
        viewModelScope.launch { if (account.isSleeping) accountDao.setSleeping(account.id, false) }
        webViewPool.setTunnelVerified(account.id, tunnelManager.stateFor(account.id) is TunnelState.VerifiedConnected)
        return webViewPool.acquire(account, hostContext, canvasColorInt, isDark)
    }

    fun setDarkMode(accountId: String, isDark: Boolean) { webViewPool.setDarkMode(accountId, isDark) }
    fun onThemeChanged() { _viewEpoch.value = _viewEpoch.value + 1 }
    fun resyncAvatar(accountId: String) {
        val scheduled = webViewPool.resyncAvatar(accountId)
        if (scheduled) {
            toastManager.show("Re-syncing avatar…", ToastSeverity.INFO)
        } else {
            toastManager.show("Account is not warm — open chat first", ToastSeverity.WARNING)
        }
    }
    fun clearDiagnostics(accountId: String) {
        diagnosticsStore.clear(accountId)
        diagnosticsStore.clear(WebDiagnosticsStore.PROXY_OVERRIDE_KEY)
    }
    fun reload(accountId: String) {
        if (webViewPool.isWarm(accountId)) webViewPool.reload(accountId)
        else _viewEpoch.value = _viewEpoch.value + 1
    }

    fun diagnosticEnv(account: AccountEntity): WebDiagEnvSnapshot {
        val state = tunnelManager.stateFor(account.id)
        val transport = when (state) {
            is TunnelState.VerifiedConnected -> "tunnel_verified"
            TunnelState.Connecting, TunnelState.Verifying -> "tunnel_pending"
            is TunnelState.FailedBlocked -> "fail_closed"
            TunnelState.Idle -> "idle_or_direct"
        }
        val verified = state as? TunnelState.VerifiedConnected
        return webViewPool.environmentSnapshot(
            accountId = account.id,
            transportKind = transport,
            verifiedLoc = verified?.trace?.countryCode,
            rttMs = verified?.rttMs,
            failClosedBlocked = state.blocksWebViewEgress,
            spoofPresetId = account.regionPresetId,
        )
    }

    fun diagnosticReport(account: AccountEntity): String =
        WebDiagReportFormatter.format(
            WebDiagEvents.forAccount(account.id, diagnosticsStore.events.value),
            diagnosticEnv(account),
        )
    fun goHome(accountId: String) { webViewPool.clearSnapshotAndGoHome(accountId) }
    fun park(accountId: String) { webViewPool.park(accountId) }
    fun sleep(accountId: String) { webViewPool.sleep(accountId); viewModelScope.launch { accountDao.setSleeping(accountId, true) } }
    fun setAutoApproveLevel(account: AccountEntity, level: AutoApproveLevel) {
        approvalCoordinator.setAutoApproveLevel(account.id, level)
        webViewPool.setAutoApproveLevel(account.id, level != AutoApproveLevel.L0_OFF)
        viewModelScope.launch {
            accountDao.upsert(account.copy(autoApproveLevel = level))
            approvalCoordinator.onAutoApproveLevelPersisted(account.id, level)
        }
    }
    fun setWatched(account: AccountEntity, watched: Boolean) {
        viewModelScope.launch {
            accountDao.setWatched(account.id, watched)
            webViewPool.setWatched(account.id, watched)
            if (watched) webViewPool.rescanApprovals(account.id)
        }
    }
    fun dismissExternalPrompt() { _externalPrompt.value = null }

    fun retryTunnel(account: AccountEntity) {
        viewModelScope.launch {
            val target = regionRegistry.findById(account.regionPresetId)?.countryCode ?: "SG"
            when (val result = tunnelManager.retryTunnel(account.id, target, allowAnySupported = false)) {
                is AppResult.Success -> when (val state = result.value) {
                    is TunnelState.VerifiedConnected -> toastManager.show(
                        "Tunnel verified: ${state.trace.countryCode} (${state.trace.colo}) · ${state.rttMs} ms",
                        ToastSeverity.SUCCESS,
                    )
                    is TunnelState.FailedBlocked -> toastManager.show(state.reason, ToastSeverity.ERROR)
                    else -> Unit
                }
                is AppResult.Failure -> toastManager.show(result.error.message, ToastSeverity.ERROR)
            }
        }
    }

    fun importSessionJson(account: AccountEntity, rawJson: String) {
        when (val parsed = SessionCookieImportParser.parse(rawJson)) {
            is AppResult.Failure -> toastManager.show(parsed.error.message, ToastSeverity.ERROR)
            is AppResult.Success -> {
                val cookies = parsed.value
                val summary = SessionCookieImportParser.summarize(cookies)
                webViewPool.importSessionCookies(account, cookies) { _ ->
                    toastManager.show(summary, ToastSeverity.SUCCESS)
                }
            }
        }
    }

    fun importSessionFromUri(account: AccountEntity, uri: Uri) {
        viewModelScope.launch {
            val raw = withContext(Dispatchers.IO) {
                try { appContext.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } } catch (_: Exception) { null }
            }
            if (raw == null) toastManager.show("Unable to read JSON file", ToastSeverity.ERROR)
            else importSessionJson(account, raw)
        }
    }

    override fun onCleared() { webViewPool.onFileChooser = null }
}
