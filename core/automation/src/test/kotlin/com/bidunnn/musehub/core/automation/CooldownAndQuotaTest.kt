package com.bidunnn.musehub.core.automation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CooldownAndQuotaTest {

    @Test fun dedupesApprovalIdAndEnforcesCooldownsAndSnooze() {
        val tracker = CooldownTracker()
        assertTrue(tracker.tryAcquireCard("ap_1", nowMs = 1_000L))
        assertFalse(tracker.tryAcquireCard("ap_1", nowMs = 3_000L))
        assertFalse(tracker.tryAcquireCard("ap_1", nowMs = 5_999L))
        assertTrue(tracker.tryAcquireCard("ap_1", nowMs = 6_000L))

        assertTrue(tracker.tryExpandReviewBanner("acc_1", nowMs = 1_000L))
        assertFalse(tracker.tryExpandReviewBanner("acc_1", nowMs = 10_999L))
        assertTrue(tracker.tryExpandReviewBanner("acc_1", nowMs = 11_000L))

        tracker.snoozeHost("acc_1", "unknown.example", nowMs = 1_000L)
        assertTrue(tracker.isHostSnoozed("acc_1", "unknown.example", nowMs = 600_999L))
        assertFalse(tracker.isHostSnoozed("acc_1", "unknown.example", nowMs = 601_000L))
    }

    @Test fun parsesQuotaHonestyWithoutInventingMissingValues() {
        val parsed = QuotaParser.parse("Weekly usage: 78% remaining. Additional tokens: 25,000. Resets at 2027-01-03T12:00:00Z")
        assertNotNull(parsed)
        assertEquals(78, parsed!!.weeklyPercentRemaining)
        assertEquals("25,000", parsed.bonusText)
        assertNotNull(parsed.resetAtUtcMs)

        val usedForm = QuotaParser.parse("Weekly limit 35% used")
        assertEquals(65, usedForm!!.weeklyPercentRemaining)
        assertNull(usedForm.bonusText)
        assertNull(usedForm.resetAtUtcMs)

        assertNull(QuotaParser.parse("Loading usage data..."))
        assertNull(QuotaParser.parse("Weekly usage: 150% remaining"))

        val additionalBlock = QuotaParser.parse(
            "Weekly usage: 50% used. Additional tokens\n5% used (946M tokens left)\nNever expires",
        )
        assertEquals(50, additionalBlock!!.weeklyPercentRemaining)
        assertEquals("5% used (946M tokens left)", additionalBlock.bonusText)
    }
}
