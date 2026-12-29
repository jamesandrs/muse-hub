package com.bidunnn.musehub.feature.workspace

import android.content.Context
import android.net.Uri
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bidunnn.musehub.core.database.AccountDao
import com.bidunnn.musehub.core.database.AccountEntity
import com.bidunnn.musehub.core.database.AutoApproveLevel
import com.bidunnn.musehub.core.database.DownloadRecordEntity
import com.bidunnn.musehub.core.database.DownloadStatsDao
import com.bidunnn.musehub.core.database.SkillPromptEntity
import com.bidunnn.musehub.core.database.VaultDao
import com.bidunnn.musehub.core.webviewengine.LinkTarget
import com.bidunnn.musehub.core.networkvpn.TunnelManager
import com.bidunnn.musehub.core.networkvpn.TunnelState
import com.bidunnn.musehub.core.webviewengine.WebViewPool
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class WorkspaceNotice(val text: String, val isError: Boolean = false)
data class ExternalLinkPrompt(val url: String, val isGoogleSso: Boolean)

@HiltViewModel
class WorkspaceViewModel @Inject constructor(
    private val accountDao: AccountDao,
    downloadStatsDao: DownloadStatsDao,
    vaultDao: VaultDao,
    private val webViewPool: WebViewPool,
    private val tunnelManager: TunnelManager,
) : ViewModel() {
    val accounts: StateFlow<List<AccountEntity>> = accountDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val quickPrompts: StateFlow<List<SkillPromptEntity>> = vaultDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val downloads: StateFlow<List<DownloadRecordEntity>> = downloadStatsDao.observeDownloads()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val warmIds: StateFlow<Set<String>> = webViewPool.warmAccountIds
    val tunnelStates: StateFlow<Map<String, TunnelState>> = tunnelManager.states

    private val _notice = MutableStateFlow<WorkspaceNotice?>(null)
    val notice: StateFlow<WorkspaceNotice?> = _notice.asStateFlow()

    private val _externalPrompt = MutableStateFlow<ExternalLinkPrompt?>(null)
    val externalPrompt: StateFlow<ExternalLinkPrompt?> = _externalPrompt.asStateFlow()

    init {
        webViewPool.shouldBlockEgress = { id ->
            val st = tunnelManager.stateFor(id)
            st is TunnelState.FailedBlocked || st is TunnelState.Connecting || st is TunnelState.Verifying
        }
        webViewPool.onUrlChanged = { id, url ->
            viewModelScope.launch {
                val current = accountDao.getById(id) ?: return@launch
                accountDao.updateChatState(id, url, current.lastSnippet, System.currentTimeMillis())
            }
        }
        webViewPool.onAuthState = { id, state ->
            viewModelScope.launch { accountDao.updateAuthState(id, state) }
        }
        webViewPool.onExternalUrl = { _, target, url ->
            _externalPrompt.value = ExternalLinkPrompt(url = url, isGoogleSso = target == LinkTarget.GOOGLE_SSO)
        }
        webViewPool.onGoogleSsoBlocked = { _, url ->
            _externalPrompt.value = ExternalLinkPrompt(url = url, isGoogleSso = true)
        }
        webViewPool.onDownloadComplete = { _, rec ->
            _notice.value = WorkspaceNotice("Saved ${rec.filename}")
        }
        webViewPool.onDownloadError = { _, msg ->
            _notice.value = WorkspaceNotice(msg, isError = true)
        }
    }

    fun setFileChooserHandler(handler: ((ValueCallback<Array<Uri>>, WebChromeClient.FileChooserParams) -> Boolean)?) {
        webViewPool.onFileChooser = handler
    }

    fun acquireWebView(account: AccountEntity, hostContext: Context, canvasColorInt: Int, isDark: Boolean): WebView? {
        viewModelScope.launch { if (account.isSleeping) accountDao.setSleeping(account.id, false) }
        return webViewPool.acquire(account, hostContext, canvasColorInt, isDark)
    }

    fun park(accountId: String) { webViewPool.park(accountId) }

    fun sleep(accountId: String) {
        webViewPool.sleep(accountId)
        viewModelScope.launch { accountDao.setSleeping(accountId, true) }
    }

    fun setAutoApproveLevel(account: AccountEntity, level: AutoApproveLevel) {
        viewModelScope.launch { accountDao.upsert(account.copy(autoApproveLevel = level)) }
    }

    fun setWatched(account: AccountEntity, watched: Boolean) {
        viewModelScope.launch { accountDao.setWatched(account.id, watched) }
    }

    fun dismissNotice() { _notice.value = null }
    fun dismissExternalPrompt() { _externalPrompt.value = null }

    override fun onCleared() {
        webViewPool.onFileChooser = null
    }
}
