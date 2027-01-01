package com.bidunnn.musehub.core.automation

import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.database.AccountDao
import com.bidunnn.musehub.core.database.ApprovalDao
import com.bidunnn.musehub.core.database.ApprovalDecision
import com.bidunnn.musehub.core.database.ApprovalRuleEntity
import com.bidunnn.musehub.core.database.ApprovalRuleValidator
import com.bidunnn.musehub.core.database.ApprovalSource
import com.bidunnn.musehub.core.database.AuditEventEntity
import com.bidunnn.musehub.core.database.AutoApproveLevel
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@Singleton
class ApprovalCoordinator @Inject constructor(
    private val accountDao: AccountDao,
    private val approvalDao: ApprovalDao,
    private val pendingStore: PendingApprovalStore,
    private val levelCache: ApprovalLevelCache,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cooldowns = CooldownTracker()

    var onExecuteInWebView: ((accountId: String, approvalId: String, button: ButtonOption) -> Unit)? = null
    var onExpandBannerInWebView: ((accountId: String, label: String) -> Unit)? = null
    var onRescanInWebView: ((accountId: String) -> Unit)? = null
    var onNotifyPending: ((PendingApproval) -> Unit)? = null

    fun handleCardDetected(request: ApprovalRequest, bypassCooldown: Boolean = false) {
        if (!bypassCooldown && !cooldowns.tryAcquireCard(request.approvalId, request.detectedAtMs)) return
        scope.launch {
            val account = accountDao.getById(request.accountId) ?: return@launch
            val rules = approvalDao.getRules(request.accountId)
            val level = levelCache.current(request.accountId, account.autoApproveLevel)
            when (val outcome = ApprovalPolicyEngine.evaluate(request, level, rules)) {
                is DecisionOutcome.AutoApprove -> {
                    pendingStore.remove(request.approvalId)
                    val src = if (outcome.tierLabel == "AUTO_L3") ApprovalSource.AUTO_L3 else ApprovalSource.AUTO_L2
                    val decision = if (outcome.chosenButton == ButtonOption.ALLOW_ONCE) ApprovalDecision.ALLOW else ApprovalDecision.ALWAYS_ALLOW
                    approvalDao.insertAuditIgnore(AuditEventEntity(id = UUID.randomUUID().toString(), accountId = request.accountId, approvalId = request.approvalId, category = request.category, targetHost = request.targetHost, summary = request.summary, source = src, decision = decision, timestampMs = request.detectedAtMs))
                    onExecuteInWebView?.invoke(request.accountId, request.approvalId, outcome.chosenButton)
                }
                is DecisionOutcome.AutoDeny -> {
                    pendingStore.remove(request.approvalId)
                    approvalDao.insertAuditIgnore(AuditEventEntity(id = UUID.randomUUID().toString(), accountId = request.accountId, approvalId = request.approvalId, category = request.category, targetHost = request.targetHost, summary = outcome.reason, source = ApprovalSource.AUTO_L2, decision = ApprovalDecision.DENY, timestampMs = request.detectedAtMs))
                    onExecuteInWebView?.invoke(request.accountId, request.approvalId, ButtonOption.DENY)
                }
                is DecisionOutcome.HardBlocked -> {
                    val pending = PendingApproval(request, account.displayName, true, outcome.reason, allowQuickActions = false)
                    pendingStore.upsert(pending)
                    approvalDao.insertAuditIgnore(AuditEventEntity(id = UUID.randomUUID().toString(), accountId = request.accountId, approvalId = request.approvalId, category = request.category, targetHost = request.targetHost, summary = outcome.reason, source = ApprovalSource.HARD_BLOCKED, decision = ApprovalDecision.BLOCKED, timestampMs = request.detectedAtMs))
                    onNotifyPending?.invoke(pending)
                }
                is DecisionOutcome.NotifyOnly -> {
                    if (!bypassCooldown && cooldowns.isHostSnoozed(request.accountId, request.targetHost, request.detectedAtMs)) return@launch
                    val pending = PendingApproval(request, account.displayName, false, outcome.reason, outcome.allowQuickActions)
                    pendingStore.upsert(pending)
                    onNotifyPending?.invoke(pending)
                }
            }
        }
    }

    fun setAutoApproveLevel(accountId: String, level: AutoApproveLevel) {
        levelCache.set(accountId, level)
        reevaluatePendingForAccount(accountId)
    }

    fun onAutoApproveLevelPersisted(accountId: String, level: AutoApproveLevel) {
        levelCache.clearIfMatches(accountId, level)
    }

    fun clearCachedLevel(accountId: String) {
        levelCache.clear(accountId)
    }

    fun reevaluatePendingForAccount(accountId: String) {
        val current = pendingStore.items.value.filter { it.request.accountId == accountId && !it.isHardBlocked }
        current.forEach { handleCardDetected(it.request, bypassCooldown = true) }
        onRescanInWebView?.invoke(accountId)
    }

    fun handleBannerDetected(accountId: String, label: String) {
        if (cooldowns.tryExpandReviewBanner(accountId)) {
            onExpandBannerInWebView?.invoke(accountId, label)
        }
    }

    fun resolveManually(approvalId: String, decision: ApprovalDecision) {
        val pending = pendingStore.find(approvalId) ?: return
        val req = pending.request
        if (pending.isHardBlocked && (decision == ApprovalDecision.ALLOW || decision == ApprovalDecision.ALWAYS_ALLOW)) return
        val button = when (decision) {
            ApprovalDecision.ALLOW -> ButtonOption.ALLOW_ONCE
            ApprovalDecision.ALWAYS_ALLOW -> if (ButtonOption.ALWAYS_ALLOW in req.availableButtons) ButtonOption.ALWAYS_ALLOW else ButtonOption.ALLOW_ONCE
            ApprovalDecision.DENY, ApprovalDecision.BLOCKED, ApprovalDecision.SKIP, ApprovalDecision.FAILED -> ButtonOption.DENY
        }
        pendingStore.remove(approvalId)
        scope.launch {
            if (decision == ApprovalDecision.ALWAYS_ALLOW) {
                when (val host = ApprovalRuleValidator.normalizeAndValidate(req.category, req.targetHost)) {
                    is AppResult.Success -> approvalDao.upsertRule(ApprovalRuleEntity(UUID.randomUUID().toString(), req.accountId, req.category, host.value, decision = ApprovalDecision.ALWAYS_ALLOW, createdAtMs = System.currentTimeMillis()))
                    is AppResult.Failure -> Unit
                }
            } else if (decision == ApprovalDecision.DENY) {
                cooldowns.snoozeHost(req.accountId, req.targetHost)
            }
            approvalDao.insertAuditIgnore(AuditEventEntity(id = UUID.randomUUID().toString(), accountId = req.accountId, approvalId = req.approvalId, category = req.category, targetHost = req.targetHost, summary = req.summary, source = ApprovalSource.MANUAL, decision = decision, timestampMs = System.currentTimeMillis()))
            onExecuteInWebView?.invoke(req.accountId, req.approvalId, button)
        }
    }

    fun undoAudit(event: AuditEventEntity) {
        scope.launch {
            event.trustRuleId?.let { approvalDao.deleteRule(it) }
            approvalDao.markTrustRevoked(event.id)
        }
    }
}
