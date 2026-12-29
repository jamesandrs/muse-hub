package com.bidunnn.musehub.core.automation

import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.database.AccountDao
import com.bidunnn.musehub.core.database.ApprovalDao
import com.bidunnn.musehub.core.database.ApprovalDecision
import com.bidunnn.musehub.core.database.ApprovalRuleEntity
import com.bidunnn.musehub.core.database.ApprovalRuleValidator
import com.bidunnn.musehub.core.database.ApprovalSource
import com.bidunnn.musehub.core.database.AuditEventEntity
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
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cooldowns = CooldownTracker()

    var onExecuteInWebView: ((accountId: String, approvalId: String, button: ButtonOption) -> Unit)? = null
    var onExpandBannerInWebView: ((accountId: String, label: String) -> Unit)? = null
    var onNotifyPending: ((PendingApproval) -> Unit)? = null

    fun handleCardDetected(request: ApprovalRequest) {
        if (!cooldowns.tryAcquireCard(request.approvalId, request.detectedAtMs)) return
        scope.launch {
            val account = accountDao.getById(request.accountId) ?: return@launch
            val rules = approvalDao.getRules(request.accountId)
            when (val outcome = ApprovalPolicyEngine.evaluate(request, account.autoApproveLevel, rules)) {
                is DecisionOutcome.AutoApprove -> {
                    val src = if (outcome.tierLabel == "AUTO_L3") ApprovalSource.AUTO_L3 else ApprovalSource.AUTO_L2
                    val decision = if (outcome.chosenButton == ButtonOption.ALLOW_ONCE) ApprovalDecision.ALLOW else ApprovalDecision.ALWAYS_ALLOW
                    approvalDao.insertAuditIgnore(
                        AuditEventEntity(
                            id = UUID.randomUUID().toString(),
                            accountId = request.accountId,
                            approvalId = request.approvalId,
                            category = request.category,
                            host = request.host,
                            summary = request.summary,
                            source = src,
                            decision = decision,
                            timestampMs = request.detectedAtMs,
                            canUndo = true,
                        ),
                    )
                    onExecuteInWebView?.invoke(request.accountId, request.approvalId, outcome.chosenButton)
                }
                is DecisionOutcome.AutoDeny -> {
                    approvalDao.insertAuditIgnore(
                        AuditEventEntity(
                            id = UUID.randomUUID().toString(),
                            accountId = request.accountId,
                            approvalId = request.approvalId,
                            category = request.category,
                            host = request.host,
                            summary = outcome.reason,
                            source = ApprovalSource.AUTO_L2,
                            decision = ApprovalDecision.DENY,
                            timestampMs = request.detectedAtMs,
                            canUndo = true,
                        ),
                    )
                    onExecuteInWebView?.invoke(request.accountId, request.approvalId, ButtonOption.DENY)
                }
                is DecisionOutcome.HardBlocked -> {
                    val pending = PendingApproval(request, account.displayName, true, outcome.reason, allowQuickActions = false)
                    pendingStore.upsert(pending)
                    approvalDao.insertAuditIgnore(
                        AuditEventEntity(
                            id = UUID.randomUUID().toString(),
                            accountId = request.accountId,
                            approvalId = request.approvalId,
                            category = request.category,
                            host = request.host,
                            summary = outcome.reason,
                            source = ApprovalSource.HARD_BLOCKED,
                            decision = ApprovalDecision.BLOCKED,
                            timestampMs = request.detectedAtMs,
                            canUndo = false,
                        ),
                    )
                    onNotifyPending?.invoke(pending)
                }
                is DecisionOutcome.NotifyOnly -> {
                    if (cooldowns.isHostSnoozed(request.accountId, request.host, request.detectedAtMs)) return@launch
                    val pending = PendingApproval(request, account.displayName, false, outcome.reason, outcome.allowQuickActions)
                    pendingStore.upsert(pending)
                    onNotifyPending?.invoke(pending)
                }
            }
        }
    }

    fun handleBannerDetected(accountId: String, label: String) {
        if (cooldowns.tryExpandReviewBanner(accountId)) {
            onExpandBannerInWebView?.invoke(accountId, label)
        }
    }

    fun resolveManually(approvalId: String, decision: ApprovalDecision) {
        val pending = pendingStore.find(approvalId) ?: return
        val req = pending.request
        // Structural guard: NEVER allow one-tap Allow / AlwaysAllow on hard-blocked cards
        if (pending.isHardBlocked && (decision == ApprovalDecision.ALLOW || decision == ApprovalDecision.ALWAYS_ALLOW)) {
            return
        }
        val button = when (decision) {
            ApprovalDecision.ALLOW -> ButtonOption.ALLOW_ONCE
            ApprovalDecision.ALWAYS_ALLOW -> if (ButtonOption.ALWAYS_ALLOW in req.availableButtons) ButtonOption.ALWAYS_ALLOW else ButtonOption.ALLOW_ONCE
            ApprovalDecision.DENY, ApprovalDecision.BLOCKED -> ButtonOption.DENY
        }
        pendingStore.remove(approvalId)
        scope.launch {
            if (decision == ApprovalDecision.ALWAYS_ALLOW) {
                when (val host = ApprovalRuleValidator.normalizeAndValidate(req.category, req.host)) {
                    is AppResult.Success -> approvalDao.upsertRule(
                        ApprovalRuleEntity(
                            id = UUID.randomUUID().toString(),
                            accountId = req.accountId,
                            category = req.category,
                            hostPattern = host.value,
                            decision = ApprovalDecision.ALWAYS_ALLOW,
                            createdAtMs = System.currentTimeMillis(),
                        ),
                    )
                    is AppResult.Failure -> Unit
                }
            } else if (decision == ApprovalDecision.DENY) {
                cooldowns.snoozeHost(req.accountId, req.host)
            }
            approvalDao.insertAuditIgnore(
                AuditEventEntity(
                    id = UUID.randomUUID().toString(),
                    accountId = req.accountId,
                    approvalId = req.approvalId,
                    category = req.category,
                    host = req.host,
                    summary = req.summary,
                    source = ApprovalSource.MANUAL,
                    decision = decision,
                    timestampMs = System.currentTimeMillis(),
                    canUndo = decision == ApprovalDecision.ALWAYS_ALLOW,
                ),
            )
            onExecuteInWebView?.invoke(req.accountId, req.approvalId, button)
        }
    }

    fun undoAudit(event: AuditEventEntity) {
        scope.launch {
            approvalDao.markAuditUndone(event.id)
            val rules = approvalDao.getRules(event.accountId)
            rules.filter { it.category == event.category && it.hostPattern == event.host.lowercase() }
                .forEach { approvalDao.deleteRule(it.id) }
        }
    }
}
