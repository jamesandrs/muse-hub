package com.bidunnn.musehub.core.webviewengine

import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WebViewProxyOverride @Inject constructor() {
    fun apply(rule: String?, onDone: (Boolean) -> Unit = {}) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
            onDone(false)
            return
        }
        if (rule == null) {
            ProxyController.getInstance().clearProxyOverride({ it.run() }) { onDone(true) }
        } else {
            val cfg = ProxyConfig.Builder().addProxyRule(rule).removeImplicitRules().build()
            ProxyController.getInstance().setProxyOverride(cfg, { it.run() }) { onDone(true) }
        }
    }
}
