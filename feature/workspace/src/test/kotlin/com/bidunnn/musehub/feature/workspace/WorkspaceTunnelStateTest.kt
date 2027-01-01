package com.bidunnn.musehub.feature.workspace

import com.bidunnn.musehub.core.networkvpn.TunnelState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WorkspaceTunnelStateTest {
    @Test
    fun missingTunnelStateFailsClosedLikeEgressGuard() {
        assertEquals(TunnelState.Idle, workspaceTunnelState("acc_1", emptyMap()))
        assertEquals(TunnelState.Idle, workspaceTunnelState("acc_1", mapOf("other" to TunnelState.Idle)))
    }

    @Test
    fun splitMonitorKeepsAccountlessMode() {
        assertNull(workspaceTunnelState("split", emptyMap()))
    }

    @Test
    fun verifiedAccountBypassesShield() {
        val state = TunnelState.VerifiedConnected(
            trace = com.bidunnn.musehub.core.networkvpn.ExitTrace(
                ip = "203.0.113.1",
                countryCode = "SG",
                colo = "SIN",
                httpVersion = "h2",
                warpOn = false,
            ),
            rttMs = 12,
        )
        assertEquals(state, workspaceTunnelState("acc_1", mapOf("acc_1" to state)))
    }
}
