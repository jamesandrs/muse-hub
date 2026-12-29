package com.bidunnn.musehub.feature.hub

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bidunnn.musehub.core.common.SlotAllocator
import com.bidunnn.musehub.core.common.SupportedRegion
import com.bidunnn.musehub.core.common.SupportedRegionRegistry
import com.bidunnn.musehub.core.database.AccountDao
import com.bidunnn.musehub.core.database.AccountEntity
import com.bidunnn.musehub.core.database.FolderDao
import com.bidunnn.musehub.core.database.FolderEntity
import com.bidunnn.musehub.core.database.IsolationMode
import com.bidunnn.musehub.core.database.PendingDeletionStore
import com.bidunnn.musehub.core.webviewengine.WebViewPool
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HubUiState(
    val query: String = "",
    val filter: HubFilter = HubFilter.All,
    val allAccounts: List<AccountEntity> = emptyList(),
    val visibleAccounts: List<AccountEntity> = emptyList(),
    val warmAccounts: List<AccountEntity> = emptyList(),
    val folders: List<FolderEntity> = emptyList(),
    val regionPresets: List<SupportedRegion> = emptyList(),
    val showAddDialog: Boolean = false,
    val notice: String? = null,
)

private data class HubControls(
    val query: String,
    val filter: HubFilter,
    val showAddDialog: Boolean,
    val notice: String?,
)

@HiltViewModel
class HubViewModel @Inject constructor(
    private val accountDao: AccountDao,
    folderDao: FolderDao,
    private val pendingDeletionStore: PendingDeletionStore,
    private val webViewPool: WebViewPool,
) : ViewModel() {
    private val registry = SupportedRegionRegistry.loadBundled()
    private val query = MutableStateFlow("")
    private val filter = MutableStateFlow<HubFilter>(HubFilter.All)
    private val showAdd = MutableStateFlow(false)
    private val notice = MutableStateFlow<String?>(null)
    private val controls = combine(query, filter, showAdd, notice, ::HubControls)

    val uiState: StateFlow<HubUiState> = combine(
        accountDao.observeAll(),
        folderDao.observeAll(),
        webViewPool.warmAccountIds,
        controls,
    ) { accounts, folders, warmIds, c ->
        HubUiState(
            query = c.query,
            filter = c.filter,
            allAccounts = accounts,
            visibleAccounts = HubFilters.apply(accounts, c.filter, c.query),
            warmAccounts = accounts.filter { it.id in warmIds },
            folders = folders,
            regionPresets = registry.allRegions(),
            showAddDialog = c.showAddDialog,
            notice = c.notice,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HubUiState(regionPresets = registry.allRegions()),
    )

    fun onQueryChange(value: String) { query.value = value }
    fun onFilterChange(value: HubFilter) { filter.value = value }
    fun openAddDialog() { showAdd.value = true }
    fun dismissAddDialog() { showAdd.value = false }
    fun clearNotice() { notice.value = null }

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
        viewModelScope.launch { accountDao.setSleeping(account.id, nextSleep) }
    }

    fun togglePin(account: AccountEntity) {
        if (!account.isPinnedKeepAlive && !HubFilters.canPinAnother(uiState.value.allAccounts)) {
            notice.value = "Max 4 Keep-Alive pins reached"
            return
        }
        viewModelScope.launch { accountDao.setPinned(account.id, !account.isPinnedKeepAlive) }
    }

    fun requestDelete(account: AccountEntity) {
        webViewPool.sleep(account.id)
        viewModelScope.launch {
            pendingDeletionStore.enqueue(account.profileKey)
            accountDao.deleteById(account.id)
            notice.value = "Profile queued for cleanup on next restart"
        }
    }
}
