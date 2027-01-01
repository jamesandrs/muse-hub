package com.bidunnn.musehub.core.automation

import android.webkit.WebView
import androidx.annotation.UiThread
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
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
    private val json = Json

    @UiThread
    fun attachBeforeFirstLoad(
        webView: WebView,
        accountId: String,
        isWatched: Boolean,
        appStateProvider: () -> Boolean,
        onCardDetected: (ApprovalRequest) -> Unit,
        onCardGone: (accountId: String, approvalId: String) -> Unit,
        onBannerDetected: (accountId: String, label: String) -> Unit,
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
        val idJs = json.encodeToString(approvalId)
        val btnJs = json.encodeToString(button.name)
        webView.evaluateJavascript("window.__mhExecuteApproval && window.__mhExecuteApproval($idJs,$btnJs);") { raw ->
            onResult(raw != null && raw.trim() == "true")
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
