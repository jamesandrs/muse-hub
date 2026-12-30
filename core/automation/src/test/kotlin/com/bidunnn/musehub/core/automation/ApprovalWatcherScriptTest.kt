package com.bidunnn.musehub.core.automation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApprovalWatcherScriptTest {
    @Test fun buildsProtocolFirstWatcherWithoutCredentialCapture() {
        val js = ApprovalWatcherScript.build(isWatched = true)
        assertTrue(js.contains("hatch-inline-approval-card"))
        assertTrue(js.contains("data-hatch-approval-primary-action"))
        assertTrue(js.contains("MessageChannel"))
        assertTrue(js.contains("visibilityState"))
        assertTrue(js.contains("Approvals"))
        assertTrue(js.contains("Review"))
        assertTrue(js.contains("stripe"))
        assertFalse("Must never inspect password inputs", js.contains("input[type=password]"))
        assertFalse("Must never read password values", js.contains("type===\"password\""))

        val unwatched = ApprovalWatcherScript.build(isWatched = false)
        assertFalse("Must not override visibilityState when not watched", unwatched.contains("Object.defineProperty(document,\"visibilityState\""))
    }

    @Test fun recognizesActionButtonsAndExposesImmediateToggle() {
        val js = ApprovalWatcherScript.build(isWatched = true)
        assertTrue(js.contains("ACTION_ALLOW"))
        assertTrue(js.contains("NAV_ACTION"))
        assertTrue(js.contains("CONNECTOR_READ"))
        assertTrue(js.contains("__mhSetAutoApprove"))
        assertTrue(js.contains("允許"))
        assertTrue(js.contains("setuju"))
    }
}
