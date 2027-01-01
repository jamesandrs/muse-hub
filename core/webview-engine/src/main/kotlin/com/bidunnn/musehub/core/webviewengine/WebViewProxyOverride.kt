package com.bidunnn.musehub.core.webviewengine

import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WebViewProxyOverride @Inject constructor(
    private val diagnosticsStore: WebDiagnosticsStore,
) {
    @Volatile
    private var appliedRule: String? = null

    fun apply(rule: String?, onDone: (Boolean) -> Unit = {}) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
            record("proxy_override_unsupported", rule)
            onDone(false)
            return
        }
        if (rule == null) {
            if (appliedRule == null) {
                onDone(true)
                return
            }
            try {
                ProxyController.getInstance().clearProxyOverride({ it.run() }) {
                    appliedRule = null
                    onDone(true)
                }
            } catch (_: Exception) {
                record("proxy_override_clear_failed", appliedRule)
                onDone(false)
            }
            return
        }
        val cfg = ProxyConfig.Builder().addProxyRule(rule).removeImplicitRules().build()
        try {
            ProxyController.getInstance().setProxyOverride(cfg, { it.run() }) {
                appliedRule = rule
                onDone(true)
            }
        } catch (_: Exception) {
            record("proxy_override_failed", rule)
            onDone(false)
        }
    }

    private fun record(reason: String, rule: String?) {
        diagnosticsStore.record(
            WebDiagnosticsStore.PROXY_OVERRIDE_KEY,
            WebDiagEvent(
                kind = WebDiagKind.NET_ERROR,
                atMs = System.currentTimeMillis(),
                host = "local",
                detail = reason,
                callbackSource = "WebViewProxyOverride",
                errorSymbol = reason.uppercase(),
                redactedUrl = rule?.substringBefore("@")?.let { WebDiagRedactor.redactedUrlOf(it) },
            ),
        )
    }
}
