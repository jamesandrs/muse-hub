package com.bidunnn.musehub.core.automation

import androidx.annotation.VisibleForTesting
import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.database.AccountDao
import com.bidunnn.musehub.core.database.AccountEntity
import com.bidunnn.musehub.core.database.ApprovalDao
import com.bidunnn.musehub.core.database.ApprovalDecision
import com.bidunnn.musehub.core.database.ApprovalRuleEntity
import com.bidunnn.musehub.core.database.ApprovalRuleValidator
import com.bidunnn.musehub.core.database.ApprovalSource
import com.bidunnn.musehub.core.database.AuditEventEntity
import com.bidunnn.musehub.core.database.AutoApproveLevel
import com.bidunnn.musehub.core.database.IsolationMode
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.logging.Level
import java.util.logging.Logger
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

@Singleton
class ApprovalCoordinator @Inject constructor(
    private val accountDao: AccountDao,
    private val approvalDao: ApprovalDao,
    private val pendingStore: PendingApprovalStore,
    private val levelCache: ApprovalLevelCache,
    private val eventBus: ApprovalEventBus,
    private val appStateTracker: AppStateTracker,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cooldowns = CooldownTracker()
    private val openerGate = PendingApprovalOpenerGate()
    private val handledApprovalIds = ConcurrentHashMap.newKeySet<String>()
    private val domGoneCooldownUntil = ConcurrentHashMap<String, Long>()
    private val queues = ConcurrentHashMap<String, Channel<WorkItem>>()
    private val logger: Logger = Logger.getLogger("ApprovalCoordinator")

    @VisibleForTesting
    internal var testScope: CoroutineScope? = null

    var onExecuteInWebView: ((accountId: String, approvalId: String, button: ButtonOption, onResult: (Boolean) -> Unit) -> Unit)? = null
    var onExecuteVerifiedInWebView: ((accountId: String, approvalId: String, button: ButtonOption, onResult: (ApprovalExecResult) -> Unit) -> Unit)? = null
    var isWarmProvider: ((accountId: String) -> Boolean)? = null
    var onExpandBannerInWebView: ((accountId: String, label: String) -> Unit)? = null
    var onRescanInWebView: ((accountId: String) -> Unit)? = null
    var onNotifyPending: ((PendingApproval) -> Unit)? = null

    private sealed interface WorkItem {
        data class Card(
            val request: ApprovalRequest,
            val bypassCooldown: Boolean,
            val triggerOverride: TriggerSource? = null,
        ) : WorkItem

        data class Manual(
            val pending: PendingApproval,
            val decision: ApprovalDecision,
            val trigger: TriggerSource,
            val onResult: ((ApprovalActionResult) -> Unit)? = null,
        ) : WorkItem
    }

    private fun activeScope(): CoroutineScope = testScope ?: scope

    private fun enqueue(accountId: String, item: WorkItem) {
        val channel = queues.computeIfAbsent(accountId) {
            val created = Channel<WorkItem>(Channel.UNLIMITED)
            activeScope().launch {
                try {
                    for (work in created) {
                        runCatching { process(work) }.onFailure { t ->
                            logger.log(Level.WARNING, "Approval work failed: ${t.javaClass.simpleName}")
                            if (work is WorkItem.Manual) work.onResult?.invoke(ApprovalActionResult.Failed(t.javaClass.simpleName))
                        }
                        delay(CARD_SETTLE_DELAY_MS)
                    }
                } finally {
                    queues.remove(accountId, created)
                }
            }
            created
        }
        channel.trySend(item)
    }

    private suspend fun process(work: WorkItem) {
        when (work) {
            is WorkItem.Card -> processCard(work.request, work.bypassCooldown, work.triggerOverride)
            is WorkItem.Manual -> processManual(work.pending, work.decision, work.trigger, work.onResult)
        }
    }

    fun handleCardDetected(request: ApprovalRequest, bypassCooldown: Boolean = false) {
        enqueue(request.accountId, WorkItem.Card(request, bypassCooldown))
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
        val appState = currentAppState()
        current.forEach { pending ->
            enqueue(
                accountId,
                WorkItem.Card(
                    request = pending.request.copy(
                        triggerSource = TriggerSource.MANUAL_TOGGLE,
                        appState = appState,
                    ),
                    bypassCooldown = true,
                    triggerOverride = TriggerSource.MANUAL_TOGGLE,
                ),
            )
        }
        onRescanInWebView?.invoke(accountId)
    }

    fun handleBannerDetected(accountId: String, label: String, nowMs: Long = System.currentTimeMillis()) {
        val signal = PendingBannerSignal.parse(label) ?: return
        if (!openerGate.isAllowed(accountId, signal, nowMs)) return
        if (!cooldowns.tryExpandReviewBanner(accountId, nowMs)) return
        openerGate.markOpened(accountId, signal)
        onExpandBannerInWebView?.invoke(accountId, signal.wire)
    }

    fun onOpenerResult(
        accountId: String,
        pendingSignal: String,
        pendingCount: Int,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val signal = PendingBannerSignal.parse(pendingSignal) ?: return
        openerGate.onPanelResult(accountId, signal, pendingCount, nowMs)
    }

    fun resolveManually(
        approvalId: String,
        decision: ApprovalDecision,
        triggerSource: TriggerSource = TriggerSource.MANUAL_UI,
        onResult: ((ApprovalActionResult) -> Unit)? = null,
    ) {
        val pending = pendingStore.find(approvalId)
        if (pending == null) {
            onResult?.invoke(ApprovalActionResult.AlreadyResolved(approvalId))
            return
        }
        if (pending.isHardBlocked && (decision == ApprovalDecision.ALLOW || decision == ApprovalDecision.ALWAYS_ALLOW)) {
            onResult?.invoke(ApprovalActionResult.HardBlocked)
            return
        }
        enqueue(pending.request.accountId, WorkItem.Manual(pending, decision, triggerSource, onResult))
    }

    fun onCardGone(accountId: String, approvalId: String) {
        pendingStore.remove(approvalId)
        val key = key(accountId, approvalId)
        if (key in handledApprovalIds) return
        domGoneCooldownUntil[key] = System.currentTimeMillis() + DOM_GONE_COOLDOWN_MS
        eventBus.emit(ApprovalResolvedEvent(accountId, approvalId, ResolutionSource.DOM_GONE))
    }

    fun onSnapshot(
        accountId: String,
        liveIds: Set<String>,
        hasBanner: Boolean,
        panelOpen: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val removed = pendingStore.reconcileAccount(
            accountId = accountId,
            liveIds = liveIds,
            hasCollapsedBanner = hasBanner && !panelOpen && liveIds.isEmpty(),
            graceMs = PendingApprovalStore.DEFAULT_GRACE_MS,
            nowMs = nowMs,
        )
        removed.forEach { item ->
            val id = item.request.approvalId
            val key = key(accountId, id)
            if (key !in handledApprovalIds) {
                domGoneCooldownUntil[key] = nowMs + DOM_GONE_COOLDOWN_MS
                eventBus.emit(ApprovalResolvedEvent(accountId, id, ResolutionSource.DOM_GONE))
            }
        }
    }

    fun onAccountSleeping(accountId: String) {
        pendingStore.clearAccount(accountId)
        openerGate.clear(accountId)
    }

    fun onMainFrameNavigation(accountId: String) {
        pendingStore.resetGrace(accountId)
    }

    fun revokeTrust(event: AuditEventEntity, onDone: ((Boolean) -> Unit)? = null) {
        if (!event.createdTrustRule) {
            onDone?.invoke(false)
            return
        }
        activeScope().launch {
            val ok = runCatching {
                event.trustRuleId?.let { approvalDao.deleteRule(it) }
                approvalDao.markTrustRevoked(event.id)
            }.isSuccess
            onDone?.invoke(ok)
        }
    }

    private suspend fun processCard(
        request: ApprovalRequest,
        bypassCooldown: Boolean,
        triggerOverride: TriggerSource?,
    ) {
        val key = key(request.accountId, request.approvalId)
        if (key in handledApprovalIds) return
        val goneUntil = domGoneCooldownUntil[key] ?: 0L
        if (System.currentTimeMillis() < goneUntil) return
        if (!bypassCooldown && !cooldowns.tryAcquireCard(request.approvalId, request.detectedAtMs)) return
        val account = accountDao.getById(request.accountId) ?: return
        val rules = approvalDao.getRules(request.accountId)
        val level = levelCache.current(request.accountId, account.autoApproveLevel)
        when (val outcome = ApprovalPolicyEngine.evaluate(request, level, rules)) {
            is DecisionOutcome.AutoApprove -> {
                pendingStore.remove(request.approvalId)
                val source = if (outcome.tierLabel == "AUTO_L3") ApprovalSource.AUTO_L3 else ApprovalSource.AUTO_L2
                val decision = if (outcome.chosenButton == ButtonOption.ALLOW_ONCE) ApprovalDecision.ALLOW else ApprovalDecision.ALWAYS_ALLOW
                val ok = executeButton(request.accountId, request.approvalId, outcome.chosenButton) == ExecOutcome.Ok
                if (ok) {
                    handledApprovalIds.add(key)
                    writeAudit(
                        request = request,
                        account = account,
                        level = level,
                        source = source,
                        decision = decision,
                        button = outcome.chosenButton,
                        createdTrustRule = false,
                        trustRuleId = null,
                        trustRuleScope = null,
                        outcomeStatus = "executed",
                        reason = null,
                        errorDetail = null,
                        bypassCooldown = bypassCooldown,
                        triggerOverride = triggerOverride,
                    )
                    eventBus.emit(ApprovalResolvedEvent(request.accountId, request.approvalId, ResolutionSource.AUTO_APPROVE))
                } else {
                    pendingStore.upsert(
                        PendingApproval(
                            request = request,
                            accountName = account.displayName,
                            isHardBlocked = false,
                            reason = "Auto-approve click failed",
                            allowQuickActions = true,
                        ),
                    )
                    writeAudit(
                        request = request,
                        account = account,
                        level = level,
                        source = source,
                        decision = ApprovalDecision.FAILED,
                        button = outcome.chosenButton,
                        createdTrustRule = false,
                        trustRuleId = null,
                        trustRuleScope = null,
                        outcomeStatus = "failed",
                        reason = null,
                        errorDetail = "button_not_found_or_detached",
                        bypassCooldown = bypassCooldown,
                        triggerOverride = triggerOverride,
                    )
                }
            }
            is DecisionOutcome.AutoDeny -> {
                val ok = executeButton(request.accountId, request.approvalId, ButtonOption.DENY) == ExecOutcome.Ok
                if (ok) {
                    pendingStore.remove(request.approvalId)
                    handledApprovalIds.add(key)
                    writeAudit(
                        request = request,
                        account = account,
                        level = level,
                        source = ApprovalSource.AUTO_L2,
                        decision = ApprovalDecision.DENY,
                        button = ButtonOption.DENY,
                        createdTrustRule = false,
                        trustRuleId = null,
                        trustRuleScope = null,
                        outcomeStatus = "executed",
                        reason = outcome.reason,
                        errorDetail = null,
                        bypassCooldown = bypassCooldown,
                        triggerOverride = triggerOverride,
                    )
                    eventBus.emit(ApprovalResolvedEvent(request.accountId, request.approvalId, ResolutionSource.AUTO_DENY))
                } else {
                    writeAudit(
                        request = request,
                        account = account,
                        level = level,
                        source = ApprovalSource.AUTO_L2,
                        decision = ApprovalDecision.FAILED,
                        button = ButtonOption.DENY,
                        createdTrustRule = false,
                        trustRuleId = null,
                        trustRuleScope = null,
                        outcomeStatus = "failed",
                        reason = outcome.reason,
                        errorDetail = "button_not_found_or_detached",
                        bypassCooldown = bypassCooldown,
                        triggerOverride = triggerOverride,
                    )
                }
            }
            is DecisionOutcome.HardBlocked -> {
                val pending = PendingApproval(request, account.displayName, true, outcome.reason, allowQuickActions = false)
                pendingStore.upsert(pending)
                writeAudit(
                    request = request,
                    account = account,
                    level = level,
                    source = ApprovalSource.HARD_BLOCKED,
                    decision = ApprovalDecision.BLOCKED,
                    button = null,
                    createdTrustRule = false,
                    trustRuleId = null,
                    trustRuleScope = null,
                    outcomeStatus = "blocked",
                    reason = outcome.reason,
                    errorDetail = null,
                    bypassCooldown = bypassCooldown,
                    triggerOverride = triggerOverride,
                )
                onNotifyPending?.invoke(pending)
            }
            is DecisionOutcome.NotifyOnly -> {
                if (!bypassCooldown && cooldowns.isHostSnoozed(request.accountId, request.targetHost, request.detectedAtMs)) return
                val pending = PendingApproval(request, account.displayName, false, outcome.reason, outcome.allowQuickActions)
                pendingStore.upsert(pending)
                onNotifyPending?.invoke(pending)
            }
        }
    }

    private suspend fun processManual(
        pending: PendingApproval,
        decision: ApprovalDecision,
        trigger: TriggerSource,
        onResult: ((ApprovalActionResult) -> Unit)?,
    ) {
        val request = pending.request
        val isAllowDecision = decision == ApprovalDecision.ALLOW || decision == ApprovalDecision.ALWAYS_ALLOW
        val safetyReason = if (isAllowDecision) HardSafetyGuard.blockReason(request) else null
        if (safetyReason != null || (pending.isHardBlocked && isAllowDecision)) {
            onResult?.invoke(ApprovalActionResult.HardBlocked)
            return
        }
        val key = key(request.accountId, request.approvalId)
        if (key in handledApprovalIds) {
            onResult?.invoke(ApprovalActionResult.AlreadyResolved(request.approvalId))
            return
        }
        val account = accountDao.getById(request.accountId)
        if (account == null) {
            onResult?.invoke(ApprovalActionResult.Failed("account_missing"))
            return
        }
        if (account.isolationMode == IsolationMode.DEDICATED_SLOT) {
            onResult?.invoke(ApprovalActionResult.UnavailableSlotProcess(account.id))
            return
        }
        if (account.isSleeping) {
            onResult?.invoke(ApprovalActionResult.UnavailableSlept(account.id))
            return
        }
        if (isWarmProvider?.invoke(account.id) == false) {
            onResult?.invoke(ApprovalActionResult.UnavailableSlept(account.id))
            return
        }
        val level = levelCache.current(request.accountId, account.autoApproveLevel)
        val button = when (decision) {
            ApprovalDecision.ALLOW -> ButtonOption.ALLOW_ONCE
            ApprovalDecision.ALWAYS_ALLOW -> if (ButtonOption.ALWAYS_ALLOW in request.availableButtons) ButtonOption.ALWAYS_ALLOW else ButtonOption.ALLOW_ONCE
            ApprovalDecision.DENY, ApprovalDecision.BLOCKED, ApprovalDecision.SKIP, ApprovalDecision.FAILED -> ButtonOption.DENY
        }
        val outcome = executeButton(request.accountId, request.approvalId, button)
        when (outcome) {
            ExecOutcome.Ok -> {
                var createdTrustRule = false
                var trustRuleId: String? = null
                var trustRuleScope: String? = null
                var ruleError: String? = null
                if (decision == ApprovalDecision.ALWAYS_ALLOW) {
                    when (val host = ApprovalRuleValidator.normalizeAndValidate(request.category, request.targetHost)) {
                        is AppResult.Success -> {
                            val existing = approvalDao.getRules(request.accountId).firstOrNull {
                                it.category == request.category && it.hostPattern == host.value
                            }
                            val rule = existing?.copy(decision = ApprovalDecision.ALWAYS_ALLOW)
                                ?: ApprovalRuleEntity(
                                    id = UUID.randomUUID().toString(),
                                    accountId = request.accountId,
                                    category = request.category,
                                    hostPattern = host.value,
                                    includeSubdomains = false,
                                    decision = ApprovalDecision.ALWAYS_ALLOW,
                                    createdAtMs = System.currentTimeMillis(),
                                )
                            approvalDao.upsertRule(rule)
                            createdTrustRule = true
                            trustRuleId = rule.id
                            trustRuleScope = "${request.category.name} · ${host.value}"
                        }
                        is AppResult.Failure -> {
                            ruleError = host.error.message
                        }
                    }
                }
                if (decision == ApprovalDecision.DENY) {
                    cooldowns.snoozeHost(request.accountId, request.targetHost)
                }
                pendingStore.remove(request.approvalId)
                handledApprovalIds.add(key)
                writeAudit(
                    request = request,
                    account = account,
                    level = level,
                    source = ApprovalSource.MANUAL,
                    decision = decision,
                    button = button,
                    createdTrustRule = createdTrustRule,
                    trustRuleId = trustRuleId,
                    trustRuleScope = trustRuleScope,
                    outcomeStatus = "executed",
                    reason = null,
                    errorDetail = ruleError,
                    bypassCooldown = false,
                    triggerOverride = trigger,
                )
                val resolution = when (decision) {
                    ApprovalDecision.ALLOW, ApprovalDecision.ALWAYS_ALLOW -> ResolutionSource.MANUAL_ALLOW
                    else -> ResolutionSource.MANUAL_DENY
                }
                eventBus.emit(ApprovalResolvedEvent(request.accountId, request.approvalId, resolution))
                onResult?.invoke(ApprovalActionResult.Executed(request.approvalId, decision))
            }
            ExecOutcome.AlreadyGone -> {
                pendingStore.remove(request.approvalId)
                if (key !in handledApprovalIds) {
                    domGoneCooldownUntil[key] = System.currentTimeMillis() + DOM_GONE_COOLDOWN_MS
                    eventBus.emit(ApprovalResolvedEvent(request.accountId, request.approvalId, ResolutionSource.DOM_GONE))
                }
                onResult?.invoke(ApprovalActionResult.AlreadyResolved(request.approvalId))
            }
            ExecOutcome.NotWarm -> {
                onResult?.invoke(
                    if (account.isolationMode == IsolationMode.DEDICATED_SLOT) {
                        ApprovalActionResult.UnavailableSlotProcess(account.id)
                    } else {
                        ApprovalActionResult.UnavailableSlept(account.id)
                    },
                )
            }
            is ExecOutcome.Fail -> {
                writeAudit(
                    request = request,
                    account = account,
                    level = level,
                    source = ApprovalSource.MANUAL,
                    decision = ApprovalDecision.FAILED,
                    button = button,
                    createdTrustRule = false,
                    trustRuleId = null,
                    trustRuleScope = null,
                    outcomeStatus = "failed",
                    reason = null,
                    errorDetail = outcome.reason,
                    bypassCooldown = false,
                    triggerOverride = trigger,
                )
                onResult?.invoke(ApprovalActionResult.Failed(outcome.reason))
            }
        }
    }

    private sealed interface ExecOutcome {
        data object Ok : ExecOutcome
        data object AlreadyGone : ExecOutcome
        data object NotWarm : ExecOutcome
        data class Fail(val reason: String) : ExecOutcome
    }

    private suspend fun executeButton(accountId: String, approvalId: String, button: ButtonOption): ExecOutcome {
        val verified = onExecuteVerifiedInWebView
        if (verified != null) {
            val result = withTimeoutOrNull(EXECUTION_TIMEOUT_MS) {
                suspendCancellableCoroutine { cont ->
                    var resumed = false
                    val callback: (ApprovalExecResult) -> Unit = { r ->
                        if (!resumed) {
                            resumed = true
                            if (cont.isActive) cont.resume(r)
                        }
                    }
                    try {
                        verified(accountId, approvalId, button, callback)
                    } catch (t: Throwable) {
                        callback(ApprovalExecResult(false, t.javaClass.simpleName))
                    }
                }
            } ?: ApprovalExecResult(false, "exec_timeout")
            return when {
                result.ok -> ExecOutcome.Ok
                result.reason == "already_gone" -> ExecOutcome.AlreadyGone
                result.reason == "not_warm" -> ExecOutcome.NotWarm
                else -> ExecOutcome.Fail(result.reason.ifBlank { "button_not_found_or_detached" })
            }
        }
        val executor = onExecuteInWebView ?: return ExecOutcome.Fail("button_not_found_or_detached")
        val ok = withTimeoutOrNull(EXECUTION_TIMEOUT_MS) {
            suspendCancellableCoroutine { cont ->
                var resumed = false
                val callback: (Boolean) -> Unit = { ok ->
                    if (!resumed) {
                        resumed = true
                        if (cont.isActive) cont.resume(ok)
                    }
                }
                try {
                    executor(accountId, approvalId, button, callback)
                } catch (t: Throwable) {
                    callback(false)
                }
            }
        } ?: false
        return if (ok) ExecOutcome.Ok else ExecOutcome.Fail("button_not_found_or_detached")
    }

    private suspend fun writeAudit(
        request: ApprovalRequest,
        account: AccountEntity,
        level: AutoApproveLevel,
        source: ApprovalSource,
        decision: ApprovalDecision,
        button: ButtonOption?,
        createdTrustRule: Boolean,
        trustRuleId: String?,
        trustRuleScope: String?,
        outcomeStatus: String,
        reason: String?,
        errorDetail: String?,
        bypassCooldown: Boolean,
        triggerOverride: TriggerSource?,
    ) {
        val now = System.currentTimeMillis()
        val durationMs = (now - request.detectedAtMs).coerceAtLeast(0)
        val appState = if (request.appState == AppState.BACKGROUND || !appStateTracker.isForeground) {
            AppState.BACKGROUND
        } else {
            AppState.FOREGROUND
        }
        val row = AuditEventEntity(
            id = UUID.randomUUID().toString(),
            accountId = request.accountId,
            accountDisplayName = account.displayName,
            slotLabel = account.assignedSlotIndex?.let { ":slot$it" } ?: "shared",
            approvalId = request.approvalId,
            toolAction = AuditSanitizer.sanitizeText(request.toolAction) ?: "",
            category = request.category,
            targetHost = AuditSanitizer.sanitizeHost(request.targetHost) ?: "muse.ai",
            repository = AuditSanitizer.sanitizeText(request.repository),
            branchRef = AuditSanitizer.sanitizeText(request.branchRef),
            targetPath = AuditSanitizer.sanitizePath(request.targetPath),
            summary = AuditSanitizer.sanitizeText(request.summary) ?: "",
            source = source,
            decision = decision,
            policyLevel = level.name,
            createdTrustRule = createdTrustRule,
            trustRuleId = trustRuleId,
            trustRuleScope = trustRuleScope,
            buttonMatched = button?.let { request.buttonLabels[it] ?: it.name },
            matchStrategy = request.matchStrategy.wire,
            triggerSource = (triggerOverride ?: request.triggerSource).wire,
            appState = appState.wire,
            visibilityState = request.visibilityState,
            queuePosition = request.queuePosition,
            queueTotal = request.queueTotal,
            dedupeCooldownInfo = "approvalId:${request.approvalId};cardCooldownMs=5000;bypass=$bypassCooldown",
            outcomeStatus = outcomeStatus,
            reason = AuditSanitizer.sanitizeText(reason),
            errorDetail = AuditSanitizer.sanitizeText(errorDetail),
            durationMs = durationMs,
            timestampMs = now,
        )
        val inserted = approvalDao.insertAuditIgnore(row)
        if (inserted == -1L) {
            approvalDao.updateAuditOutcome(
                approvalId = request.approvalId,
                decision = decision,
                source = source,
                outcomeStatus = outcomeStatus,
                errorDetail = row.errorDetail,
                durationMs = durationMs,
                timestampMs = now,
                createdTrustRule = createdTrustRule,
                trustRuleId = trustRuleId,
                trustRuleScope = trustRuleScope,
                buttonMatched = row.buttonMatched,
            )
        }
    }

    private fun currentAppState(): AppState =
        if (appStateTracker.isForeground) AppState.FOREGROUND else AppState.BACKGROUND

    private fun key(accountId: String, approvalId: String): String = "$accountId|$approvalId"

    companion object {
        private const val CARD_SETTLE_DELAY_MS = 500L
        private const val EXECUTION_TIMEOUT_MS = 6_000L
        private const val DOM_GONE_COOLDOWN_MS = 5_000L
    }
}
