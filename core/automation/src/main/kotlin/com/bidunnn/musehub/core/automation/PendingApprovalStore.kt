package com.bidunnn.musehub.core.automation

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PendingApproval(
    val request: ApprovalRequest,
    val accountName: String,
    val isHardBlocked: Boolean,
    val reason: String,
    val allowQuickActions: Boolean,
)

@Singleton
class PendingApprovalStore @Inject constructor() {
    private val _items = MutableStateFlow<List<PendingApproval>>(emptyList())
    val items: StateFlow<List<PendingApproval>> = _items.asStateFlow()

    fun upsert(item: PendingApproval) {
        val current = _items.value.filterNot { it.request.approvalId == item.request.approvalId }
        _items.value = listOf(item) + current
    }

    fun find(approvalId: String): PendingApproval? =
        _items.value.firstOrNull { it.request.approvalId == approvalId }

    fun remove(approvalId: String) {
        _items.value = _items.value.filterNot { it.request.approvalId == approvalId }
    }

    fun clearAccount(accountId: String) {
        _items.value = _items.value.filterNot { it.request.accountId == accountId }
    }
}
