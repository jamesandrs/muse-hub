package com.bidunnn.musehub

import com.bidunnn.musehub.core.automation.ApprovalCoordinator
import com.bidunnn.musehub.core.automation.ApprovalEventBus
import com.bidunnn.musehub.core.common.quota.QuotaUsageExtractor
import com.bidunnn.musehub.core.database.QuotaRepository
import com.bidunnn.musehub.core.webviewengine.WebViewPool
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@Singleton
class AutomationWiring @Inject constructor(
    private val webViewPool: WebViewPool,
    private val approvalCoordinator: ApprovalCoordinator,
    private val notifications: MuseHubNotifications,
    private val prefs: AppPreferences,
    private val approvalEventBus: ApprovalEventBus,
    private val quotaRepository: QuotaRepository,
    private val quotaExtractor: QuotaUsageExtractor,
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
        webViewPool.onQuotaRawPayload = { accountId, payload ->
            val reading = quotaExtractor.extract(payload)
            if (reading != null) {
                scope.launch { quotaRepository.recordReading(accountId, reading) }
            }
        }
        approvalCoordinator.onExecuteInWebView = { id, apId, btn, onResult ->
            webViewPool.executeApprovalDecision(id, apId, btn, onResult)
        }
        approvalCoordinator.onExpandBannerInWebView = { id, label -> webViewPool.expandApprovalBanner(id, label) }
        approvalCoordinator.onRescanInWebView = { id -> webViewPool.rescanApprovals(id) }
        approvalCoordinator.onNotifyPending = { item -> notifications.showPendingApproval(item, hidePreviews = hidePreviews) }
        scope.launch {
            prefs.hideNotificationPreviews.collect { hidePreviews = it }
        }
        scope.launch {
            approvalEventBus.events.collect { event -> notifications.cancelApproval(event.approvalId) }
        }
    }
}
