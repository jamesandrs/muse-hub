package com.bidunnn.musehub.core.networkvpn

import com.bidunnn.musehub.core.common.SlotAllocator
import com.bidunnn.musehub.core.database.VpnConflictPolicy

enum class VpnTunnelMode { SINGLE_VPN_SERVICE, SLOT_LOOPBACK }

data class TunnelProfile(
    val accountId: String,
    val displayName: String,
    val configId: String?,
    val configLabel: String?,
    val regionPresetId: String,
    val slotIndex: Int?,
    val conflictPolicy: VpnConflictPolicy,
)

data class SharedConfigGroup(
    val configId: String,
    val label: String,
    val accountIds: List<String>,
) {
    val size: Int get() = accountIds.size
    fun badge(): String? = if (size >= 2) "Shared · $size profiles" else null
}

data class ActiveTunnel(
    val configId: String,
    val regionPresetId: String,
    val subscribers: Set<String>,
)

data class TunnelConflict(
    val activeConfigId: String,
    val activeRegionPresetId: String,
    val activeAccountIds: List<String>,
    val requestedAccountId: String,
    val requestedConfigId: String,
    val requestedRegionPresetId: String,
)

sealed interface TunnelConnectPlan {
    data object ReuseActive : TunnelConnectPlan
    data class StartTunnel(
        val configId: String,
        val regionPresetId: String,
        val subscribers: Set<String>,
        val replacesActive: Boolean,
    ) : TunnelConnectPlan
    data class Conflict(val conflict: TunnelConflict) : TunnelConnectPlan
    data class SlotLoopback(val slotIndex: Int, val port: Int) : TunnelConnectPlan
}

sealed interface TunnelConflictDecision {
    data object SwitchTunnel : TunnelConflictDecision
    data object ShareActiveExit : TunnelConflictDecision
    data object KeepActive : TunnelConflictDecision
    data object Cancel : TunnelConflictDecision
}

sealed interface TunnelDecision {
    data class Switch(
        val oldSubscribers: Set<String>,
        val newConfigId: String,
        val newRegionPresetId: String,
        val newSubscribers: Set<String>,
        val oldReason: String,
    ) : TunnelDecision
    data class Share(
        val activeSubscribers: Set<String>,
        val configId: String,
        val regionPresetId: String,
        val attachAccountId: String,
    ) : TunnelDecision
    data class KeepActive(val blockedAccountId: String, val reason: String) : TunnelDecision
    data object Cancel : TunnelDecision
}

sealed interface TunnelMutationPlan {
    data class RequiresConfirmation(val operation: TunnelOperation, val affected: List<TunnelProfile>) : TunnelMutationPlan
    data class Apply(val scope: TunnelMutationScope, val affected: List<TunnelProfile>) : TunnelMutationPlan
    data object NoOp : TunnelMutationPlan
}

sealed interface TunnelMutationDecision {
    data class Apply(
        val scope: TunnelMutationScope,
        val affected: List<TunnelProfile>,
        val stopTunnel: Boolean,
        val restartTunnelOnce: Boolean,
    ) : TunnelMutationDecision
    data object NoOp : TunnelMutationDecision
}

enum class TunnelOperation { DISCONNECT, EDIT_CONF, CHANGE_REGION, RESET_WARP, DELETE_CONF }
enum class TunnelMutationScope { APPLY_TO_ALL, CLONE_SEPARATE, CANCEL }

object VpnTunnelCoordinator {
    fun sharedGroup(profile: TunnelProfile, all: List<TunnelProfile>): SharedConfigGroup? {
        val id = profile.configId ?: return null
        val members = all.filter { it.configId == id }
        if (members.size < 2) return null
        val accountIds = members.map { it.accountId }.sorted()
        return SharedConfigGroup(id, profile.configLabel ?: "", accountIds)
    }

    fun sharedBadge(profile: TunnelProfile, all: List<TunnelProfile>): String? = sharedGroup(profile, all)?.badge()

    fun affectedProfiles(profile: TunnelProfile, all: List<TunnelProfile>): List<TunnelProfile> {
        val group = sharedGroup(profile, all)
        return group?.let { g -> all.filter { it.configId == profile.configId }.sortedBy { it.accountId } } ?: listOf(profile)
    }

    fun planConnect(
        requested: TunnelProfile,
        all: List<TunnelProfile>,
        active: ActiveTunnel?,
        mode: VpnTunnelMode,
    ): TunnelConnectPlan {
        if (mode == VpnTunnelMode.SLOT_LOOPBACK && requested.slotIndex != null) {
            return TunnelConnectPlan.SlotLoopback(requested.slotIndex, SlotAllocator.portForSlot(requested.slotIndex))
        }
        if (active == null) {
            val groupIds = sharedGroup(requested, all)?.accountIds?.toSet() ?: setOf(requested.accountId)
            return TunnelConnectPlan.StartTunnel(
                configId = requested.configId ?: "warp:${requested.accountId}",
                regionPresetId = requested.regionPresetId,
                subscribers = groupIds,
                replacesActive = false,
            )
        }
        if (active.subscribers.contains(requested.accountId) ||
            (active.configId == requested.configId && active.regionPresetId == requested.regionPresetId)
        ) {
            return TunnelConnectPlan.ReuseActive
        }
        if (requested.conflictPolicy == VpnConflictPolicy.AUTO_SWITCH_ON_OPEN) {
            val groupIds = sharedGroup(requested, all)?.accountIds?.toSet() ?: setOf(requested.accountId)
            return TunnelConnectPlan.StartTunnel(
                configId = requested.configId ?: "warp:${requested.accountId}",
                regionPresetId = requested.regionPresetId,
                subscribers = groupIds,
                replacesActive = active.configId != requested.configId,
            )
        }
        val conflict = TunnelConflict(
            activeConfigId = active.configId,
            activeRegionPresetId = active.regionPresetId,
            activeAccountIds = active.subscribers.sorted(),
            requestedAccountId = requested.accountId,
            requestedConfigId = requested.configId ?: "warp:${requested.accountId}",
            requestedRegionPresetId = requested.regionPresetId,
        )
        return TunnelConnectPlan.Conflict(conflict)
    }

    fun planMutation(
        operation: TunnelOperation,
        acting: TunnelProfile,
        all: List<TunnelProfile>,
        active: ActiveTunnel?,
    ): TunnelMutationPlan {
        val group = sharedGroup(acting, all)
        return if (group == null) {
            TunnelMutationPlan.Apply(TunnelMutationScope.APPLY_TO_ALL, listOf(acting))
        } else {
            TunnelMutationPlan.RequiresConfirmation(operation, affectedProfiles(acting, all))
        }
    }

    fun planDecision(
        decision: TunnelConflictDecision,
        conflict: TunnelConflict,
        requested: TunnelProfile,
        all: List<TunnelProfile>,
        active: ActiveTunnel,
    ): TunnelDecision = when (decision) {
        TunnelConflictDecision.SwitchTunnel -> {
            val groupIds = sharedGroup(requested, all)?.accountIds?.toSet() ?: setOf(requested.accountId)
            TunnelDecision.Switch(
                oldSubscribers = active.subscribers,
                newConfigId = conflict.requestedConfigId,
                newRegionPresetId = conflict.requestedRegionPresetId,
                newSubscribers = groupIds,
                oldReason = "Tunnel switched to ${requested.displayName} — fail-closed, 0 B leaked",
            )
        }
        TunnelConflictDecision.ShareActiveExit -> TunnelDecision.Share(
            activeSubscribers = active.subscribers + requested.accountId,
            configId = active.configId,
            regionPresetId = active.regionPresetId,
            attachAccountId = requested.accountId,
        )
        TunnelConflictDecision.KeepActive -> {
            val names = active.subscribers.mapNotNull { id -> all.find { it.accountId == id }?.displayName }
                .ifEmpty { active.subscribers.toList() }.joinToString(", ")
            TunnelDecision.KeepActive(
                blockedAccountId = requested.accountId,
                reason = "Tunnel active for $names — fail-closed, 0 B leaked",
            )
        }
        TunnelConflictDecision.Cancel -> TunnelDecision.Cancel
    }

    fun planMutationScope(
        scope: TunnelMutationScope,
        operation: TunnelOperation,
        acting: TunnelProfile,
        all: List<TunnelProfile>,
        active: ActiveTunnel?,
    ): TunnelMutationDecision = when (scope) {
        TunnelMutationScope.APPLY_TO_ALL -> {
            val affected = affectedProfiles(acting, all)
            val groupActive = active != null && acting.configId != null && active.configId == acting.configId
            val stopTunnel = operation == TunnelOperation.DISCONNECT || operation == TunnelOperation.DELETE_CONF
            val restartOnce = (operation == TunnelOperation.EDIT_CONF || operation == TunnelOperation.CHANGE_REGION ||
                operation == TunnelOperation.RESET_WARP) && groupActive
            TunnelMutationDecision.Apply(TunnelMutationScope.APPLY_TO_ALL, affected, stopTunnel, restartOnce)
        }
        TunnelMutationScope.CLONE_SEPARATE -> {
            val onlySubscriber = active?.subscribers == setOf(acting.accountId)
            val changing = operation == TunnelOperation.EDIT_CONF || operation == TunnelOperation.CHANGE_REGION ||
                operation == TunnelOperation.RESET_WARP
            TunnelMutationDecision.Apply(
                TunnelMutationScope.CLONE_SEPARATE,
                listOf(acting),
                stopTunnel = false,
                restartTunnelOnce = onlySubscriber && changing,
            )
        }
        TunnelMutationScope.CANCEL -> TunnelMutationDecision.NoOp
    }
}
