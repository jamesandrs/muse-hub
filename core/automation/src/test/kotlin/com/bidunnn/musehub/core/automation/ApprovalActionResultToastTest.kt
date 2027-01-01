package com.bidunnn.musehub.core.automation

import com.bidunnn.musehub.core.database.ApprovalDecision
import org.junit.Assert.assertEquals
import org.junit.Test

class ApprovalActionResultToastTest {
    @Test
    fun denyResultNeverReportsApproved() {
        assertEquals("Denied in chat", ApprovalActionResult.Executed("ap_1", ApprovalDecision.DENY).toastLabel())
        assertEquals("Approved in chat", ApprovalActionResult.Executed("ap_1", ApprovalDecision.ALLOW).toastLabel())
        assertEquals("Approved in chat", ApprovalActionResult.Executed("ap_1", ApprovalDecision.ALWAYS_ALLOW).toastLabel())
    }
}
