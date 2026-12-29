package com.bidunnn.musehub.core.backup

import com.bidunnn.musehub.core.common.AppError
import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.database.ApprovalCategory
import com.bidunnn.musehub.core.database.ApprovalRuleValidator

data class RestorePlan(
    val mode: RestoreMode,
    val accountsToUpsert: List<BackupAccount>,
    val rulesToUpsert: List<BackupApprovalRule>,
    val droppedBlockedRules: Int,
)

object BackupMergePlanner {
    fun plan(
        incoming: BackupPayload,
        existingAccounts: List<BackupAccount>,
        existingRules: List<BackupApprovalRule>,
        mode: RestoreMode,
    ): AppResult<RestorePlan> {
        val dupIds = incoming.accounts.groupBy { it.id }.filterValues { it.size > 1 }.keys
        if (dupIds.isNotEmpty()) {
            return AppResult.Failure(AppError.Validation("Backup contains duplicate account IDs"))
        }
        val dupKeys = incoming.accounts.groupBy { it.profileKey }.filterValues { it.size > 1 }.keys
        if (dupKeys.isNotEmpty()) {
            return AppResult.Failure(AppError.Validation("Backup contains duplicate profile keys"))
        }
        return when (mode) {
            RestoreMode.REPLACE -> planReplace(incoming)
            RestoreMode.MERGE -> planMerge(incoming, existingAccounts, existingRules)
        }
    }

    private fun planReplace(incoming: BackupPayload): AppResult<RestorePlan> {
        for (rule in incoming.approvalRules) {
            when (val res = ApprovalRuleValidator.normalizeAndValidate(rule.category, rule.hostPattern)) {
                is AppResult.Failure -> return res
                is AppResult.Success -> Unit
            }
        }
        val normalizedRules = incoming.approvalRules.map { it.copy(hostPattern = it.hostPattern.trim().lowercase()) }
        return AppResult.Success(RestorePlan(RestoreMode.REPLACE, incoming.accounts, normalizedRules, 0))
    }

    private fun planMerge(
        incoming: BackupPayload,
        existingAccounts: List<BackupAccount>,
        existingRules: List<BackupApprovalRule>,
    ): AppResult<RestorePlan> {
        val existingIds = existingAccounts.map { it.id }.toSet()
        val existingKeys = existingAccounts.map { it.profileKey }.toSet()
        val newAccounts = incoming.accounts.filter { it.id !in existingIds && it.profileKey !in existingKeys }

        val existingRuleKeys = existingRules.map { ruleKey(it.accountId, it.category, it.hostPattern) }.toMutableSet()
        var dropped = 0
        val newRules = mutableListOf<BackupApprovalRule>()
        for (rule in incoming.approvalRules) {
            if (ApprovalRuleValidator.isHardBlocked(rule.category)) {
                dropped++
                continue
            }
            val norm = when (val v = ApprovalRuleValidator.normalizeAndValidate(rule.category, rule.hostPattern)) {
                is AppResult.Success -> v.value
                is AppResult.Failure -> { dropped++; continue }
            }
            val k = ruleKey(rule.accountId, rule.category, norm)
            if (existingRuleKeys.add(k)) {
                newRules.add(rule.copy(hostPattern = norm))
            }
        }
        return AppResult.Success(RestorePlan(RestoreMode.MERGE, newAccounts, newRules, dropped))
    }

    private fun ruleKey(accountId: String, category: ApprovalCategory, host: String): String =
        "$accountId|${category.name}|${host.trim().lowercase()}"
}
