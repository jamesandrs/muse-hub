package com.bidunnn.musehub.core.automation

import com.bidunnn.musehub.core.database.AutoApproveLevel
import org.junit.Assert.assertEquals
import org.junit.Test

class AutoApproveLevelCacheTest {
    @Test fun overrideWinsOverStoredAndTogglesImmediately() {
        val cache = ApprovalLevelCache()
        cache.set("acc_1", AutoApproveLevel.L0_OFF)
        assertEquals(AutoApproveLevel.L0_OFF, cache.current("acc_1", AutoApproveLevel.L3_AUTO))
        cache.set("acc_1", AutoApproveLevel.L3_AUTO)
        assertEquals(AutoApproveLevel.L3_AUTO, cache.current("acc_1", AutoApproveLevel.L0_OFF))
    }

    @Test fun fallsBackToStoredWhenNotCached() {
        val cache = ApprovalLevelCache()
        assertEquals(AutoApproveLevel.L2_TRUST, cache.current("acc_x", AutoApproveLevel.L2_TRUST))
    }

    @Test fun clearIfMatchesKeepsNewerToggleUntilItsWritePersists() {
        val cache = ApprovalLevelCache()
        cache.set("acc_1", AutoApproveLevel.L0_OFF)
        cache.clearIfMatches("acc_1", AutoApproveLevel.L0_OFF)
        assertEquals(AutoApproveLevel.L2_TRUST, cache.current("acc_1", AutoApproveLevel.L2_TRUST))

        cache.set("acc_2", AutoApproveLevel.L3_AUTO)
        cache.set("acc_2", AutoApproveLevel.L0_OFF)
        cache.clearIfMatches("acc_2", AutoApproveLevel.L3_AUTO)
        assertEquals(AutoApproveLevel.L0_OFF, cache.current("acc_2", AutoApproveLevel.L3_AUTO))
        cache.clearIfMatches("acc_2", AutoApproveLevel.L0_OFF)
        assertEquals(AutoApproveLevel.L3_AUTO, cache.current("acc_2", AutoApproveLevel.L3_AUTO))
    }

    @Test fun clearDropsOverrideImmediately() {
        val cache = ApprovalLevelCache()
        cache.set("acc_1", AutoApproveLevel.L3_AUTO)
        cache.clear("acc_1")
        assertEquals(AutoApproveLevel.L0_OFF, cache.current("acc_1", AutoApproveLevel.L0_OFF))
    }
}
