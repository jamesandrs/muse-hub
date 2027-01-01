package com.bidunnn.musehub.feature.queue

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class QueueViewModel @Inject constructor(
    accountDao: AccountDao,
    approvalDao: ApprovalDao,
    taskDao: TaskDao,
    pendingStore: PendingApprovalStore,
    private val coordinator: ApprovalCoordinator,
) : ViewModel() {
    val accounts: StateFlow<List<AccountEntity>> = accountDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val pending: StateFlow<List<PendingApproval>> = pendingStore.items

    val auditEvents: StateFlow<List<AuditEventEntity>> = approvalDao.observeRecentAudit(limit = 100)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val tasks: StateFlow<List<TaskBoardEntity>> = taskDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun allow(approvalId: String) = coordinator.resolveManually(approvalId, ApprovalDecision.ALLOW, TriggerSource.MANUAL_UI)
    fun alwaysAllow(approvalId: String) = coordinator.resolveManually(approvalId, ApprovalDecision.ALWAYS_ALLOW, TriggerSource.MANUAL_UI)
    fun deny(approvalId: String) = coordinator.resolveManually(approvalId, ApprovalDecision.DENY, TriggerSource.MANUAL_UI)
    fun revokeTrust(event: AuditEventEntity) = coordinator.revokeTrust(event)
}
