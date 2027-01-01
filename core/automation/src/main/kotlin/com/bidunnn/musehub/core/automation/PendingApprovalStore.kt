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

    private val disappearedAt = mutableMapOf<String, Long>()

    fun upsert(item: PendingApproval) {
        disappearedAt.remove(item.request.approvalId)
        val current = _items.value.filterNot { it.request.approvalId == item.request.approvalId }
        _items.value = listOf(item) + current
    }

    fun find(approvalId: String): PendingApproval? =
        _items.value.firstOrNull { it.request.approvalId == approvalId }

    fun remove(approvalId: String) {
        disappearedAt.remove(approvalId)
        _items.value = _items.value.filterNot { it.request.approvalId == approvalId }
    }

    fun clearAccount(accountId: String) {
        val ids = _items.value.filter { it.request.accountId == accountId }.map { it.request.approvalId }
        ids.forEach { disappearedAt.remove(it) }
        _items.value = _items.value.filterNot { it.request.accountId == accountId }
    }

    fun resetGrace(accountId: String) {
        val ids = _items.value.filter { it.request.accountId == accountId }.map { it.request.approvalId }
        ids.forEach { disappearedAt.remove(it) }
    }

    fun reconcileAccount(
        accountId: String,
        liveIds: Set<String>,
        hasCollapsedBanner: Boolean,
        graceMs: Long = DEFAULT_GRACE_MS,
        nowMs: Long = System.currentTimeMillis(),
    ): List<PendingApproval> {
        val current = _items.value
        val kept = mutableListOf<PendingApproval>()
        val removed = mutableListOf<PendingApproval>()
        current.forEach { item ->
            if (item.request.accountId != accountId) {
                kept += item
                return@forEach
            }
            val id = item.request.approvalId
            if (id in liveIds || hasCollapsedBanner) {
                disappearedAt.remove(id)
                kept += item
                return@forEach
            }
            val firstGone = disappearedAt.getOrPut(id) { nowMs }
            if (nowMs - firstGone >= graceMs) {
                disappearedAt.remove(id)
                removed += item
            } else {
                kept += item
            }
        }
        if (kept.size != current.size || removed.isNotEmpty()) {
            _items.value = kept
        }
        val liveSet = current.map { it.request.approvalId }.toSet()
        disappearedAt.keys.retainAll(liveSet)
        return removed
    }

    companion object {
        const val DEFAULT_GRACE_MS = 3_000L
    }
}
