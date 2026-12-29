package com.bidunnn.musehub.feature.hub

import com.bidunnn.musehub.core.database.AccountEntity

sealed interface HubFilter {
    data object All : HubFilter
    data object Review : HubFilter
    data object Pinned : HubFilter
    data object Sleeping : HubFilter
    data class Folder(val folderId: String) : HubFilter
}

object HubFilters {
    const val MAX_PINNED_KEEP_ALIVE = 4

    fun apply(
        accounts: List<AccountEntity>,
        filter: HubFilter,
        query: String,
        pendingAccountIds: Set<String> = emptySet(),
    ): List<AccountEntity> {
        val q = query.trim().lowercase()
        return accounts.filter { acc ->
            val matchesFilter = when (filter) {
                HubFilter.All -> true
                HubFilter.Review -> acc.id in pendingAccountIds
                HubFilter.Pinned -> acc.isPinnedKeepAlive
                HubFilter.Sleeping -> acc.isSleeping
                is HubFilter.Folder -> acc.folderId == filter.folderId
            }
            val matchesQuery = q.isEmpty() ||
                acc.displayName.lowercase().contains(q) ||
                acc.lastSnippet.lowercase().contains(q) ||
                acc.regionPresetId.lowercase().contains(q)
            matchesFilter && matchesQuery
        }
    }

    fun canPinAnother(accounts: List<AccountEntity>): Boolean =
        accounts.count { it.isPinnedKeepAlive } < MAX_PINNED_KEEP_ALIVE
}
