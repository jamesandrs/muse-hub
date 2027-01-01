package com.bidunnn.musehub.core.automation

import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import androidx.annotation.UiThread
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

object ApprovalBridge {
    private val ALLOWED_ORIGINS = setOf("https://muse.ai", "https://*.muse.ai")
    private const val JS_OBJECT = "MuseApprovalBridge"
    private const val EXEC_TIMEOUT_MS = 4_000L
    private val json = Json
    private val pendingExec = ConcurrentHashMap<String, (ApprovalExecResult) -> Unit>()

    @UiThread
    fun attachBeforeFirstLoad(
        webView: WebView,
        accountId: String,
        isWatched: Boolean,
        appStateProvider: () -> Boolean,
        onCardDetected: (ApprovalRequest) -> Unit,
        onCardGone: (accountId: String, approvalId: String) -> Unit,
        onBannerDetected: (accountId: String, label: String) -> Unit,
        onSnapshot: (accountId: String, liveIds: Set<String>, hasBanner: Boolean, panelOpen: Boolean) -> Unit = { _, _, _, _ -> },
        onOpenerResult: (accountId: String, pendingSignal: String, pendingCount: Int) -> Unit = { _, _, _ -> },
        onOpenerClick: (accountId: String, diagnostic: AutoOpenClickDiagnostic) -> Unit = { _, _ -> },
    ) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return
        WebViewCompat.addWebMessageListener(webView, JS_OBJECT, ALLOWED_ORIGINS) { _, message, _, isMainFrame, _ ->
            if (!isMainFrame) return@addWebMessageListener
            val raw = message.data ?: return@addWebMessageListener
            val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return@addWebMessageListener
            when (obj.string("type")) {
                "banner" -> onBannerDetected(accountId, obj.string("label").orEmpty())
                "card" -> {
                    val appState = if (appStateProvider()) AppState.FOREGROUND else AppState.BACKGROUND
                    parseCardPayload(accountId, raw, appState)?.let(onCardDetected)
                }
                "card_gone" -> {
                    val id = obj.string("id")?.takeIf { it.isNotBlank() } ?: return@addWebMessageListener
                    onCardGone(accountId, id)
                }
                "snapshot" -> {
                    val liveIds = (obj["visibleIds"] as? JsonArray)?.mapNotNull { element ->
                        runCatching { element.jsonPrimitive.content }.getOrNull()
                    }?.toSet() ?: emptySet()
                    onSnapshot(accountId, liveIds, obj.bool("hasBanner"), obj.bool("panelOpen"))
                }
                "opener_result" -> {
                    val signal = obj.string("pendingSignal") ?: return@addWebMessageListener
                    val count = obj.int("pendingCount") ?: return@addWebMessageListener
                    onOpenerResult(accountId, signal, count)
                }
                "opener_click" -> {
                    onOpenerClick(
                        accountId,
                        AutoOpenClickDiagnostic(
                            controlTag = obj.string("controlTag").orEmpty(),
                            role = obj.string("role").orEmpty(),
                            matchedRule = obj.string("matchedRule").orEmpty(),
                            pendingSignal = obj.string("pendingSignal").orEmpty(),
                            insideDrawerOrNav = obj.bool("insideDrawerOrNav"),
                            cooldownState = obj.string("cooldownState").orEmpty(),
                        ),
                    )
                }
                "exec_result" -> {
                    val reqId = obj.string("reqId") ?: return@addWebMessageListener
                    val callback = pendingExec.remove(reqId) ?: return@addWebMessageListener
                    callback(ApprovalExecResult(obj.bool("ok"), obj.string("reason").orEmpty()))
                }
            }
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(webView, ApprovalWatcherScript.build(isWatched, accountId), ALLOWED_ORIGINS)
        }
    }

    internal fun parseCardPayload(
        accountId: String,
        raw: String,
        appState: AppState,
        nowMs: Long = System.currentTimeMillis(),
    ): ApprovalRequest? {
        val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
        val id = obj.string("id")?.takeIf { it.isNotBlank() } ?: return null
        val fields = HashMap<String, String>()
        (obj["fields"] as? JsonObject)?.forEach { (key, value) ->
            val text = runCatching { value.jsonPrimitive.content }.getOrNull() ?: return@forEach
            fields[key] = text
        }
        val title = obj.string("title").orEmpty()
        val fallbackSummary = obj.string("summary").orEmpty()
        val target = ApprovalTargetExtractor.extract(fields, title, fallbackSummary)
        val buttons = (obj["buttons"] as? JsonArray)?.mapNotNull { element ->
            runCatching { ButtonOption.valueOf(element.jsonPrimitive.content) }.getOrNull()
        }?.distinct() ?: emptyList()
        val labels = HashMap<ButtonOption, String>()
        (obj["buttonLabels"] as? JsonObject)?.forEach { (key, value) ->
            val option = runCatching { ButtonOption.valueOf(key) }.getOrNull() ?: return@forEach
            val label = runCatching { value.jsonPrimitive.content }.getOrNull() ?: return@forEach
            labels[option] = label
        }
        return ApprovalRequest(
            approvalId = id,
            accountId = accountId,
            category = target.category,
            targetHost = target.targetHost,
            summary = AuditSanitizer.sanitizeText(target.summary) ?: "",
            availableButtons = buttons,
            isCheckoutOrPurchase = target.isCheckoutOrPurchase || obj.bool("checkout"),
            isPermanentDelete = target.isPermanentDelete || obj.bool("del"),
            detectedAtMs = nowMs,
            toolAction = target.toolAction,
            repository = target.repository,
            branchRef = target.branchRef,
            targetPath = target.targetPath,
            matchStrategy = MatchStrategy.fromWire(obj.string("strategy").orEmpty()),
            buttonLabels = labels,
            triggerSource = TriggerSource.fromWire(obj.string("trigger").orEmpty()),
            appState = appState,
            visibilityState = obj.string("visibilityState") ?: "visible",
            queuePosition = obj.int("queuePosition"),
            queueTotal = obj.int("queueTotal"),
        )
    }

    @UiThread
    fun executeDecision(webView: WebView, approvalId: String, button: ButtonOption, onResult: (Boolean) -> Unit) {
        executeDecisionVerified(webView, approvalId, button) { result -> onResult(result.ok) }
    }

    @UiThread
    fun executeDecisionVerified(
        webView: WebView,
        approvalId: String,
        button: ButtonOption,
        onResult: (ApprovalExecResult) -> Unit,
    ) {
        val reqId = UUID.randomUUID().toString()
        pendingExec[reqId] = onResult
        val handler = Handler(Looper.getMainLooper())
        val timeout = Runnable {
            pendingExec.remove(reqId)?.invoke(ApprovalExecResult(false, "exec_timeout"))
        }
        handler.postDelayed(timeout, EXEC_TIMEOUT_MS)
        val idJs = json.encodeToString(approvalId)
        val btnJs = json.encodeToString(button.name)
        val reqJs = json.encodeToString(reqId)
        val js = "(function(){if(window.__mhExecuteApprovalAsync){window.__mhExecuteApprovalAsync($idJs,$btnJs,$reqJs);return \"async\";}return window.__mhExecuteApproval?String(window.__mhExecuteApproval($idJs,$btnJs)):\"missing\";})()"
        webView.evaluateJavascript(js) { raw ->
            val result = raw?.trim()?.trim('"').orEmpty()
            if (result == "async") return@evaluateJavascript
            handler.removeCallbacks(timeout)
            val callback = pendingExec.remove(reqId)
            when (result) {
                "true" -> callback?.invoke(ApprovalExecResult(true, "legacy_click"))
                "missing" -> callback?.invoke(ApprovalExecResult(false, "bridge_missing"))
                else -> callback?.invoke(ApprovalExecResult(false, "button_not_found"))
            }
        }
    }

    @UiThread
    fun rescan(webView: WebView) {
        webView.evaluateJavascript("window.__mhRescan && window.__mhRescan();", null)
    }

    @UiThread
    fun updateAutoApprove(webView: WebView, enabled: Boolean) {
        webView.evaluateJavascript("window.__mhSetAutoApprove && window.__mhSetAutoApprove($enabled);", null)
    }

    @UiThread
    fun updateWatched(webView: WebView, watched: Boolean) {
        webView.evaluateJavascript("window.__mhSetWatched && window.__mhSetWatched($watched);", null)
    }

    @UiThread
    fun heartbeat(webView: WebView) {
        webView.evaluateJavascript("window.__mhHeartbeat && window.__mhHeartbeat();", null)
    }

    @UiThread
    fun expandBanner(webView: WebView, label: String) {
        val lblJs = json.encodeToString(label)
        webView.evaluateJavascript("window.__mhExpandBanner && window.__mhExpandBanner($lblJs);", null)
    }

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.content

    private fun JsonObject.bool(key: String): Boolean =
        (this[key] as? JsonPrimitive)?.booleanOrNull ?: false

    private fun JsonObject.int(key: String): Int? =
        (this[key] as? JsonPrimitive)?.intOrNull
}
