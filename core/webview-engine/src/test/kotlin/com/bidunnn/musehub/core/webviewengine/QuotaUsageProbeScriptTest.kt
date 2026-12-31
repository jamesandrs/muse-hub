package com.bidunnn.musehub.core.webviewengine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuotaUsageProbeScriptTest {

    @Test
    fun defaultScriptIsOriginGatedReadOnlyAndUsesPluggableHook() {
        val js = QuotaUsageProbeScript.build()
        assertTrue(js.contains("if(location.origin!=='https://muse.ai')return null;"))
        assertTrue(js.contains("__MUSE_HUB_QUOTA_HOOK__"))
        assertFalse(js.contains("fetch("))
        assertFalse(js.contains("XMLHttpRequest"))
        assertFalse(js.contains("location.href="))
        assertFalse(js.contains("location.assign"))
        assertFalse(js.contains("location.replace"))
        assertFalse(js.contains(".click("))
    }

    @Test
    fun includesCustomPluggableSelectorsSafelyEscaped() {
        val js = QuotaUsageProbeScript.build(
            QuotaProbeSelectors(
                globalHookProperty = "__CUSTOM_QUOTA__",
                weeklyPercentSelectors = listOf("[data-testid=\"quota-pct\"]"),
                bonusTextSelectors = listOf("[data-testid=\"bonus-pool\"]"),
                resetAttrSelectors = listOf("[data-reset-at]"),
            ),
        )
        assertTrue(js.contains("__CUSTOM_QUOTA__"))
        assertTrue(js.contains("[data-testid=\\\"quota-pct\\\"]"))
        assertTrue(js.contains("[data-testid=\\\"bonus-pool\\\"]"))
        assertTrue(js.contains("[data-reset-at]"))
    }
}
