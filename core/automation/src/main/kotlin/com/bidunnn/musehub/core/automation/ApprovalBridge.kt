package com.bidunnn.musehub.core.automation

import android.webkit.WebView
import androidx.annotation.UiThread
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.bidunnn.musehub.core.database.ApprovalCategory
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.json.JSONObject

object ApprovalBridge {
    private val ALLOWED_ORIGINS = setOf("https://muse.ai", "https://*.muse.ai")
    private const val JS_OBJECT = "MuseApprovalBridge"
    private val json = Json

    @UiThread
    fun attachBeforeFirstLoad(
        webView: WebView,
        accountId: String,
        isWatched: Boolean,
        onCardDetected: (ApprovalRequest) -> Unit,
        onBannerDetected: (accountId: String, label: String) -> Unit,
    ) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return
        WebViewCompat.addWebMessageListener(webView, JS_OBJECT, ALLOWED_ORIGINS) { _, message, _, isMainFrame, _ ->
            if (!isMainFrame) return@addWebMessageListener
            val raw = message.data ?: return@addWebMessageListener
            val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return@addWebMessageListener
            when (obj.optString("type")) {
                "banner" -> onBannerDetected(accountId, obj.optString("label"))
                "card" -> {
                    val id = obj.optString("id").takeIf { it.isNotBlank() } ?: return@addWebMessageListener
                    val cat = runCatching { ApprovalCategory.valueOf(obj.optString("category")) }.getOrDefault(ApprovalCategory.ACTION)
                    val btnArr = obj.optJSONArray("buttons")
                    val buttons = buildList {
                        if (btnArr != null) {
                            for (i in 0 until btnArr.length()) {
                                runCatching { ButtonOption.valueOf(btnArr.getString(i)) }.getOrNull()?.let(::add)
                            }
                        }
                    }
                    onCardDetected(
                        ApprovalRequest(
                            approvalId = id,
                            accountId = accountId,
                            category = cat,
                            targetHost = obj.optString("host", "muse.ai"),
                            summary = obj.optString("summary"),
                            availableButtons = buttons.distinct(),
                            isCheckoutOrPurchase = obj.optBoolean("checkout", false),
                            isPermanentDelete = obj.optBoolean("del", false),
                            isUnopenedCard = obj.optBoolean("unopened", false),
                            detectedAtMs = System.currentTimeMillis(),
                        ),
                    )
                }
            }
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(webView, ApprovalWatcherScript.build(isWatched), ALLOWED_ORIGINS)
        }
    }

    @UiThread
    fun executeDecision(webView: WebView, approvalId: String, button: ButtonOption) {
        val idJs = json.encodeToString(approvalId)
        val btnJs = json.encodeToString(button.name)
        webView.evaluateJavascript("window.__mhExecuteApproval && window.__mhExecuteApproval($idJs,$btnJs);", null)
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
    fun expandBanner(webView: WebView, label: String) {
        val lblJs = json.encodeToString(label)
        webView.evaluateJavascript("window.__mhExpandBanner && window.__mhExpandBanner($lblJs);", null)
    }
}
