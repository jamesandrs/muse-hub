package com.bidunnn.musehub.feature.more

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bidunnn.musehub.core.backup.BackupScope
import com.bidunnn.musehub.core.backup.BackupService
import com.bidunnn.musehub.core.backup.RestoreMode
import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.database.AccountDao
import com.bidunnn.musehub.core.database.AccountEntity
import com.bidunnn.musehub.core.database.DailyStatsEntity
import com.bidunnn.musehub.core.database.DownloadRecordEntity
import com.bidunnn.musehub.core.database.DownloadStatsDao
import com.bidunnn.musehub.core.ui.feedback.ToastManager
import com.bidunnn.musehub.core.ui.feedback.ToastSeverity
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class MoreViewModel @Inject constructor(
    accountDao: AccountDao,
    downloadStatsDao: DownloadStatsDao,
    private val backupService: BackupService,
    private val toastManager: ToastManager,
) : ViewModel() {
    private val fromDay = LocalDate.now().toEpochDay() - 6L

    val accounts: StateFlow<List<AccountEntity>> = accountDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val downloads: StateFlow<List<DownloadRecordEntity>> = downloadStatsDao.observeDownloads()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val stats7d: StateFlow<List<DailyStatsEntity>> = downloadStatsDao.observeStatsSince(fromDay)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    fun exportBackup(uri: Uri, passphrase: String, scope: BackupScope, accountId: String?, includeCookies: Boolean) {
        viewModelScope.launch {
            _busy.value = true
            val res = backupService.exportToUri(uri, passphrase.toCharArray(), scope, accountId, includeCookies)
            _busy.value = false
            when (res) {
                is AppResult.Success -> toastManager.show(
                    "Encrypted .mhbak exported (${scope.name.lowercase()})",
                    ToastSeverity.SUCCESS,
                )
                is AppResult.Failure -> toastManager.show(
                    res.error.message,
                    ToastSeverity.ERROR,
                    requiresAcknowledgment = true,
                )
            }
        }
    }

    fun importBackup(uri: Uri, passphrase: String, mode: RestoreMode) {
        viewModelScope.launch {
            _busy.value = true
            val res = backupService.importFromUri(uri, passphrase.toCharArray(), mode)
            _busy.value = false
            when (res) {
                is AppResult.Success -> {
                    val s = res.value
                    val dropped = if (s.droppedBlockedRules > 0) " (${s.droppedBlockedRules} blocked rule(s) dropped)" else ""
                    toastManager.show(
                        text = "Restored ${s.accountsAdded} account(s), ${s.rulesAdded} rule(s)$dropped",
                        severity = if (s.droppedBlockedRules > 0) ToastSeverity.WARNING else ToastSeverity.SUCCESS,
                    )
                }
                is AppResult.Failure -> toastManager.show(
                    res.error.message,
                    ToastSeverity.ERROR,
                    requiresAcknowledgment = true,
                )
            }
        }
    }
}
