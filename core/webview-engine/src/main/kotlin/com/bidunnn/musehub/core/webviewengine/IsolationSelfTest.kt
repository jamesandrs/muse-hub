package com.bidunnn.musehub.core.webviewengine

import androidx.annotation.UiThread
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewFeature
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

data class IsolationTestReport(
    val multiProfileSupported: Boolean,
    val deleteBrowsingDataSupported: Boolean,
    val distinctNames: Boolean,
    val distinctCookieManagers: Boolean,
    val noCookieLeakage: Boolean,
) {
    val passed: Boolean
        get() = multiProfileSupported && distinctNames && distinctCookieManagers && noCookieLeakage
}

object IsolationSelfTest {
    @UiThread
    suspend fun run(): IsolationTestReport {
        val multi = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
        val delData = WebViewFeature.isFeatureSupported(WebViewFeature.DELETE_BROWSING_DATA)
        if (!multi) return IsolationTestReport(false, delData, false, false, false)
        val store = ProfileStore.getInstance()
        val keyA = "_mh_selftest_a"
        val keyB = "_mh_selftest_b"
        val pA = store.getOrCreateProfile(keyA)
        val pB = store.getOrCreateProfile(keyB)
        val cmA = pA.cookieManager
        val cmB = pB.cookieManager
        val probeUrl = "https://selftest.musehub.invalid"
        suspendCancellableCoroutine { cont ->
            cmA.setCookie(probeUrl, "mh_probe=alpha; Path=/") { cont.resume(Unit) }
        }
        val leaked = cmB.getCookie(probeUrl).orEmpty().contains("alpha")
        suspendCancellableCoroutine { cont ->
            cmA.removeAllCookies { cont.resume(Unit) }
        }
        cmA.flush()
        try { store.deleteProfile(keyA) } catch (_: Exception) {}
        try { store.deleteProfile(keyB) } catch (_: Exception) {}
        return IsolationTestReport(
            multiProfileSupported = true,
            deleteBrowsingDataSupported = delData,
            distinctNames = pA.name != pB.name,
            distinctCookieManagers = cmA !== cmB,
            noCookieLeakage = !leaked,
        )
    }
}
