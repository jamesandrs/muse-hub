package com.bidunnn.musehub.core.webviewengine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuotaUsageProbeScriptTest {

    @Test
    fun defaultScriptIsOriginGatedReadOnlyAndUsesPluggableHook() {
        val js = QuotaUsageProbeScript.build()
        assertTrue(js.contains("location.hostname==='muse.ai'||location.hostname.endsWith('.muse.ai')"))
        assertFalse(js.contains("location.origin!=='https://muse.ai'"))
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

    @Test
    fun serverActionProbeUsesRscContractAndLeaksNoSecrets() {
        val js = QuotaUsageProbeScript.buildServerActionProbe()
        assertTrue(js.contains("fetchSubscriptionAction"))
        assertTrue(js.contains("preloadHatchSettingsData"))
        assertTrue(js.contains("text/x-component"))
        assertTrue(js.contains("Next-Action"))
        assertTrue(js.contains("/api/auth/check"))
        assertTrue(js.contains("__mhQuota"))
        assertTrue(js.contains("pending:true"))
        assertTrue(js.contains("TURBOPACK.push"))
        assertTrue(js.contains("rsc_action"))
        assertTrue(js.contains("action_not_found"))
        assertFalse(js.contains("document.cookie"))
        assertFalse(js.contains("localStorage"))
        assertFalse(js.contains("Authorization"))
        assertTrue(js.contains("js_timeout"))
        assertTrue(js.contains("runId"))
        assertTrue(js.contains("watchdog"))
        assertTrue(js.contains("clearTimeout(watchdog)"))
    }

    @Test
    fun passiveResetPrefersIsoValidDataResetAtOverNonIsoDatetime() {
        val js = QuotaUsageProbeScript.build(QuotaProbeSelectors(resetAttrSelectors = listOf("[data-reset-at]")))
        assertTrue(js.contains("data-reset-at"))
        assertTrue(js.contains("datetime"))
        assertTrue(js.contains("(Z|[+-]\\d{2}:\\d{2})"))
    }

    @Test
    fun serverActionProbeReadsSubscriptionSiblingTopupFieldsAndCandidateKeyTypes() {
        val js = QuotaUsageProbeScript.buildServerActionProbe()
        assertTrue(js.contains("sub.topupBalance"))
        assertTrue(js.contains("sub.topupTotal"))
        assertTrue(js.contains("topupRowValueLabel"))
        assertTrue(js.contains("topupNeverExpires"))
        assertTrue(js.contains("topup_row_value_label"))
        assertTrue(js.contains("topup_row_label"))
        assertTrue(js.contains("candidateKeys"))
        assertTrue(js.contains("usageRowLabel"))
        assertFalse(js.contains("document.cookie"))
        assertFalse(js.contains("localStorage"))
        assertFalse(js.contains("Authorization"))
    }

    @Test
    fun passiveProbeParsesAdditionalTokensDomBlockWithoutSelectors() {
        val js = QuotaUsageProbeScript.build()
        assertTrue(js.contains("Additional tokens"))
        assertTrue(js.contains("Never expires"))
        assertTrue(js.contains("tokens left"))
        assertTrue(js.contains("bonusPercentRemaining"))
        assertTrue(js.contains("bonusNeverExpires"))
        assertTrue(js.contains("bonusLeftText"))
    }
}
