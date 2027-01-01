package com.bidunnn.musehub.feature.queue

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bidunnn.musehub.core.automation.ApprovalActionResult
import com.bidunnn.musehub.core.automation.toastLabel
import com.bidunnn.musehub.core.automation.ApprovalCoordinator
import com.bidunnn.musehub.core.automation.PendingApproval
import com.bidunnn.musehub.core.automation.PendingApprovalStore
import com.bidunnn.musehub.core.automation.TriggerSource
import com.bidunnn.musehub.core.database.AccountDao
import com.bidunnn.musehub.core.database.AccountEntity
import com.bidunnn.musehub.core.database.ApprovalDao
import com.bidunnn.musehub.core.database.ApprovalDecision
import com.bidunnn.musehub.core.database.AuditEventEntity
import com.bidunnn.musehub.core.database.TaskBoardEntity
import com.bidunnn.musehub.core.database.TaskDao
import com.bidunnn.musehub.core.ui.feedback.ToastManager
import com.bidunnn.musehub.core.ui.feedback.ToastSeverity
import com.bidunnn.musehub.core.webviewengine.WebViewPool
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class QueueViewModel @Inject constructor(
    accountDao: AccountDao,
    approvalDao: ApprovalDao,
    taskDao: TaskDao,
    pendingStore: PendingApprovalStore,
    private val coordinator: ApprovalCoordinator,
    private val toastManager: ToastManager,
    webViewPool: WebViewPool,
) : ViewModel() {
    val accounts: StateFlow<List<AccountEntity>> = accountDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val pending: StateFlow<List<PendingApproval>> = pendingStore.items

    val auditEvents: StateFlow<List<AuditEventEntity>> = approvalDao.observeRecentAudit(limit = 100)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val tasks: StateFlow<List<TaskBoardEntity>> = taskDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val warmAccountIds: StateFlow<Set<String>> = webViewPool.warmAccountIds

    private val _inFlightIds = MutableStateFlow<Set<String>>(emptySet())
    val inFlightIds: StateFlow<Set<String>> = _inFlightIds.asStateFlow()

    fun allow(approvalId: String) = resolve(approvalId, ApprovalDecision.ALLOW)
    fun alwaysAllow(approvalId: String) = resolve(approvalId, ApprovalDecision.ALWAYS_ALLOW)
    fun deny(approvalId: String) = resolve(approvalId, ApprovalDecision.DENY)

    private fun resolve(approvalId: String, decision: ApprovalDecision) {
        if (approvalId in _inFlightIds.value) return
        _inFlightIds.value = _inFlightIds.value + approvalId
        coordinator.resolveManually(approvalId, decision, TriggerSource.MANUAL_UI) { result ->
            viewModelScope.launch {
                _inFlightIds.value = _inFlightIds.value - approvalId
                toastFor(result)?.let { (text, severity) -> toastManager.show(text, severity) }
            }
        }
    }

    private fun toastFor(result: ApprovalActionResult): Pair<String, ToastSeverity>? = when (result) {
        is ApprovalActionResult.Executed -> result.toastLabel() to ToastSeverity.SUCCESS
        is ApprovalActionResult.AlreadyResolved -> "Already resolved in chat" to ToastSeverity.INFO
        is ApprovalActionResult.UnavailableSlept -> "Account is sleeping — open chat to resume & approve" to ToastSeverity.WARNING
        is ApprovalActionResult.UnavailableSlotProcess -> "Approval actions require opening this isolated slot" to ToastSeverity.WARNING
        ApprovalActionResult.HardBlocked -> "Blocked by Hard Safety Guard" to ToastSeverity.ERROR
        is ApprovalActionResult.Failed -> "Action failed: ${result.reason}" to ToastSeverity.ERROR
    }

    fun revokeTrust(event: AuditEventEntity) {
        coordinator.revokeTrust(event) { ok ->
            viewModelScope.launch {
                if (ok) toastManager.show("Trust rule revoked", ToastSeverity.SUCCESS)
                else toastManager.show("Unable to revoke trust rule", ToastSeverity.ERROR)
            }
        }
    }
}
