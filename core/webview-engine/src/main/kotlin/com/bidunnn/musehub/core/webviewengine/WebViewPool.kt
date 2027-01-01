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
import android.view.ViewGroup
import android.webkit.ConsoleMessage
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
) {
    private data class Entry(
        val accountId: String,
        val profileKey: String,
        val wrapper: MutableContextWrapper,
        val webView: WebView,
        var state: WarmSlotState,
        var activeDownloads: Int = 0,
        var isWatched: Boolean = false,
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private val entries = linkedMapOf<String, Entry>()
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val regionRegistry = SupportedRegionRegistry.loadBundled()
    private val json = Json { ignoreUnknownKeys = true }
    private val lastAuthStates = mutableMapOf<String, AuthState>()
    private val lastAvatarUrls = mutableMapOf<String, String>()
    private val stateDir: File get() = File(appContext.noBackupFilesDir, "webstate").also { it.mkdirs() }

    private val _warmAccountIds = MutableStateFlow<Set<String>>(emptySet())
    val warmAccountIds: StateFlow<Set<String>> = _warmAccountIds.asStateFlow()

    private val _loadingProgress = MutableStateFlow<Map<String, Int>>(emptyMap())
    val loadingProgress: StateFlow<Map<String, Int>> = _loadingProgress.asStateFlow()

    private val _pageErrors = MutableStateFlow<Map<String, String?>>(emptyMap())
    val pageErrors: StateFlow<Map<String, String?>> = _pageErrors.asStateFlow()

    private val tunnelVerifiedByAccount = mutableMapOf<String, Boolean>()

    private val _currentUrls = MutableStateFlow<Map<String, String>>(emptyMap())
    val currentUrls: StateFlow<Map<String, String>> = _currentUrls.asStateFlow()

    var onUrlChanged: ((accountId: String, url: String) -> Unit)? = null
    var onAuthState: ((accountId: String, state: AuthState) -> Unit)? = null
    var onAvatar: ((accountId: String, dataUrl: String) -> Unit)? = null
    var onExternalUrl: ((accountId: String, target: LinkTarget, url: String) -> Unit)? = null
    var onGoogleSsoBlocked: ((accountId: String, url: String) -> Unit)? = null
    var onDownloadComplete: ((accountId: String, record: DownloadRecordEntity) -> Unit)? = null
    var onDownloadError: ((accountId: String, message: String) -> Unit)? = null
    var onFileChooser: ((ValueCallback<Array<Uri>>, WebChromeClient.FileChooserParams) -> Boolean)? = null
    var shouldBlockEgress: ((accountId: String) -> Boolean)? = null
    var onApprovalCard: ((ApprovalRequest) -> Unit)? = null
    var onApprovalCardGone: ((accountId: String, approvalId: String) -> Unit)? = null
    var onApprovalBanner: ((accountId: String, label: String) -> Unit)? = null
    var quotaProbeSelectors: QuotaProbeSelectors = QuotaProbeSelectors()
    var onQuotaRawPayload: ((accountId: String, payload: QuotaRawPayload) -> Unit)? = null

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
        entries[account.id]?.let { existing ->
            (existing.webView.parent as? ViewGroup)?.removeView(existing.webView)
            existing.wrapper.baseContext = hostContext
            existing.webView.setBackgroundColor(canvasColorInt)
            applyDarkening(existing.webView, isDark)
            existing.webView.onResume()
            existing.webView.resumeTimers()
            existing.state = existing.state.copy(isVisible = true, lastUsedEpochMs = now, isPinnedKeepAlive = account.isPinnedKeepAlive)
            return existing.webView
        }
        if ((appContext.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            WebView.setWebContentsDebuggingEnabled(true)
        }
        val wrapper = MutableContextWrapper(hostContext)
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
        webView.webChromeClient = buildChromeClient(account.id, profile, webView)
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
        mainHandler.post {
            val entry = entries[accountId]
            if (entry == null) onResult(false) else ApprovalBridge.executeDecision(entry.webView, approvalId, button, onResult)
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
            evaluateQuotaScript(entry.webView, accountId, currentUrl)
        }
        return check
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
        lastAvatarUrls.remove(accountId)
        saveSnapshot(accountId, entry.webView)
        flushCookies(entry.webView)
        entry.webView.destroy()
        publishWarmIds()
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
                diagnosticsStore.record(
                    accountId,
                    WebDiagEvent(WebDiagKind.BLOCKED_EGRESS, System.currentTimeMillis(), WebDiagRedactor.hostOf(url), ""),
                )
                return WebResourceResponse("text/plain", "UTF-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)))
            }
            return null
        }
        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
            handler.cancel()
            val host = WebDiagRedactor.hostOf(error.url)
            diagnosticsStore.record(accountId, WebDiagEvent(WebDiagKind.SSL_ERROR, System.currentTimeMillis(), host, ""))
            _pageErrors.value = _pageErrors.value.toMutableMap().apply {
                put(accountId, "SSL error on $host — enable WARP/VPN")
            }
        }
        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
            diagnosticsStore.record(
                accountId,
                WebDiagEvent(
                    WebDiagKind.HTTP_ERROR,
                    System.currentTimeMillis(),
                    WebDiagRedactor.hostOf(request.url.toString()),
                    "HTTP ${errorResponse.statusCode}",
                ),
            )
            if (request.isForMainFrame && errorResponse.statusCode >= 400) {
                _pageErrors.value = _pageErrors.value.toMutableMap().apply {
                    put(accountId, "HTTP ${errorResponse.statusCode} on ${request.url.host}")
                }
            }
        }
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            _pageErrors.value = _pageErrors.value.toMutableMap().apply {
                put(accountId, "WebView renderer stopped — tap Reload")
            }
            sleep(accountId)
            return true
        }
        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            _pageErrors.value = _pageErrors.value.toMutableMap().apply { remove(accountId) }
            _currentUrls.value = _currentUrls.value.toMutableMap().apply { put(accountId, url) }
        }
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val url = request.url.toString()
            if (!url.startsWith("http://") && !url.startsWith("https://")) return true
            return when (val target = PopupPolicy.classify(url)) {
                LinkTarget.INTERNAL -> false
                LinkTarget.GOOGLE_SSO, LinkTarget.EXTERNAL -> { onExternalUrl?.invoke(accountId, target, url); true }
            }
        }
        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            val desc = error.description?.toString().orEmpty()
            diagnosticsStore.record(
                accountId,
                WebDiagEvent(
                    WebDiagKind.NET_ERROR,
                    System.currentTimeMillis(),
                    WebDiagRedactor.hostOf(request.url.toString()),
                    WebDiagRedactor.netErrorDetail(error.errorCode, desc),
                ),
            )
            if (!request.isForMainFrame) return
            if (GoogleSsoDetector.isDisallowedUserAgentError(desc)) {
                onGoogleSsoBlocked?.invoke(accountId, request.url.toString())
                return
            }
            if (error.errorCode != WebViewClient.ERROR_UNKNOWN && desc.isNotBlank()) {
                _pageErrors.value = _pageErrors.value.toMutableMap().apply { put(accountId, desc) }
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

    private fun buildChromeClient(accountId: String, profile: Profile, parent: WebView): WebChromeClient = object : WebChromeClient() {
        override fun onConsoleMessage(msg: ConsoleMessage): Boolean {
            val level = msg.messageLevel()
            if (level == ConsoleMessage.MessageLevel.ERROR || level == ConsoleMessage.MessageLevel.WARNING) {
                diagnosticsStore.record(
                    accountId,
                    WebDiagEvent(
                        WebDiagKind.CONSOLE_ERROR,
                        System.currentTimeMillis(),
                        WebDiagRedactor.hostOf(msg.sourceId()),
                        WebDiagRedactor.consoleCategory(msg.message()),
                    ),
                )
            }
            return true
        }
        override fun onProgressChanged(view: WebView, newProgress: Int) {
            _loadingProgress.value = _loadingProgress.value.toMutableMap().apply { put(accountId, newProgress) }
        }
        override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean =
            onFileChooser?.invoke(callback, params) ?: false
        override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
            val temp = WebView(view.context).apply {
                if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                    WebViewCompat.setProfile(this, profile.name)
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

    private fun probePageState(view: WebView, accountId: String, profile: Profile, attempt: Int) {
        val cookies = profile.cookieManager.getCookie("https://muse.ai")
        val cookieAuth = CookieAuthProbe.evaluateCookieHeader(cookies)
        view.evaluateJavascript(AvatarProbeScript.build()) { avatarRaw ->
            val data = parseJsJsonObject(avatarRaw)?.optString("avatar").orEmpty()
            val avatarCaptured = data.startsWith("data:image/")
            if (avatarCaptured && lastAvatarUrls[accountId] != data) {
                lastAvatarUrls[accountId] = data
                onAvatar?.invoke(accountId, data)
            }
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
                    val entry = entries[accountId]
                    val currentUrl = view.url.orEmpty()
                    val guard = QuotaProbeGuard.canProbe(
                        isWarm = entry?.webView === view,
                        isSleeping = false,
                        isVoiceCallActive = entry?.state?.isVoiceCallActive == true,
                        isStreamingReply = entry?.state?.isStreamingReply == true,
                        isDownloading = entry?.state?.isDownloading == true,
                        currentUrl = currentUrl,
                    )
                    if (guard is QuotaRefreshResult.Requested) {
                        evaluateQuotaScript(view, accountId, currentUrl)
                    }
                }
                if (PageProbePolicy.shouldRetry(attempt, auth, avatarCaptured)) {
                    mainHandler.postDelayed({
                        if (entries[accountId]?.webView === view) {
                            probePageState(view, accountId, profile, attempt + 1)
                        }
                    }, PageProbePolicy.RETRY_DELAY_MS)
                }
            }
        }
    }

    private fun evaluateQuotaScript(view: WebView, accountId: String, currentUrl: String) {
        val callback = onQuotaRawPayload ?: return
        view.evaluateJavascript(QuotaUsageProbeScript.build(quotaProbeSelectors)) { raw ->
            val obj = parseJsJsonObject(raw) ?: return@evaluateJavascript
            callback.invoke(
                accountId,
                QuotaRawPayload(
                    rawJson = obj.toString(),
                    originUrl = currentUrl,
                    capturedAtMs = clock.millis(),
                ),
            )
        }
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

    private companion object { const val MAX_SNAPSHOT_BYTES = 512 * 1024 }
}
