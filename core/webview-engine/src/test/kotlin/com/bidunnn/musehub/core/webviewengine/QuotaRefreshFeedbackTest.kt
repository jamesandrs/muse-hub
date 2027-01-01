package com.bidunnn.musehub.core.webviewengine

import org.junit.Assert.assertEquals
import org.junit.Test

class QuotaRefreshFeedbackTest {
    @Test
    fun requestedRefreshProducesInlineSheetStatusInsteadOfBottomToast() {
        assertEquals(
            "Refreshing bidunnn0 quota — see Diagnostics if it fails",
            QuotaRefreshResult.Requested.inlineSheetStatus("bidunnn0"),
        )
    }

    @Test
    fun skippedRefreshSurfacesExplicitReasonInline() {
        val skipped = QuotaRefreshResult.Skipped("Account is sleeping — wake to refresh")
        assertEquals("Account is sleeping — wake to refresh", skipped.inlineSheetStatus("bidunnn0"))
    }
}
