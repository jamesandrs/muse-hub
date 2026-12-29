package com.bidunnn.musehub.core.webviewengine

import android.content.Context
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

data class WebViewCapabilities(
    val providerPackage: String?,
    val providerVersion: String?,
    val multiProfile: Boolean,
    val documentStartScript: Boolean,
    val proxyOverride: Boolean,
    val deleteBrowsingData: Boolean,
    val saveState: Boolean,
    val algorithmicDarkening: Boolean,
    val webMessageListener: Boolean,
) {
    companion object {
        fun probe(context: Context): WebViewCapabilities {
            val pkg = WebViewCompat.getCurrentWebViewPackage(context)
            return WebViewCapabilities(
                providerPackage = pkg?.packageName,
                providerVersion = pkg?.versionName,
                multiProfile = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE),
                documentStartScript = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT),
                proxyOverride = WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE),
                deleteBrowsingData = WebViewFeature.isFeatureSupported(WebViewFeature.DELETE_BROWSING_DATA),
                saveState = WebViewFeature.isFeatureSupported(WebViewFeature.SAVE_STATE),
                algorithmicDarkening = WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING),
                webMessageListener = WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER),
            )
        }
    }
}
