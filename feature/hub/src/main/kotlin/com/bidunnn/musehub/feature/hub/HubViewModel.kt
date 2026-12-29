package com.bidunnn.musehub.feature.hub

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bidunnn.musehub.core.common.SupportedRegion
import com.bidunnn.musehub.core.common.SupportedRegionRegistry
import com.bidunnn.musehub.core.database.AccountDao
import com.bidunnn.musehub.core.database.AccountEntity
import com.bidunnn.musehub.core.database.FolderDao
import com.bidunnn.musehub.core.database.FolderEntity
import com.bidunnn.musehub.core.database.IsolationMode
import com.bidunnn.musehub.core.database.PendingDeletionStore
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
    val folders: List<FolderEntity> = emptyList(),
    val regionPresets: List<SupportedRegion> = emptyList(),
    val showAddDialog: Boolean = false,
    val notice: String? = null,
)

@HiltViewModel
class HubViewModel @Inject constructor(
    private val accountDao: AccountDao,
    folderDao: FolderDao,
    private val pendingDeletionStore: PendingDeletionStore,
) : ViewModel() {
    private val registry = SupportedRegionRegistry.loadBundled()
    private val query = MutableStateFlow("")
    private val filter = MutableStateFlow<HubFilter>(HubFilter.All)
    private val showAdd = MutableStateFlow(false)
    private val notice = MutableStateFlow<String?>(null)

    val uiState: StateFlow<HubUiState> = combine(
        combine(accountDao.observeAll(), folderDao.observeAll(), ::Pair),
        query,
        filter,
        showAdd,
        notice,
    ) { (accounts, folders), q, f, addOpen, msg ->
        HubUiState(
            query = q,
            filter = f,
            allAccounts = accounts,
            visibleAccounts = HubFilters.apply(accounts, f, q),
            folders = folders,
            regionPresets = registry.allRegions(),
            showAddDialog = addOpen,
            notice = msg,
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
            val slotIndex = if (mode == IsolationMode.DEDICATED_SLOT) (nextOrder % 8) + 1 else null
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
        viewModelScope.launch { accountDao.setSleeping(account.id, !account.isSleeping) }
    }

    fun togglePin(account: AccountEntity) {
        if (!account.isPinnedKeepAlive && !HubFilters.canPinAnother(uiState.value.allAccounts)) {
            notice.value = "Max 4 Keep-Alive pins reached"
            return
        }
        viewModelScope.launch { accountDao.setPinned(account.id, !account.isPinnedKeepAlive) }
    }

    fun requestDelete(account: AccountEntity) {
        viewModelScope.launch {
            pendingDeletionStore.enqueue(account.profileKey)
            accountDao.deleteById(account.id)
            notice.value = "Profile queued for cleanup on next restart"
        }
    }
}
