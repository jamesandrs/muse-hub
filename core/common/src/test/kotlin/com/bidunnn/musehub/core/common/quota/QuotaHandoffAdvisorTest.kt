package com.bidunnn.musehub.core.common.quota

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class QuotaHandoffAdvisorTest {

    @Test
    fun suggestsHandoffForLowAccountToHighestHealthyAccountAtOrAbove20() {
        val suggestion = QuotaHandoffAdvisor.suggest(
            listOf(
                QuotaAccountCandidate("a", "Research", 17, isSleeping = false),
                QuotaAccountCandidate("b", "Drafts", 20, isSleeping = false),
                QuotaAccountCandidate("c", "Writing", 91, isSleeping = false),
            ),
        )
        assertNotNull(suggestion)
        assertEquals("a", suggestion!!.sourceId)
        assertEquals(17, suggestion.sourcePercent)
        assertEquals("c", suggestion.targetId)
        assertEquals(91, suggestion.targetPercent)
    }

    @Test
    fun triggersForZeroPercentExceededAndAllows20PercentTarget() {
        val suggestion = QuotaHandoffAdvisor.suggest(
            listOf(
                QuotaAccountCandidate("a", "Main", 0, isSleeping = false),
                QuotaAccountCandidate("b", "Backup", 20, isSleeping = false),
            ),
        )
        assertNotNull(suggestion)
        assertEquals("a", suggestion!!.sourceId)
        assertEquals(0, suggestion.sourcePercent)
        assertEquals("b", suggestion.targetId)
    }

    @Test
    fun returnsNullWhenNoHealthyActiveTargetExists() {
        val suggestion = QuotaHandoffAdvisor.suggest(
            listOf(
                QuotaAccountCandidate("a", "Main", 10, isSleeping = false),
                QuotaAccountCandidate("b", "AlsoLow", 19, isSleeping = false),
                QuotaAccountCandidate("c", "Sleeping", 95, isSleeping = true),
                QuotaAccountCandidate("d", "Unknown", null, isSleeping = false),
            ),
        )
        assertNull(suggestion)
    }

    @Test
    fun ignoresSleepingAndUnavailableSources() {
        val suggestion = QuotaHandoffAdvisor.suggest(
            listOf(
                QuotaAccountCandidate("a", "SleepLow", 5, isSleeping = true),
                QuotaAccountCandidate("b", "Unknown", null, isSleeping = false),
                QuotaAccountCandidate("c", "Healthy", 85, isSleeping = false),
            ),
        )
        assertNull(suggestion)
    }
}
