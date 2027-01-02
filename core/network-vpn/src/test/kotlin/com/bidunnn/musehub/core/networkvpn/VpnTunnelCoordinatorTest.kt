package com.bidunnn.musehub.core.networkvpn

import com.bidunnn.musehub.core.database.VpnConflictPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VpnTunnelCoordinatorTest {
    private fun profile(id: String, name: String = id, configId: String? = "cfg-x", region: String = "SG", policy: VpnConflictPolicy = VpnConflictPolicy.ASK_ON_CONFLICT, slotIndex: Int? = null) =
        TunnelProfile(id, name, configId, "label-$id", region, slotIndex, policy)

    @Test fun sharedGroupBadgeForTwoProfilesWithSameConfigId() {
        val a = profile("acc-a", "Alpha", "cfg-x")
        val b = profile("acc-b", "Beta", "cfg-x")
        val all = listOf(a, b)
        val group = VpnTunnelCoordinator.sharedGroup(a, all)
        assertNotNull(group)
        assertEquals("cfg-x", group?.configId)
        assertEquals(listOf("acc-a", "acc-b"), group?.accountIds)
        assertEquals(2, group?.size)
        assertEquals("Shared · 2 profiles", VpnTunnelCoordinator.sharedBadge(a, all))
        assertEquals(2, VpnTunnelCoordinator.affectedProfiles(a, all).size)
    }

    @Test fun sameConfigSecondProfileConnectReusesActiveWithoutFlap() {
        val a = profile("acc-a", configId = "cfg-x")
        val b = profile("acc-b", configId = "cfg-x")
        val all = listOf(a, b)
        val active = ActiveTunnel("cfg-x", "SG", setOf("acc-a"))
        val plan = VpnTunnelCoordinator.planConnect(b, all, active, VpnTunnelMode.SINGLE_VPN_SERVICE)
        assertTrue(plan is TunnelConnectPlan.ReuseActive)
        val subscriberActive = ActiveTunnel("cfg-x", "SG", setOf("acc-b"))
        assertTrue(VpnTunnelCoordinator.planConnect(b, all, subscriberActive, VpnTunnelMode.SINGLE_VPN_SERVICE) is TunnelConnectPlan.ReuseActive)
    }

    @Test fun distinctConfigInSingleVpnServiceYieldsConflictUnlessAutoSwitch() {
        val a = profile("acc-a", "Alpha", "cfg-a", "SG")
        val b = profile("acc-b", "Beta", "cfg-b", "JP", policy = VpnConflictPolicy.ASK_ON_CONFLICT)
        val all = listOf(a, b)
        val active = ActiveTunnel("cfg-a", "SG", setOf("acc-a"))
        val ask = VpnTunnelCoordinator.planConnect(b, all, active, VpnTunnelMode.SINGLE_VPN_SERVICE)
        assertTrue(ask is TunnelConnectPlan.Conflict)
        val conflict = (ask as TunnelConnectPlan.Conflict).conflict
        assertEquals("cfg-a", conflict.activeConfigId)
        assertEquals(listOf("acc-a"), conflict.activeAccountIds)
        assertEquals("acc-b", conflict.requestedAccountId)
        assertEquals("cfg-b", conflict.requestedConfigId)
        assertEquals("JP", conflict.requestedRegionPresetId)

        val autoB = profile("acc-b", "Beta", "cfg-b", "JP", policy = VpnConflictPolicy.AUTO_SWITCH_ON_OPEN)
        val auto = VpnTunnelCoordinator.planConnect(autoB, all, active, VpnTunnelMode.SINGLE_VPN_SERVICE)
        assertTrue(auto is TunnelConnectPlan.StartTunnel)
        val start = auto as TunnelConnectPlan.StartTunnel
        assertEquals("cfg-b", start.configId)
        assertEquals("JP", start.regionPresetId)
        assertTrue(start.replacesActive)
    }

    @Test fun switchFailClosesOldSubscribersShareAddsWithoutRestartKeepBlocksOnlyRequested() {
        val a = profile("acc-a", "Alpha", "cfg-a", "SG")
        val b = profile("acc-b", "Beta", "cfg-b", "JP")
        val all = listOf(a, b)
        val active = ActiveTunnel("cfg-a", "SG", setOf("acc-a", "acc-c"))
        val conflict = TunnelConflict("cfg-a", "SG", listOf("acc-a", "acc-c"), "acc-b", "cfg-b", "JP")
        val switched = VpnTunnelCoordinator.planDecision(TunnelConflictDecision.SwitchTunnel, conflict, b, all, active) as TunnelDecision.Switch
        assertEquals(setOf("acc-a", "acc-c"), switched.oldSubscribers)
        assertEquals("cfg-b", switched.newConfigId)
        assertEquals("JP", switched.newRegionPresetId)
        assertEquals(setOf("acc-b"), switched.newSubscribers)
        assertEquals("Tunnel switched to Beta — fail-closed, 0 B leaked", switched.oldReason)

        val shared = VpnTunnelCoordinator.planDecision(TunnelConflictDecision.ShareActiveExit, conflict, b, all, active) as TunnelDecision.Share
        assertEquals(setOf("acc-a", "acc-c", "acc-b"), shared.activeSubscribers)
        assertEquals("cfg-a", shared.configId)
        assertEquals("SG", shared.regionPresetId)
        assertEquals("acc-b", shared.attachAccountId)

        val kept = VpnTunnelCoordinator.planDecision(TunnelConflictDecision.KeepActive, conflict, b, all, active) as TunnelDecision.KeepActive
        assertEquals("acc-b", kept.blockedAccountId)
        assertTrue(kept.reason.contains("fail-closed"))
        assertTrue(kept.reason.contains("Alpha"))

        assertTrue(VpnTunnelCoordinator.planDecision(TunnelConflictDecision.Cancel, conflict, b, all, active) is TunnelDecision.Cancel)
    }

    @Test fun disconnectSharedRefcountKeepsActiveUntilLastSubscriber() {
        val a = profile("acc-a", configId = "cfg-x")
        val b = profile("acc-b", configId = "cfg-x")
        val all = listOf(a, b)
        val active = ActiveTunnel("cfg-x", "SG", setOf("acc-a", "acc-b"))
        val planA = VpnTunnelCoordinator.planMutation(TunnelOperation.DISCONNECT, a, all, active)
        assertTrue(planA is TunnelMutationPlan.RequiresConfirmation)
        val decision = VpnTunnelCoordinator.planMutationScope(TunnelMutationScope.APPLY_TO_ALL, TunnelOperation.DISCONNECT, a, all, active) as TunnelMutationDecision.Apply
        assertEquals(2, decision.affected.size)
        assertTrue(decision.stopTunnel)
    }

    @Test fun planMutationRequiresConfirmationForSharedOperationsCloneAffectsOnlyActing() {
        val a = profile("acc-a", "Alpha", "cfg-x")
        val b = profile("acc-b", "Beta", "cfg-x")
        val all = listOf(a, b)
        listOf(TunnelOperation.DISCONNECT, TunnelOperation.EDIT_CONF, TunnelOperation.CHANGE_REGION, TunnelOperation.RESET_WARP, TunnelOperation.DELETE_CONF).forEach { op ->
            val plan = VpnTunnelCoordinator.planMutation(op, a, all, null)
            assertTrue("$op must require confirmation when shared", plan is TunnelMutationPlan.RequiresConfirmation)
            val confirmed = plan as TunnelMutationPlan.RequiresConfirmation
            assertEquals(2, confirmed.affected.size)
            assertTrue(confirmed.affected.any { it.displayName == "Beta" })
        }
        val single = profile("acc-solo", configId = null)
        val soloPlan = VpnTunnelCoordinator.planMutation(TunnelOperation.EDIT_CONF, single, listOf(single), null)
        assertTrue(soloPlan is TunnelMutationPlan.Apply)
        val clone = VpnTunnelCoordinator.planMutationScope(TunnelMutationScope.CLONE_SEPARATE, TunnelOperation.EDIT_CONF, a, all, null) as TunnelMutationDecision.Apply
        assertEquals(1, clone.affected.size)
        assertEquals("acc-a", clone.affected.first().accountId)
    }

    @Test fun slotLoopbackMapsSlotsToPortsWithoutConflict() {
        val s1 = profile("slot-1", slotIndex = 1)
        val s2 = profile("slot-2", slotIndex = 2)
        val all = listOf(s1, s2)
        val plan1 = VpnTunnelCoordinator.planConnect(s1, all, null, VpnTunnelMode.SLOT_LOOPBACK)
        assertTrue(plan1 is TunnelConnectPlan.SlotLoopback)
        val loopback1 = plan1 as TunnelConnectPlan.SlotLoopback
        assertEquals(1, loopback1.slotIndex)
        assertEquals(18191, loopback1.port)
        val plan2 = VpnTunnelCoordinator.planConnect(s2, all, ActiveTunnel("cfg-x", "SG", setOf("slot-1")), VpnTunnelMode.SLOT_LOOPBACK)
        assertTrue(plan2 is TunnelConnectPlan.SlotLoopback)
        assertEquals(18192, (plan2 as TunnelConnectPlan.SlotLoopback).port)
    }

    @Test fun activeNullStartsTunnelForRequestedGroupWarpFallbackId() {
        val a = profile("acc-a", configId = null, region = "JP")
        val plan = VpnTunnelCoordinator.planConnect(a, listOf(a), null, VpnTunnelMode.SINGLE_VPN_SERVICE)
        assertTrue(plan is TunnelConnectPlan.StartTunnel)
        val start = plan as TunnelConnectPlan.StartTunnel
        assertEquals("warp:acc-a", start.configId)
        assertEquals("JP", start.regionPresetId)
        assertEquals(setOf("acc-a"), start.subscribers)
        assertFalse(start.replacesActive)
    }
}
