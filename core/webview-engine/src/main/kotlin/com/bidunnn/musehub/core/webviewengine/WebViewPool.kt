package com.bidunnn.musehub.core.webviewengine

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.MutableContextWrapper
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.Parcel
import android.util.Base64
import android.view.ContextThemeWrapper
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.UiThread
import androidx.webkit.Profile
import androidx.webkit.ProfileStore
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.bidunnn.musehub.core.automation.AppStateTracker
import com.bidunnn.musehub.core.automation.ApprovalBridge
import com.bidunnn.musehub.core.automation.AutoOpenClickDiagnostic
import com.bidunnn.musehub.core.automation.ApprovalExecResult
import com.bidunnn.musehub.core.automation.ApprovalRequest
import com.bidunnn.musehub.core.automation.ButtonOption
import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.common.SupportedRegionRegistry
import com.bidunnn.musehub.core.common.quota.QuotaRawPayload
import com.bidunnn.musehub.core.database.AccountEntity
import com.bidunnn.musehub.core.database.AuthState
import com.bidunnn.musehub.core.database.DownloadRecordEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import org.json.JSONObject
import org.json.JSONTokener

@Singleton
class WebViewPool @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val downloadWriter: SafDownloadWriter,
    private val clock: Clock,
    private val appStateTracker: AppStateTracker,
    private val diagnosticsStore: WebDiagnosticsStore,
    private val avatarFileStore: AvatarFileStore,
) {
    private data class AvatarMeta(
        val hasValidLocalFile: Boolean,
        val source: AvatarSource,
        val sourceUrl: String?,
        val fetchedAtMs: Long?,
        val failedAtMs: Long?,
        val failureCount: Int,
    )
    private data class Entry(
        val accountId: String,
        val profileKey: String,
        val wrapper: MutableContextWrapper,
        val webView: WebView,
        var state: WarmSlotState,
        var activeDownloads: Int = 0,
        var isWatched: Boolean = false,
        val spoofConfig: SpoofConfig,
        val isDarkTheme: Boolean,
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private val entries = linkedMapOf<String, Entry>()
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val regionRegistry = SupportedRegionRegistry.loadBundled()
    private val json = Json { ignoreUnknownKeys = true }
    private val lastAuthStates = mutableMapOf<String, AuthState>()
    private val avatarMeta = mutableMapOf<String, AvatarMeta>()
    private val stateDir: File get() = File(appContext.noBackupFilesDir, "webstate").also { it.mkdirs() }

    private val _warmAccountIds = MutableStateFlow<Set<String>>(emptySet())
    val warmAccountIds: StateFlow<Set<String>> = _warmAccountIds.asStateFlow()

    private val _loadingProgress = MutableStateFlow<Map<String, Int>>(emptyMap())
    val loadingProgress: StateFlow<Map<String, Int>> = _loadingProgress.asStateFlow()

    private val _pageErrors = MutableStateFlow<Map<String, String?>>(emptyMap())
    val pageErrors: StateFlow<Map<String, String?>> = _pageErrors.asStateFlow()

    private val tunnelVerifiedByAccount = mutableMapOf<String, Boolean>()
    private val lastBlockRules = mutableMapOf<String, String>()
    private val lastQuotaProbeAt = mutableMapOf<String, Long>()

    private val _currentUrls = MutableStateFlow<Map<String, String>>(emptyMap())
    val currentUrls: StateFlow<Map<String, String>> = _currentUrls.asStateFlow()

    var onUrlChanged: ((accountId: String, url: String) -> Unit)? = null
    var onAuthState: ((accountId: String, state: AuthState) -> Unit)? = null
    var onAvatarSuccess: ((accountId: String, localPath: String, sourceUrl: String?, source: String, fetchedAtMs: Long) -> Unit)? = null
    var onAvatarFailure: ((accountId: String, failedAtMs: Long, failureCount: Int) -> Unit)? = null
    var onExternalUrl: ((accountId: String, target: LinkTarget, url: String) -> Unit)? = null
    var onGoogleSsoBlocked: ((accountId: String, url: String) -> Unit)? = null
    var onDownloadComplete: ((accountId: String, record: DownloadRecordEntity) -> Unit)? = null
    var onDownloadError: ((accountId: String, message: String) -> Unit)? = null
    var onFileChooser: ((ValueCallback<Array<Uri>>, WebChromeClient.FileChooserParams) -> Boolean)? = null
    var shouldBlockEgress: ((accountId: String) -> Boolean)? = null
    var onApprovalCard: ((ApprovalRequest) -> Unit)? = null
    var onApprovalCardGone: ((accountId: String, approvalId: String) -> Unit)? = null
    var onApprovalBanner: ((accountId: String, label: String) -> Unit)? = null
    var onApprovalOpenerResult: ((accountId: String, pendingSignal: String, pendingCount: Int) -> Unit)? = null
    var onApprovalOpenerClick: ((accountId: String, diagnostic: AutoOpenClickDiagnostic) -> Unit)? = null
    var onApprovalSnapshot: ((accountId: String, liveIds: Set<String>, hasBanner: Boolean, panelOpen: Boolean) -> Unit)? = null
    var onWebViewSleep: ((accountId: String) -> Unit)? = null
    var onMainFrameNavigation: ((accountId: String) -> Unit)? = null
    var quotaProbeSelectors: QuotaProbeSelectors = QuotaProbeSelectors()
    var onQuotaRawPayload: ((accountId: String, payload: QuotaRawPayload) -> Unit)? = null
    var onRendererGone: ((accountId: String) -> Unit)? = null

    fun isWarm(accountId: String): Boolean = entries.containsKey(accountId)

    fun environmentSnapshot(
        accountId: String,
        transportKind: String,
        verifiedLoc: String?,
        rttMs: Int?,
        failClosedBlocked: Boolean,
        spoofPresetId: String,
    ): WebDiagEnvSnapshot {
        val entry = entries[accountId]
        val pkg = runCatching { WebView.getCurrentWebViewPackage() }.getOrNull()
        val ua = entry?.webView?.settings?.userAgentString.orEmpty()
        val chromeMajor = Regex("Chrome/(\\d+)").find(ua)?.groupValues?.getOrNull(1)
        val swState = if (WebViewFeature.isFeatureSupported(WebViewFeature.SERVICE_WORKER_BASIC_USAGE)) "supported" else "unsupported"
        return WebDiagEnvSnapshot(
            webViewPackage = pkg?.packageName ?: "unknown",
            webViewVersion = pkg?.versionName ?: "unknown",
            uaSummary = if (chromeMajor != null) "Chrome/$chromeMajor" else if (ua.isBlank()) "unknown" else "custom",
            processSlot = "shared",
            transportKind = transportKind,
            verifiedLoc = verifiedLoc,
            rttMs = rttMs,
            failClosedBlocked = failClosedBlocked,
            thirdPartyCookies = true,
            domStorageEnabled = entry?.webView?.settings?.domStorageEnabled ?: true,
            serviceWorkerState = swState,
            webRtcShieldMode = if (entry?.spoofConfig?.webRtcRelayOnly == true) "relay_only" else "off",
            spoofPresetId = spoofPresetId,
            activeBlockRule = lastBlockRules[accountId],
        )
    }

    @UiThread
    fun acquire(
        account: AccountEntity,
        hostContext: Context,
        canvasColorInt: Int,
        isDark: Boolean,
    ): WebView? {
        if (!IsolationModeGuard.canOpenInSharedPool(account.isolationMode)) return null
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return null
        val now = System.currentTimeMillis()
        avatarMeta[account.id] = metaFromAccount(account)
        val themedContext = ContextThemeWrapper(hostContext, WebViewTheme.contextThemeResId(isDark))
        val existing = entries[account.id]
        if (existing != null) {
            if (existing.isDarkTheme == isDark) {
                (existing.webView.parent as? ViewGroup)?.removeView(existing.webView)
                existing.wrapper.baseContext = themedContext
                existing.webView.setBackgroundColor(canvasColorInt)
                applyDarkening(existing.webView, isDark)
                existing.webView.onResume()
                existing.webView.resumeTimers()
                existing.state = existing.state.copy(isVisible = true, lastUsedEpochMs = now, isPinnedKeepAlive = account.isPinnedKeepAlive)
                return existing.webView
            }
            entries.remove(account.id)
            (existing.webView.parent as? ViewGroup)?.removeView(existing.webView)
            existing.wrapper.baseContext = appContext
            saveSnapshot(account.id, existing.webView)
            flushCookies(existing.webView)
            try { existing.webView.destroy() } catch (_: Exception) {}
            publishWarmIds()
        }
        if ((appContext.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            WebView.setWebContentsDebuggingEnabled(true)
        }
        val wrapper = MutableContextWrapper(themedContext)
        val region0 = regionRegistry.findById(account.regionPresetId) ?: regionRegistry.allRegions().first()
        val spoofCfg0 = runCatching { json.decodeFromString<SpoofConfig>(account.spoofConfigJson) }.getOrNull() ?: SpoofConfig.forRegion(region0)
        val webView = WebView(wrapper).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundColor(canvasColorInt)
            configureDefaults(this, spoofCfg0)
            applyDarkening(this, isDark)
        }
        val profile = ProfileStore.getInstance().getOrCreateProfile(account.profileKey)
        WebViewCompat.setProfile(webView, profile.name)
        profile.cookieManager.setAcceptCookie(true)
        profile.cookieManager.setAcceptThirdPartyCookies(webView, true)

        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            val spoofJs = SpoofScriptBuilder.build(spoofCfg0, region0, account.id.hashCode().toLong())
            if (spoofJs.isNotEmpty()) {
                WebViewCompat.addDocumentStartJavaScript(webView, spoofJs, setOf("https://muse.ai", "https://*.muse.ai"))
            }
            WebViewCompat.addDocumentStartJavaScript(
                webView,
                "window.__mhTunnelVerified=${tunnelVerifiedByAccount[account.id] == true};",
                setOf("https://muse.ai", "https://*.muse.ai"),
            )
        }
        // Register WebMessageListeners strictly BEFORE first loadUrl/restoreState (Chromium #590820323)
        ApprovalBridge.attachBeforeFirstLoad(
            webView = webView,
            accountId = account.id,
            isWatched = account.isWatched,
            appStateProvider = { appStateTracker.isForeground },
            onCardDetected = { req -> mainHandler.post { onApprovalCard?.invoke(req) } },
            onCardGone = { _, id -> mainHandler.post { onApprovalCardGone?.invoke(account.id, id) } },
            onBannerDetected = { id, label -> mainHandler.post { onApprovalBanner?.invoke(id, label) } },
            onSnapshot = { _, liveIds, hasBanner, panelOpen ->
                mainHandler.post { onApprovalSnapshot?.invoke(account.id, liveIds, hasBanner, panelOpen) }
            },
            onOpenerResult = { id, pendingSignal, pendingCount ->
                mainHandler.post { onApprovalOpenerResult?.invoke(id, pendingSignal, pendingCount) }
            },
            onOpenerClick = { id, diagnostic ->
                mainHandler.post { onApprovalOpenerClick?.invoke(id, diagnostic) }
            },
        )
        BlobDownloadBridge.attachBeforeFirstLoad(
            webView = webView,
            accountId = account.id,
            writer = downloadWriter,
            scope = ioScope,
            onCompleted = { rec -> mainHandler.post { onDownloadComplete?.invoke(account.id, rec) } },
            onFailed = { msg -> mainHandler.post { onDownloadError?.invoke(account.id, msg) } },
            onActiveCountChanged = { count -> updateDownloadCount(account.id, count) },
        )
        WebDiagnosticsBridge.attachBeforeFirstLoad(
            webView = webView,
            accountId = account.id,
            store = diagnosticsStore,
        )

        webView.webViewClient = buildClient(account.id, profile)
        webView.webChromeClient = buildChromeClient(account.id, profile, webView, spoofCfg0)
        webView.setDownloadListener { url, ua, cd, mime, _ ->
            if (url.startsWith("https://")) {
                updateDownloadCount(account.id, (entries[account.id]?.activeDownloads ?: 0) + 1)
                val cookies = profile.cookieManager.getCookie(url)
                ioScope.launch {
                    val res = downloadWriter.downloadHttps(account.id, url, ua, cookies, cd, mime)
                    mainHandler.post {
                        when (res) {
                            is AppResult.Success -> onDownloadComplete?.invoke(account.id, res.value)
                            is AppResult.Failure -> onDownloadError?.invoke(account.id, res.error.message)
                        }
                        updateDownloadCount(account.id, ((entries[account.id]?.activeDownloads ?: 1) - 1).coerceAtLeast(0))
                    }
                }
            }
        }

        val restored = restoreSnapshot(account.id, webView)
        val restoredUrl = if (restored) webView.url.orEmpty() else ""
        if (!restored || !restoredUrl.startsWith("https://")) {
            webView.loadUrl(account.lastChatUrl.takeIf { it.startsWith("https://") } ?: "https://muse.ai")
        }

        entries[account.id] = Entry(
            accountId = account.id,
            profileKey = account.profileKey,
            wrapper = wrapper,
            webView = webView,
            state = WarmSlotState(account.id, now, isVisible = true, isPinnedKeepAlive = account.isPinnedKeepAlive),
            isWatched = account.isWatched,
            spoofConfig = spoofCfg0,
            isDarkTheme = isDark,
        )
        trimIfNeeded()
        publishWarmIds()
        return webView
    }

    @UiThread
    fun reload(accountId: String) {
        _pageErrors.value = _pageErrors.value.toMutableMap().apply { remove(accountId) }
        val wv = entries[accountId]?.webView ?: return
        val u = wv.url.orEmpty()
        if (!u.startsWith("https://")) wv.loadUrl("https://muse.ai") else wv.reload()
    }

    @UiThread
    fun clearSnapshotAndGoHome(accountId: String) {
        File(stateDir, "$accountId.bin").delete()
        _pageErrors.value = _pageErrors.value.toMutableMap().apply { remove(accountId) }
        entries[accountId]?.webView?.loadUrl("https://muse.ai")
    }

    @UiThread
    fun importSessionCookies(account: AccountEntity, cookies: List<ImportedCookie>, onDone: (Int) -> Unit) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) || cookies.isEmpty()) {
            onDone(0); return
        }
        val profile = ProfileStore.getInstance().getOrCreateProfile(account.profileKey)
        val cm = profile.cookieManager
        cm.setAcceptCookie(true)
        var remaining = cookies.size
        for (c in cookies) {
            cm.setCookie(c.targetHttpsUrl(), c.toSetCookieHeader()) {
                remaining--
                if (remaining == 0) {
                    cm.flush()
                    val auth = CookieAuthProbe.evaluateCookieHeader(cm.getCookie("https://muse.ai"))
                    onAuthState?.invoke(account.id, auth)
                    entries[account.id]?.webView?.loadUrl("https://muse.ai")
                    onDone(cookies.size)
                }
            }
        }
    }

    @UiThread
    fun executeApprovalDecision(accountId: String, approvalId: String, button: ButtonOption, onResult: (Boolean) -> Unit) {
        executeApprovalDecisionVerified(accountId, approvalId, button) { result -> onResult(result.ok) }
    }

    @UiThread
    fun executeApprovalDecisionVerified(
        accountId: String,
        approvalId: String,
        button: ButtonOption,
        onResult: (ApprovalExecResult) -> Unit,
    ) {
        mainHandler.post {
            val entry = entries[accountId]
            if (entry == null) {
                onResult(ApprovalExecResult(false, "not_warm"))
            } else {
                ApprovalBridge.executeDecisionVerified(entry.webView, approvalId, button, onResult)
            }
        }
    }

    @UiThread
    fun setWatched(accountId: String, watched: Boolean) {
        entries[accountId]?.isWatched = watched
        mainHandler.post {
            val entry = entries[accountId] ?: return@post
            entry.isWatched = watched
            ApprovalBridge.updateWatched(entry.webView, watched)
            if (watched) {
                ApprovalBridge.rescan(entry.webView)
                if (entry.webView.parent == null) attachDetachedWatchedToHost()
            }
        }
    }

    @UiThread
    fun setTunnelVerified(accountId: String, verified: Boolean) {
        tunnelVerifiedByAccount[accountId] = verified
        mainHandler.post {
            entries[accountId]?.webView?.evaluateJavascript("window.__mhTunnelVerified=$verified;", null)
        }
    }

    @UiThread
    fun heartbeatApprovalWatch(accountId: String) {
        mainHandler.post {
            entries[accountId]?.let { entry ->
                entry.webView.onResume()
                entry.webView.resumeTimers()
                ApprovalBridge.heartbeat(entry.webView)
            }
        }
    }

    private var watchHost: ViewGroup? = null

    @UiThread
    fun setWatchHost(container: ViewGroup?) {
        watchHost = container
        if (container != null) attachDetachedWatchedToHost()
    }

    @UiThread
    private fun attachDetachedWatchedToHost() {
        val host = watchHost ?: return
        entries.values.forEach { entry ->
            if (!entry.isWatched) return@forEach
            val wv = entry.webView
            if (wv.parent == null) {
                host.addView(
                    wv,
                    ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
                )
            }
        }
    }

    @UiThread
    fun rescanApprovals(accountId: String) {
        mainHandler.post { entries[accountId]?.let { ApprovalBridge.rescan(it.webView) } }
    }

    @UiThread
    fun refreshQuota(accountId: String, isSleeping: Boolean = false): QuotaRefreshResult {
        val entry = entries[accountId]
        val currentUrl = entry?.webView?.url.orEmpty()
        val check = QuotaProbeGuard.canProbe(
            isWarm = entry != null,
            isSleeping = isSleeping,
            isVoiceCallActive = entry?.state?.isVoiceCallActive == true,
            isStreamingReply = entry?.state?.isStreamingReply == true,
            isDownloading = entry?.state?.isDownloading == true,
            currentUrl = currentUrl,
        )
        if (check is QuotaRefreshResult.Requested && entry != null) {
            lastQuotaProbeAt[accountId] = clock.millis()
            evaluateQuotaScript(entry.webView, accountId, currentUrl)
        }
        return check
    }

    @UiThread
    fun refreshQuotaIfResetDue(accountId: String, resetAtUtcMs: Long?, nowMs: Long) {
        if (resetAtUtcMs == null || nowMs < resetAtUtcMs) return
        mainHandler.post {
            val entry = entries[accountId] ?: return@post
            maybeRefreshQuota(entry.webView, accountId, entry.webView.url.orEmpty(), force = false)
        }
    }

    @UiThread
    fun setAutoApproveLevel(accountId: String, enabled: Boolean) {
        mainHandler.post { entries[accountId]?.let { ApprovalBridge.updateAutoApprove(it.webView, enabled) } }
    }

    @UiThread
    fun setDarkMode(accountId: String, isDark: Boolean) {
        mainHandler.post { entries[accountId]?.let { applyDarkening(it.webView, isDark) } }
    }

    @UiThread
    fun expandApprovalBanner(accountId: String, label: String) {
        mainHandler.post { entries[accountId]?.let { ApprovalBridge.expandBanner(it.webView, label) } }
    }

    @UiThread
    fun parkAllWarm() {
        entries.keys.toList().forEach(::park)
    }

    @UiThread
    fun park(accountId: String) {
        val entry = entries[accountId] ?: return
        entry.state = entry.state.copy(isVisible = false, lastUsedEpochMs = System.currentTimeMillis())
        entry.wrapper.baseContext = appContext
        saveSnapshot(accountId, entry.webView)
        flushCookies(entry.webView)
        mainHandler.post { attachDetachedWatchedToHost() }
    }

    @UiThread
    fun sleep(accountId: String) {
        val entry = entries.remove(accountId) ?: return
        lastAuthStates.remove(accountId)
        lastBlockRules.remove(accountId)
        lastQuotaProbeAt.remove(accountId)
        saveSnapshot(accountId, entry.webView)
        flushCookies(entry.webView)
        entry.webView.destroy()
        publishWarmIds()
        onWebViewSleep?.invoke(accountId)
    }

    @UiThread
    fun onTrimMemory(level: Int) {
        @Suppress("DEPRECATION")
        val cap = when {
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> 1
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> PoolBudget.LOW.maxWarm
            else -> computeBudget().maxWarm
        }
        trimIfNeeded(cap)
    }

    @UiThread
    fun trimIfNeeded(overrideMaxWarm: Int? = null) {
        val maxWarm = overrideMaxWarm ?: computeBudget().maxWarm
        val evict = WebViewPoolPolicy.pickEvictions(entries.values.map { it.state }, maxWarm, System.currentTimeMillis())
        evict.forEach(::sleep)
    }

    private fun buildClient(accountId: String, profile: Profile): WebViewClient = object : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            val url = request.url.toString()
            if (url != "about:blank" && shouldBlockEgress?.invoke(accountId) == true) {
                lastBlockRules[accountId] = "fail_closed"
                diagnosticsStore.record(
                    accountId,
                    WebDiagEvent(
                        kind = WebDiagKind.BLOCKED_EGRESS,
                        atMs = System.currentTimeMillis(),
                        host = WebDiagRedactor.hostOf(url),
                        detail = "fail_closed",
                        callbackSource = "shouldInterceptRequest_block",
                        isForMainFrame = request.isForMainFrame,
                        httpMethod = request.method,
                        resourceType = if (request.isForMainFrame) "document" else "subresource",
                        errorSymbol = "BLOCKED_EGRESS",
                        redactedUrl = WebDiagRedactor.redactedUrlOf(url),
                    ),
                )
                return WebResourceResponse("text/plain", "UTF-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)))
            }
            return null
        }
        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
            handler.cancel()
            val host = WebDiagRedactor.hostOf(error.url)
            val symbol = WebDiagRedactor.sslErrorSymbol(error.primaryError)
            diagnosticsStore.record(
                accountId,
                WebDiagEvent(
                    kind = WebDiagKind.SSL_ERROR,
                    atMs = System.currentTimeMillis(),
                    host = host,
                    detail = symbol,
                    callbackSource = "onReceivedSslError",
                    isForMainFrame = true,
                    errorCode = error.primaryError,
                    errorSymbol = symbol,
                    redactedUrl = WebDiagRedactor.redactedUrlOf(error.url),
                ),
            )
            _pageErrors.value = _pageErrors.value.toMutableMap().apply {
                put(accountId, "SSL error on $host ($symbol) — enable WARP/VPN")
            }
        }
        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
            val url = request.url.toString()
            diagnosticsStore.record(
                accountId,
                WebDiagEvent(
                    kind = WebDiagKind.HTTP_ERROR,
                    atMs = System.currentTimeMillis(),
                    host = WebDiagRedactor.hostOf(url),
                    detail = "HTTP ${errorResponse.statusCode}",
                    callbackSource = "onReceivedHttpError",
                    isForMainFrame = request.isForMainFrame,
                    httpMethod = request.method,
                    resourceType = if (request.isForMainFrame) "document" else "subresource",
                    errorCode = errorResponse.statusCode,
                    errorSymbol = "HTTP ${errorResponse.statusCode}",
                    redactedUrl = WebDiagRedactor.redactedUrlOf(url),
                ),
            )
            if (request.isForMainFrame && errorResponse.statusCode >= 400) {
                _pageErrors.value = _pageErrors.value.toMutableMap().apply {
                    put(accountId, "HTTP ${errorResponse.statusCode} on ${request.url.host}")
                }
            }
        }
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            val crashed = runCatching { detail.didCrash() }.getOrDefault(false)
            diagnosticsStore.record(
                accountId,
                WebDiagEvent(
                    kind = WebDiagKind.RENDER_PROCESS_GONE,
                    atMs = System.currentTimeMillis(),
                    host = "local",
                    detail = if (crashed) "crashed" else "killed",
                    callbackSource = "onRenderProcessGone",
                    isForMainFrame = true,
                    errorSymbol = if (crashed) "RENDERER_CRASHED" else "RENDERER_KILLED",
                ),
            )
            _pageErrors.value = _pageErrors.value.toMutableMap().apply {
                put(accountId, "WebView renderer stopped — tap Reload")
            }
            sleep(accountId)
            onRendererGone?.invoke(accountId)
            return true
        }
        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            lastBlockRules.remove(accountId)
            _pageErrors.value = _pageErrors.value.toMutableMap().apply { remove(accountId) }
            _currentUrls.value = _currentUrls.value.toMutableMap().apply { put(accountId, url) }
            onMainFrameNavigation?.invoke(accountId)
        }
        override fun onPageCommitVisible(view: WebView, url: String) {
            if (MuseOrigin.isMuseUrl(url)) maybeRefreshQuota(view, accountId, url, force = false)
        }
        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
            if (!MuseOrigin.isMuseUrl(url)) return
            _currentUrls.value = _currentUrls.value.toMutableMap().apply { put(accountId, url) }
            onUrlChanged?.invoke(accountId, url)
            maybeRefreshQuota(view, accountId, url, force = false)
        }
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (!request.isForMainFrame) return false
            val url = request.url.toString()
            if (!url.startsWith("http://") && !url.startsWith("https://")) return true
            return when (val target = PopupPolicy.classify(url)) {
                LinkTarget.INTERNAL -> false
                LinkTarget.GOOGLE_SSO, LinkTarget.EXTERNAL -> { onExternalUrl?.invoke(accountId, target, url); true }
            }
        }
        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            val desc = error.description?.toString().orEmpty()
            val url = request.url.toString()
            val host = WebDiagRedactor.hostOf(url)
            val symbol = WebDiagRedactor.androidErrorSymbol(error.errorCode)
            val netToken = desc.takeIf { Regex("^net::ERR_[A-Z0-9_]+$").matches(it) }
            diagnosticsStore.record(
                accountId,
                WebDiagEvent(
                    kind = WebDiagKind.NET_ERROR,
                    atMs = System.currentTimeMillis(),
                    host = host,
                    detail = WebDiagRedactor.netErrorDetail(error.errorCode, desc),
                    callbackSource = "onReceivedError",
                    isForMainFrame = request.isForMainFrame,
                    httpMethod = request.method,
                    resourceType = if (request.isForMainFrame) "document" else "subresource",
                    errorCode = error.errorCode,
                    errorSymbol = netToken ?: symbol,
                    redactedUrl = WebDiagRedactor.redactedUrlOf(url),
                ),
            )
            if (!request.isForMainFrame) return
            if (GoogleSsoDetector.isDisallowedUserAgentError(desc)) {
                onGoogleSsoBlocked?.invoke(accountId, url)
                return
            }
            if (error.errorCode != WebViewClient.ERROR_UNKNOWN) {
                _pageErrors.value = _pageErrors.value.toMutableMap().apply {
                    put(accountId, "$symbol on $host — tap Reload")
                }
            }
        }
        override fun onPageFinished(view: WebView, url: String) {
            _loadingProgress.value = _loadingProgress.value.toMutableMap().apply { put(accountId, 100) }
            _currentUrls.value = _currentUrls.value.toMutableMap().apply { put(accountId, url) }
            profile.cookieManager.flush()
            val isMuse = MuseOrigin.isMuseUrl(url)
            if (isMuse) onUrlChanged?.invoke(accountId, url)
            val cookieUrl = if (isMuse) url else "https://muse.ai"
            val cookies = profile.cookieManager.getCookie(cookieUrl)
            val cookieAuth = CookieAuthProbe.evaluateCookieHeader(cookies)
            if (isMuse) {
                ApprovalBridge.rescan(view)
                probePageState(view, accountId, profile, attempt = 0)
            } else {
                emitAuthState(accountId, AuthSignal.evaluate(cookieAuth, null))
            }
        }
    }

    private fun buildChromeClient(
        accountId: String,
        profile: Profile,
        parent: WebView,
        spoofConfig: SpoofConfig,
    ): WebChromeClient = object : WebChromeClient() {
        override fun onConsoleMessage(msg: ConsoleMessage): Boolean {
            val level = msg.messageLevel()
            if (level == ConsoleMessage.MessageLevel.ERROR || level == ConsoleMessage.MessageLevel.WARNING) {
                val source = msg.sourceId()
                val sourcePath = WebDiagRedactor.redactedUrlOf(source)
                diagnosticsStore.record(
                    accountId,
                    WebDiagEvent(
                        kind = WebDiagKind.CONSOLE_ERROR,
                        atMs = System.currentTimeMillis(),
                        host = WebDiagRedactor.hostOf(source),
                        detail = WebDiagRedactor.consoleCategory(msg.message()),
                        callbackSource = "console.error",
                        resourceType = "console",
                        consoleLevel = level.name,
                        sourcePath = sourcePath,
                        redactedUrl = sourcePath,
                        lineNumber = msg.lineNumber(),
                    ),
                )
            }
            return true
        }
        override fun onPermissionRequest(request: PermissionRequest) {
            val resources = runCatching { request.resources.orEmpty().sorted().joinToString(",") }.getOrDefault("")
            diagnosticsStore.record(
                accountId,
                WebDiagEvent(
                    kind = WebDiagKind.PERMISSION_DENIED,
                    atMs = System.currentTimeMillis(),
                    host = WebDiagRedactor.hostOf(parent.url),
                    detail = resources.ifBlank { "unknown" },
                    callbackSource = "onPermissionRequest",
                    resourceType = "permission",
                    errorSymbol = "PERMISSION_DENIED",
                    redactedUrl = WebDiagRedactor.redactedUrlOf(parent.url),
                ),
            )
            try { request.deny() } catch (_: Exception) {}
        }
        override fun onProgressChanged(view: WebView, newProgress: Int) {
            _loadingProgress.value = _loadingProgress.value.toMutableMap().apply { put(accountId, newProgress) }
        }
        override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean =
            onFileChooser?.invoke(callback, params) ?: false
        override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
            val temp = WebView(view.context).apply {
                configureDefaults(this, spoofConfig)
                if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                    WebViewCompat.setProfile(this, profile.name)
                    try { profile.cookieManager.setAcceptThirdPartyCookies(this, true) } catch (_: Exception) {}
                }
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(popup: WebView, req: WebResourceRequest): Boolean {
                        val targetUrl = req.url.toString()
                        if (!targetUrl.startsWith("http://") && !targetUrl.startsWith("https://")) { popup.destroy(); return true }
                        when (val target = PopupPolicy.classify(targetUrl)) {
                            LinkTarget.INTERNAL -> parent.loadUrl(targetUrl)
                            LinkTarget.GOOGLE_SSO, LinkTarget.EXTERNAL -> onExternalUrl?.invoke(accountId, target, targetUrl)
                        }
                        popup.destroy()
                        return true
                    }
                }
            }
            (resultMsg.obj as? WebView.WebViewTransport)?.webView = temp
            resultMsg.sendToTarget()
            return true
        }
    }

    private fun emitAuthState(accountId: String, state: AuthState) {
        if (lastAuthStates[accountId] == state) return
        lastAuthStates[accountId] = state
        onAuthState?.invoke(accountId, state)
    }

    @UiThread
    fun resyncAvatar(accountId: String): Boolean {
        if (entries[accountId] == null) return false
        mainHandler.post {
            val entry = entries[accountId] ?: return@post
            val profile = ProfileStore.getInstance().getOrCreateProfile(entry.profileKey)
            probePageState(entry.webView, accountId, profile, attempt = 0, forceAvatar = true)
        }
        return true
    }

    private fun metaFromAccount(account: AccountEntity): AvatarMeta = AvatarMeta(
        hasValidLocalFile = avatarFileStore.exists(account.id),
        source = parseAvatarSource(account.avatarSource),
        sourceUrl = account.avatarSourceUrl,
        fetchedAtMs = account.avatarFetchedAtMs,
        failedAtMs = account.avatarFetchFailedAtMs,
        failureCount = account.avatarFailureCount,
    )

    private fun parseAvatarSource(raw: String?): AvatarSource =
        runCatching { AvatarSource.valueOf(raw ?: "NONE") }.getOrDefault(AvatarSource.NONE)

    private fun decodeDataUrl(dataUrl: String): ByteArray? {
        if (!dataUrl.startsWith("data:image/")) return null
        val marker = ";base64,"
        val idx = dataUrl.indexOf(marker)
        if (idx < 0) return null
        val payload = dataUrl.substring(idx + marker.length)
        return runCatching { Base64.decode(payload, Base64.DEFAULT) }.getOrNull()
    }

    private fun probePageState(view: WebView, accountId: String, profile: Profile, attempt: Int, forceAvatar: Boolean = false) {
        val cookies = profile.cookieManager.getCookie("https://muse.ai")
        val cookieAuth = CookieAuthProbe.evaluateCookieHeader(cookies)
        view.evaluateJavascript(AuthProbeScript.build()) { authRaw ->
            val obj = parseJsJsonObject(authRaw)
            val signals = obj?.let {
                PageSignals(
                    hasLoginPane = it.optBoolean("login"),
                    hasChatComposer = it.optBoolean("chat"),
                )
            }
            val auth = AuthSignal.evaluate(cookieAuth, signals)
            emitAuthState(accountId, auth)
            if (auth == AuthState.LOGGED_IN) {
                maybeRefreshQuota(view, accountId, view.url.orEmpty(), force = false)
            }
            fun scheduleRetry(avatarCaptured: Boolean, probeAvatar: Boolean) {
                if (PageProbePolicy.shouldRetry(attempt, auth, avatarCaptured, probeAvatar)) {
                    mainHandler.postDelayed({
                        if (entries[accountId]?.webView === view) {
                            probePageState(view, accountId, profile, attempt + 1)
                        }
                    }, PageProbePolicy.RETRY_DELAY_MS)
                }
            }
            val meta = avatarMeta[accountId] ?: AvatarMeta(
                hasValidLocalFile = avatarFileStore.exists(accountId),
                source = AvatarSource.NONE,
                sourceUrl = null,
                fetchedAtMs = null,
                failedAtMs = null,
                failureCount = 0,
            )
            val shouldProbeAvatar = auth == AuthState.LOGGED_IN && AvatarCachePolicy.shouldFetchAvatar(
                hasValidLocalFile = meta.hasValidLocalFile,
                source = meta.source,
                sourceUrl = meta.sourceUrl,
                fetchedAtMs = meta.fetchedAtMs,
                failedAtMs = meta.failedAtMs,
                failureCount = meta.failureCount,
                nowMs = clock.millis(),
                forceManual = forceAvatar,
            )
            if (!shouldProbeAvatar) {
                scheduleRetry(avatarCaptured = true, probeAvatar = false)
                return@evaluateJavascript
            }
            view.evaluateJavascript(AvatarProbeScript.build()) { avatarRaw ->
                val data = parseJsJsonObject(avatarRaw)?.optString("avatar").orEmpty()
                val captured = data.startsWith("data:image/")
                var valid = false
                if (captured) {
                    val bytes = decodeDataUrl(data)
                    val localPath = bytes?.let { avatarFileStore.writeIfValid(accountId, it) }
                    if (localPath != null) {
                        valid = true
                        val now = clock.millis()
                        val sourceUrl = view.url.orEmpty().takeIf { it.startsWith("https://") } ?: meta.sourceUrl
                        avatarMeta[accountId] = meta.copy(
                            hasValidLocalFile = true,
                            source = AvatarSource.MUSE,
                            sourceUrl = sourceUrl,
                            fetchedAtMs = now,
                            failedAtMs = null,
                            failureCount = 0,
                        )
                        onAvatarSuccess?.invoke(accountId, localPath, sourceUrl, AvatarSource.MUSE.name, now)
                    }
                }
                if (!valid) {
                    val now = clock.millis()
                    val count = meta.failureCount + 1
                    avatarMeta[accountId] = meta.copy(failedAtMs = now, failureCount = count)
                    onAvatarFailure?.invoke(accountId, now, count)
                }
                scheduleRetry(avatarCaptured = valid, probeAvatar = false)
            }
        }
    }

    private fun maybeRefreshQuota(view: WebView, accountId: String, currentUrl: String, force: Boolean) {
        val now = clock.millis()
        val last = lastQuotaProbeAt[accountId] ?: 0L
        if (!force && now - last < AUTO_QUOTA_REFRESH_COOLDOWN_MS) return
        val entry = entries[accountId]
        val guard = QuotaProbeGuard.canProbe(
            isWarm = entry?.webView === view,
            isSleeping = false,
            isVoiceCallActive = entry?.state?.isVoiceCallActive == true,
            isStreamingReply = entry?.state?.isStreamingReply == true,
            isDownloading = entry?.state?.isDownloading == true,
            currentUrl = currentUrl,
        )
        if (guard is QuotaRefreshResult.Requested) {
            lastQuotaProbeAt[accountId] = now
            evaluateQuotaScript(view, accountId, currentUrl)
        }
    }

    private fun evaluateQuotaScript(view: WebView, accountId: String, currentUrl: String) {
        evaluateServerActionQuota(view, accountId, currentUrl, poll = 0)
    }

    private fun evaluateServerActionQuota(view: WebView, accountId: String, currentUrl: String, poll: Int) {
        if (entries[accountId]?.webView !== view) return
        view.evaluateJavascript(QuotaUsageProbeScript.buildServerActionProbe()) { raw ->
            val obj = parseJsJsonObject(raw)
            if (obj == null) {
                recordQuotaDiagnostic(
                    QuotaProbeDiagnostic(accountId, "rsc_action", "failed", "js_error", lastReadAtMs = clock.millis()),
                )
                return@evaluateJavascript
            }
            if (obj.optBoolean("pending")) {
                if (poll < MAX_QUOTA_POLLS &&
                    entries[accountId]?.webView === view &&
                    view.url.orEmpty() == currentUrl
                ) {
                    mainHandler.postDelayed({
                        if (entries[accountId]?.webView === view && view.url.orEmpty() == currentUrl) {
                            evaluateServerActionQuota(view, accountId, currentUrl, poll + 1)
                        }
                    }, QUOTA_POLL_INTERVAL_MS)
                } else if (poll >= MAX_QUOTA_POLLS) {
                    view.evaluateJavascript(
                        "if(window.__mhQuota){window.__mhQuota.running=false;window.__mhQuota.result=null;window.__mhQuota.runId=(window.__mhQuota.runId||0)+1;}",
                        null,
                    )
                    recordQuotaDiagnostic(
                        QuotaProbeDiagnostic(accountId, "rsc_action", "failed", "poll_timeout", lastReadAtMs = clock.millis()),
                    )
                }
                return@evaluateJavascript
            }
            if (obj.optBoolean("ok")) {
                val topupBalanceMatched = obj.has("topupBalance") && !obj.isNull("topupBalance")
                val topupTotalMatched = obj.has("topupTotal") && !obj.isNull("topupTotal")
                val topupRowMatched = obj.has("topupRowValueLabel") && !obj.isNull("topupRowValueLabel")
                val extraValueMatched = obj.has("extraValue") && !obj.isNull("extraValue")
                val bonusMatched = topupBalanceMatched || topupRowMatched || extraValueMatched
                val matched = listOf(
                    "planUsedPercent" to (obj.has("planUsedPercent") && !obj.isNull("planUsedPercent")),
                    "unlimited" to obj.optBoolean("unlimited"),
                    "depleted" to obj.optBoolean("depleted"),
                    "resetAtEpochRaw" to (obj.has("resetAtEpochRaw") && !obj.isNull("resetAtEpochRaw")),
                    "topupBalance" to topupBalanceMatched,
                    "topupTotal" to topupTotalMatched,
                    "topupRowValueLabel" to topupRowMatched,
                ).filter { it.second }.map { it.first }
                val unmatchedKeys = if (bonusMatched) emptyList() else {
                    val array = obj.optJSONArray("candidateKeys")
                    buildList {
                        if (array != null) {
                            for (i in 0 until array.length()) {
                                array.optString(i).takeIf { it.isNotBlank() }?.let { add(it) }
                            }
                        }
                    }
                }
                recordQuotaDiagnostic(
                    QuotaProbeDiagnostic(
                        accountId = accountId,
                        sourceType = "rsc_action",
                        status = "ok",
                        stage = "matched_fields",
                        matchedFields = matched,
                        unmatchedFields = listOf("planUsedPercent", "resetAtEpochRaw", "topupBalance", "topupRowValueLabel").filter { it !in matched },
                        unmatchedKeys = unmatchedKeys,
                        lastReadAtMs = clock.millis(),
                    ),
                )
                onQuotaRawPayload?.invoke(
                    accountId,
                    QuotaRawPayload(
                        rawJson = obj.toString(),
                        originUrl = currentUrl,
                        capturedAtMs = clock.millis(),
                    ),
                )
                if (!bonusMatched) {
                    evaluatePassiveQuotaScript(view, accountId, currentUrl)
                }
                return@evaluateJavascript
            }
            val stage = obj.optString("stage").ifBlank { "js_error" }
            val httpStatus = if (obj.has("httpStatus") && !obj.isNull("httpStatus")) obj.optInt("httpStatus") else null
            recordQuotaDiagnostic(
                QuotaProbeDiagnostic(
                    accountId = accountId,
                    sourceType = "rsc_action",
                    status = "failed",
                    stage = stage,
                    httpStatus = httpStatus,
                    lastReadAtMs = clock.millis(),
                ),
            )
            if (stage == "action_not_found" || stage == "rsc_no_usage") {
                evaluatePassiveQuotaScript(view, accountId, currentUrl)
            }
        }
    }

    private fun evaluatePassiveQuotaScript(view: WebView, accountId: String, currentUrl: String) {
        val callback = onQuotaRawPayload
        view.evaluateJavascript(QuotaUsageProbeScript.build(quotaProbeSelectors)) { raw ->
            val obj = parseJsJsonObject(raw)
            if (obj == null) {
                recordQuotaDiagnostic(
                    QuotaProbeDiagnostic(accountId, "passive_dom", "failed", "parse_empty", lastReadAtMs = clock.millis()),
                )
                return@evaluateJavascript
            }
            recordQuotaDiagnostic(
                QuotaProbeDiagnostic(
                    accountId = accountId,
                    sourceType = "passive_dom",
                    status = "ok",
                    stage = "matched_fields",
                    matchedFields = obj.keys().asSequence().toList(),
                    lastReadAtMs = clock.millis(),
                ),
            )
            callback?.invoke(
                accountId,
                QuotaRawPayload(
                    rawJson = obj.toString(),
                    originUrl = currentUrl,
                    capturedAtMs = clock.millis(),
                ),
            )
        }
    }

    private fun recordQuotaDiagnostic(diagnostic: QuotaProbeDiagnostic) {
        diagnosticsStore.record(
            diagnostic.accountId,
            WebDiagEvent(
                kind = WebDiagKind.QUOTA_PROBE,
                atMs = diagnostic.lastReadAtMs,
                host = "muse.ai",
                detail = diagnostic.toDetail(),
                callbackSource = "quota_probe",
                resourceType = diagnostic.sourceType,
                errorSymbol = diagnostic.stage,
            ),
        )
    }

    private fun parseJsJsonObject(raw: String?): JSONObject? {
        if (raw.isNullOrBlank() || raw == "null") return null
        return runCatching {
            when (val value = JSONTokener(raw).nextValue()) {
                is JSONObject -> value
                is String -> JSONObject(value)
                else -> null
            }
        }.getOrNull()
    }

    private fun updateDownloadCount(accountId: String, count: Int) {
        mainHandler.post {
            entries[accountId]?.let { e ->
                e.activeDownloads = count
                e.state = e.state.copy(isDownloading = count > 0)
            }
        }
    }

    private fun publishWarmIds() { _warmAccountIds.value = entries.keys.toSet() }

    private fun computeBudget(): PoolBudget {
        val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo().also(am::getMemoryInfo)
        return WebViewPoolPolicy.recommendedBudget(info.totalMem)
    }

    private fun flushCookies(webView: WebView) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            WebViewCompat.getProfile(webView).cookieManager.flush()
        }
    }

    private fun configureDefaults(webView: WebView, spoofConfig: SpoofConfig) {
        val s = webView.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.databaseEnabled = true
        s.allowFileAccess = false
        s.allowContentAccess = true
        s.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        s.setSupportMultipleWindows(true)
        s.javaScriptCanOpenWindowsAutomatically = true
        s.mediaPlaybackRequiresUserGesture = false
        s.userAgentString = if (spoofConfig.enabled) {
            spoofConfig.userAgent.replace("; wv", "")
        } else {
            s.userAgentString.replace("; wv", "")
        }
    }

    private fun applyDarkening(webView: WebView, isDark: Boolean) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(webView.settings, WebViewTheme.algorithmicDarkeningAllowed(isDark))
        }
    }

    private fun saveSnapshot(accountId: String, webView: WebView) {
        val u = webView.url.orEmpty()
        if (!u.startsWith("https://")) return
        val bundle = Bundle()
        if (WebViewFeature.isFeatureSupported(WebViewFeature.SAVE_STATE)) {
            WebViewCompat.saveState(webView, bundle, MAX_SNAPSHOT_BYTES, false)
        } else {
            webView.saveState(bundle)
        }
        if (bundle.isEmpty) return
        val parcel = Parcel.obtain()
        val tmp = File(stateDir, "$accountId.tmp")
        val target = File(stateDir, "$accountId.bin")
        runCatching {
            parcel.writeBundle(bundle)
            val bytes = parcel.marshall()
            if (bytes.size <= MAX_SNAPSHOT_BYTES) {
                FileOutputStream(tmp).use { it.write(bytes); it.fd.sync() }
                if (!tmp.renameTo(target)) { target.delete(); tmp.renameTo(target) }
            }
        }.onFailure { tmp.delete() }
        parcel.recycle()
    }

    private fun restoreSnapshot(accountId: String, webView: WebView): Boolean {
        val file = File(stateDir, "$accountId.bin")
        if (!file.exists()) return false
        val parcel = Parcel.obtain()
        return try {
            val bytes = file.readBytes()
            parcel.unmarshall(bytes, 0, bytes.size)
            parcel.setDataPosition(0)
            val bundle = parcel.readBundle(appContext.classLoader) ?: return false
            webView.restoreState(bundle) != null
        } catch (_: Exception) { false } finally { parcel.recycle() }
    }

    private companion object {
        const val MAX_SNAPSHOT_BYTES = 512 * 1024
        const val QUOTA_POLL_INTERVAL_MS = 500L
        const val MAX_QUOTA_POLLS = 30
        const val AUTO_QUOTA_REFRESH_COOLDOWN_MS = 2 * 60 * 1000L
    }
}
