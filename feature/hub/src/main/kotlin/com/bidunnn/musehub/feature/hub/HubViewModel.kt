package com.bidunnn.musehub.feature.hub

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bidunnn.musehub.core.automation.ApprovalActionResult
import com.bidunnn.musehub.core.automation.toastLabel
import com.bidunnn.musehub.core.automation.ApprovalCoordinator
import com.bidunnn.musehub.core.automation.PendingApproval
import com.bidunnn.musehub.core.automation.PendingApprovalStore
import com.bidunnn.musehub.core.common.SlotAllocator
import com.bidunnn.musehub.core.common.SupportedRegion
import com.bidunnn.musehub.core.common.SupportedRegionRegistry
import com.bidunnn.musehub.core.database.AccountDao
import com.bidunnn.musehub.core.database.AccountEntity
import com.bidunnn.musehub.core.database.ApprovalDecision
import com.bidunnn.musehub.core.database.FolderDao
import com.bidunnn.musehub.core.database.FolderEntity
import com.bidunnn.musehub.core.database.IsolationMode
import com.bidunnn.musehub.core.database.PendingDeletionStore
import com.bidunnn.musehub.core.database.QuotaAttributionItemEntity
import com.bidunnn.musehub.core.database.QuotaRepository
import com.bidunnn.musehub.core.database.QuotaSnapshotEntity
import com.bidunnn.musehub.core.networkvpn.ProfileNetworkBindingStore
import com.bidunnn.musehub.core.networkvpn.TunnelManager
import com.bidunnn.musehub.core.networkvpn.TunnelProfile
import com.bidunnn.musehub.core.networkvpn.TunnelState
import com.bidunnn.musehub.core.networkvpn.VpnTunnelCoordinator
import com.bidunnn.musehub.core.ui.feedback.ToastManager
import com.bidunnn.musehub.core.ui.feedback.ToastSeverity
import com.bidunnn.musehub.core.webviewengine.QuotaRefreshResult
import com.bidunnn.musehub.core.webviewengine.WebViewPool
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class RoutePillUi(val label: String, val isVerified: Boolean, val isBlocked: Boolean)

data class HubUiState(
    val query: String = "",
    val filter: HubFilter = HubFilter.All,
    val accountsLoaded: Boolean = false,
    val allAccounts: List<AccountEntity> = emptyList(),
    val visibleAccounts: List<AccountEntity> = emptyList(),
    val warmAccounts: List<AccountEntity> = emptyList(),
    val pendingByAccount: Map<String, PendingApproval> = emptyMap(),
    val quotaSnapshotsByAccount: Map<String, QuotaSnapshotEntity> = emptyMap(),
    val pendingTotal: Int = 0,
    val routePill: RoutePillUi = RoutePillUi("WARP · Auto", isVerified = false, isBlocked = false),
    val folders: List<FolderEntity> = emptyList(),
    val regionPresets: List<SupportedRegion> = emptyList(),
    val showAddDialog: Boolean = false,
    val sharedBadges: Map<String, String> = emptyMap(),
)

private data class HubControls(
    val query: String,
    val filter: HubFilter,
    val showAddDialog: Boolean,
)

private data class HubLiveSignals(
    val warmIds: Set<String>,
    val pending: List<PendingApproval>,
    val tunnelStates: Map<String, TunnelState>,
    val quotaSnapshots: Map<String, QuotaSnapshotEntity>,
)

@HiltViewModel
class HubViewModel @Inject constructor(
    private val accountDao: AccountDao,
    folderDao: FolderDao,
    private val pendingDeletionStore: PendingDeletionStore,
    private val webViewPool: WebViewPool,
    pendingApprovalStore: PendingApprovalStore,
    private val approvalCoordinator: ApprovalCoordinator,
    tunnelManager: TunnelManager,
    private val quotaRepository: QuotaRepository,
    val clock: Clock,
    private val toastManager: ToastManager,
    private val bindingStore: ProfileNetworkBindingStore,
) : ViewModel() {
    private val registry = SupportedRegionRegistry.loadBundled()
    private val query = MutableStateFlow("")
    private val filter = MutableStateFlow<HubFilter>(HubFilter.All)
    private val showAdd = MutableStateFlow(false)
    private val controls = combine(query, filter, showAdd, ::HubControls)
    private val signals = combine(
        webViewPool.warmAccountIds,
        pendingApprovalStore.items,
        tunnelManager.states,
        quotaRepository.observeLatestByAccount(),
        ::HubLiveSignals,
    )
    private val accountsLoaded = accountDao.observeAll().map { true }.onStart { emit(false) }

    val uiState: StateFlow<HubUiState> = combine(
        accountDao.observeAll(),
        folderDao.observeAll(),
        signals,
        controls,
        accountsLoaded,
    ) { accounts, folders, sig, c, loaded ->
        val pendingMap = sig.pending.groupBy { it.request.accountId }.mapValues { it.value.first() }
        val pill = summarizeRoute(sig.tunnelStates.values)
        val bindings = bindingStore.loadAllConfBindings(accounts.map { it.id })
        val profiles = accounts.map { a ->
            TunnelProfile(a.id, a.displayName, bindings[a.id]?.configId, bindings[a.id]?.fileName, a.regionPresetId, a.assignedSlotIndex, a.vpnConflictPolicy)
        }
        val sharedBadges = mutableMapOf<String, String>()
        profiles.forEach { p ->
            VpnTunnelCoordinator.sharedBadge(p, profiles)?.let { badge -> sharedBadges[p.accountId] = badge }
        }
        HubUiState(
            query = c.query,
            filter = c.filter,
            accountsLoaded = loaded,
            allAccounts = accounts,
            visibleAccounts = HubFilters.apply(accounts, c.filter, c.query, pendingMap.keys),
            warmAccounts = accounts.filter { it.id in sig.warmIds },
            pendingByAccount = pendingMap,
            quotaSnapshotsByAccount = sig.quotaSnapshots,
            pendingTotal = sig.pending.size,
            routePill = pill,
            folders = folders,
            regionPresets = registry.allRegions(),
            showAddDialog = c.showAddDialog,
            sharedBadges = sharedBadges,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HubUiState(regionPresets = registry.allRegions()),
    )

    fun observeAttributionItems(snapshotId: String): Flow<List<QuotaAttributionItemEntity>> =
        quotaRepository.observeAttributionItems(snapshotId)

    fun refreshQuota(account: AccountEntity): QuotaRefreshResult =
        webViewPool.refreshQuota(account.id, isSleeping = account.isSleeping)

    fun onQueryChange(value: String) { query.value = value }
    fun onFilterChange(value: HubFilter) { filter.value = value }
    fun openAddDialog() { showAdd.value = true }
    fun dismissAddDialog() { showAdd.value = false }

    private val _inFlightPendingIds = MutableStateFlow<Set<String>>(emptySet())
    val inFlightPendingIds: StateFlow<Set<String>> = _inFlightPendingIds.asStateFlow()

    fun allowPending(id: String) = resolvePending(id, ApprovalDecision.ALLOW)
    fun alwaysPending(id: String) = resolvePending(id, ApprovalDecision.ALWAYS_ALLOW)
    fun denyPending(id: String) = resolvePending(id, ApprovalDecision.DENY)

    private fun resolvePending(id: String, decision: ApprovalDecision) {
        if (id in _inFlightPendingIds.value) return
        _inFlightPendingIds.value = _inFlightPendingIds.value + id
        approvalCoordinator.resolveManually(id, decision) { result ->
            viewModelScope.launch {
                _inFlightPendingIds.value = _inFlightPendingIds.value - id
                when (result) {
                    is ApprovalActionResult.Executed -> toastManager.show(result.toastLabel(), ToastSeverity.SUCCESS)
                    is ApprovalActionResult.AlreadyResolved -> toastManager.show("Already resolved in chat", ToastSeverity.INFO)
                    is ApprovalActionResult.UnavailableSlept -> toastManager.show("Account is sleeping — open chat to resume & approve", ToastSeverity.WARNING)
                    is ApprovalActionResult.UnavailableSlotProcess -> toastManager.show("Approval actions require opening this isolated slot", ToastSeverity.WARNING)
                    ApprovalActionResult.HardBlocked -> toastManager.show("Blocked by Hard Safety Guard", ToastSeverity.ERROR)
                    is ApprovalActionResult.Failed -> toastManager.show("Action failed: ${result.reason}", ToastSeverity.ERROR)
                }
            }
        }
    }

    fun createAccount(name: String, regionPresetId: String, mode: IsolationMode) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val id = UUID.randomUUID().toString()
            val now = System.currentTimeMillis()
            val nextOrder = uiState.value.allAccounts.size
            val used = uiState.value.allAccounts.mapNotNull { it.assignedSlotIndex }
            val slotIndex = if (mode == IsolationMode.DEDICATED_SLOT) SlotAllocator.allocateLowestUnused(used) else null
            accountDao.upsert(
                AccountEntity(
                    id = id,
                    displayName = trimmed,
                    sortOrder = nextOrder,
                    profileKey = "mh_${id.take(12)}",
                    isolationMode = mode,
                    assignedSlotIndex = slotIndex,
                    regionPresetId = regionPresetId,
                    createdAtMs = now,
                ),
            )
            showAdd.value = false
        }
    }

    fun toggleSleep(account: AccountEntity) {
        val nextSleep = !account.isSleeping
        if (nextSleep) webViewPool.sleep(account.id)
        viewModelScope.launch {
            accountDao.setSleeping(account.id, nextSleep)
            toastManager.show(
                text = if (nextSleep) "Sleeping ${account.displayName}" else "Woke ${account.displayName}",
                severity = ToastSeverity.INFO,
            )
        }
    }

    fun toggleWatch(account: AccountEntity) {
        val nextWatched = !account.isWatched
        viewModelScope.launch {
            accountDao.setWatched(account.id, nextWatched)
            webViewPool.setWatched(account.id, nextWatched)
            toastManager.show(
                text = if (nextWatched) "Watching ${account.displayName}" else "Stopped watching ${account.displayName}",
                severity = ToastSeverity.INFO,
            )
        }
    }

    fun togglePin(account: AccountEntity) {
        if (!account.isPinnedKeepAlive && !HubFilters.canPinAnother(uiState.value.allAccounts)) {
            toastManager.show("Max 4 Keep-Alive pins reached", ToastSeverity.WARNING)
            return
        }
        val nextPinned = !account.isPinnedKeepAlive
        viewModelScope.launch {
            accountDao.setPinned(account.id, nextPinned)
            toastManager.show(
                text = if (nextPinned) "Pinned ${account.displayName}" else "Unpinned ${account.displayName}",
                severity = ToastSeverity.INFO,
            )
        }
    }

    fun requestDelete(account: AccountEntity) {
        webViewPool.sleep(account.id)
        approvalCoordinator.clearCachedLevel(account.id)
        viewModelScope.launch {
            pendingDeletionStore.enqueue(account.profileKey)
            accountDao.deleteById(account.id)
            toastManager.show("Profile queued for cleanup on next restart", ToastSeverity.INFO)
        }
    }

    private fun summarizeRoute(states: Collection<TunnelState>): RoutePillUi {
        val blocked = states.firstOrNull { it is TunnelState.FailedBlocked } as? TunnelState.FailedBlocked
        if (blocked != null) return RoutePillUi("Blocked", isVerified = false, isBlocked = true)
        val verified = states.firstOrNull { it is TunnelState.VerifiedConnected } as? TunnelState.VerifiedConnected
        if (verified != null) return RoutePillUi("${verified.trace.countryCode} · ${verified.rttMs}ms", isVerified = true, isBlocked = false)
        if (states.any { it is TunnelState.Connecting || it is TunnelState.Verifying }) {
            return RoutePillUi("Verifying", isVerified = false, isBlocked = false)
        }
        return RoutePillUi("WARP · Auto", isVerified = false, isBlocked = false)
    }
}
