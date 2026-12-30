package com.bidunnn.musehub.core.automation

import com.bidunnn.musehub.core.database.AutoApproveLevel
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ApprovalLevelCache @Inject constructor() {
    private val levels = ConcurrentHashMap<String, AutoApproveLevel>()

    fun set(accountId: String, level: AutoApproveLevel) {
        levels[accountId] = level
    }

    fun current(accountId: String, stored: AutoApproveLevel): AutoApproveLevel =
        levels[accountId] ?: stored

    fun clearIfMatches(accountId: String, level: AutoApproveLevel) {
        levels.computeIfPresent(accountId) { _, current -> if (current == level) null else current }
    }

    fun clear(accountId: String) {
        levels.remove(accountId)
    }
}
