package com.bidunnn.musehub

import com.bidunnn.musehub.core.automation.ApprovalCoordinator
import com.bidunnn.musehub.core.automation.ApprovalEventBus
import com.bidunnn.musehub.core.common.quota.QuotaUsageExtractor
import com.bidunnn.musehub.core.database.AccountDao
import com.bidunnn.musehub.core.database.QuotaRepository
import com.bidunnn.musehub.core.webviewengine.WebDiagEvent
import com.bidunnn.musehub.core.webviewengine.WebDiagKind
import com.bidunnn.musehub.core.webviewengine.WebDiagnosticsStore
import com.bidunnn.musehub.core.webviewengine.WebViewPool
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Singleton
class AutomationWiring @Inject constructor(
    private val webViewPool: WebViewPool,
    private val approvalCoordinator: ApprovalCoordinator,
    private val notifications: MuseHubNotifications,
    private val prefs: AppPreferences,
    private val approvalEventBus: ApprovalEventBus,
    private val quotaRepository: QuotaRepository,
    private val quotaExtractor: QuotaUsageExtractor,
    private val accountDao: AccountDao,
    private val diagnosticsStore: WebDiagnosticsStore,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var wired = false

    @Volatile
    private var hidePreviews: Boolean = false

    fun wire() {
        if (wired) return
        wired = true
        webViewPool.onApprovalCard = { req -> approvalCoordinator.handleCardDetected(req) }
        webViewPool.onApprovalCardGone = { accountId, approvalId -> approvalCoordinator.onCardGone(accountId, approvalId) }
        webViewPool.onApprovalBanner = { id, label -> approvalCoordinator.handleBannerDetected(id, label) }
        webViewPool.onApprovalOpenerResult = { id, signal, count ->
            approvalCoordinator.onOpenerResult(id, signal, count)
        }
        webViewPool.onApprovalOpenerClick = { id, diagnostic ->
            diagnosticsStore.record(
                id,
                WebDiagEvent(
                    kind = WebDiagKind.AUTO_OPEN,
                    atMs = System.currentTimeMillis(),
                    host = "muse.ai",
                    detail = diagnostic.toDetail(),
                    callbackSource = "auto_open",
                    resourceType = "opener",
                ),
            )
        }
        webViewPool.onApprovalSnapshot = { accountId, liveIds, hasBanner, panelOpen ->
            approvalCoordinator.onSnapshot(accountId, liveIds, hasBanner, panelOpen)
        }
        webViewPool.onWebViewSleep = { accountId -> approvalCoordinator.onAccountSleeping(accountId) }
        webViewPool.onMainFrameNavigation = { accountId -> approvalCoordinator.onMainFrameNavigation(accountId) }
        webViewPool.onQuotaRawPayload = { accountId, payload ->
            val result = quotaExtractor.extractWithDiagnostic(payload)
            val reading = result.reading
            val unmatchedKeys = com.bidunnn.musehub.core.common.quota.QuotaSchemaKeys.sanitize(result.unmatchedKeys)
            val detail = "source=parse status=${if (reading != null) "ok" else "failed"}" +
                " stage=${result.reason ?: "matched_fields"}" +
                " matched=${result.matchedFields.joinToString(",")}" +
                " unmatched=${result.unmatchedFields.joinToString(",")}" +
                (if (unmatchedKeys.isNotEmpty()) " unmatchedKeys=${unmatchedKeys.joinToString(",")}" else "") +
                " lastRead=${payload.capturedAtMs}"
            diagnosticsStore.record(
                accountId,
                WebDiagEvent(
                    kind = WebDiagKind.QUOTA_PROBE,
                    atMs = payload.capturedAtMs,
                    host = "muse.ai",
                    detail = detail,
                    callbackSource = "quota_parse",
                    resourceType = "parser",
                    errorSymbol = result.reason,
                ),
            )
            if (reading != null) {
                scope.launch { quotaRepository.recordReading(accountId, reading) }
            }
        }
        webViewPool.onAvatarSuccess = { accountId, localPath, sourceUrl, source, fetchedAtMs ->
            scope.launch { accountDao.updateAvatarSuccess(accountId, localPath, sourceUrl, source, fetchedAtMs) }
        }
        webViewPool.onAvatarFailure = { accountId, failedAtMs, failureCount ->
            scope.launch { accountDao.updateAvatarFailure(accountId, failedAtMs, failureCount) }
        }
        approvalCoordinator.onExecuteInWebView = { id, apId, btn, onResult ->
            webViewPool.executeApprovalDecision(id, apId, btn, onResult)
        }
        approvalCoordinator.onExecuteVerifiedInWebView = { id, apId, btn, onResult ->
            webViewPool.executeApprovalDecisionVerified(id, apId, btn, onResult)
        }
        approvalCoordinator.isWarmProvider = { id -> webViewPool.isWarm(id) }
        approvalCoordinator.onExpandBannerInWebView = { id, label -> webViewPool.expandApprovalBanner(id, label) }
        approvalCoordinator.onRescanInWebView = { id -> webViewPool.rescanApprovals(id) }
        approvalCoordinator.onNotifyPending = { item -> notifications.showPendingApproval(item, hidePreviews = hidePreviews) }
        scope.launch {
            prefs.hideNotificationPreviews.collect { hidePreviews = it }
        }
        scope.launch {
            approvalEventBus.events.collect { event -> notifications.cancelApproval(event.approvalId) }
        }
        scope.launch {
            while (isActive) {
                delay(60_000L)
                val accounts = withContext(Dispatchers.IO) { accountDao.getAll() }
                val now = System.currentTimeMillis()
                accounts.forEach { acc ->
                    webViewPool.refreshQuotaIfResetDue(acc.id, acc.quotaResetAtUtcMs, now)
                }
            }
        }
    }
}
