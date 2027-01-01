package com.bidunnn.musehub.feature.more

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bidunnn.musehub.core.backup.BackupOperation
import com.bidunnn.musehub.core.backup.BackupPhase
import com.bidunnn.musehub.core.backup.BackupProgress
import com.bidunnn.musehub.core.backup.BackupScope
import com.bidunnn.musehub.core.backup.BackupService
import com.bidunnn.musehub.core.backup.RestoreMode
import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.database.AccountDao
import com.bidunnn.musehub.core.database.AccountEntity
import com.bidunnn.musehub.core.database.DailyStatsEntity
import com.bidunnn.musehub.core.database.DownloadRecordEntity
import com.bidunnn.musehub.core.database.DownloadStatsDao
import com.bidunnn.musehub.core.database.QuotaAttributionItemEntity
import com.bidunnn.musehub.core.database.QuotaRepository
import com.bidunnn.musehub.core.database.QuotaSnapshotEntity
import com.bidunnn.musehub.core.ui.feedback.ToastManager
import com.bidunnn.musehub.core.ui.feedback.ToastSeverity
import com.bidunnn.musehub.core.webviewengine.QuotaRefreshResult
import com.bidunnn.musehub.core.webviewengine.WebViewPool
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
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
    private val quotaRepository: QuotaRepository,
    val clock: Clock,
    private val backupService: BackupService,
    private val toastManager: ToastManager,
    private val webViewPool: WebViewPool,
) : ViewModel() {
    private val fromDay = LocalDate.now(clock).toEpochDay() - 6L

    val accounts: StateFlow<List<AccountEntity>> = accountDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val quotaSnapshotsByAccount: StateFlow<Map<String, QuotaSnapshotEntity>> = quotaRepository.observeLatestByAccount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val downloads: StateFlow<List<DownloadRecordEntity>> = downloadStatsDao.observeDownloads()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val stats7d: StateFlow<List<DailyStatsEntity>> = downloadStatsDao.observeStatsSince(fromDay)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _backupProgress = MutableStateFlow<BackupProgress?>(null)
    val backupProgress: StateFlow<BackupProgress?> = _backupProgress.asStateFlow()

    fun observeAttributionItems(snapshotId: String): Flow<List<QuotaAttributionItemEntity>> =
        quotaRepository.observeAttributionItems(snapshotId)

    fun refreshQuota(account: AccountEntity): QuotaRefreshResult =
        webViewPool.refreshQuota(account.id, isSleeping = account.isSleeping)

    fun exportBackup(uri: Uri, passphrase: String, scope: BackupScope, accountId: String?, includeCookies: Boolean) {
        runBackup(
            operation = BackupOperation.EXPORT,
            execute = { onProgress ->
                backupService.exportToUri(
                    uri = uri,
                    passphrase = passphrase.toCharArray(),
                    scope = scope,
                    singleAccountId = accountId,
                    includeCookies = includeCookies,
                    onProgress = onProgress,
                )
            },
            onResult = { res ->
                when (res) {
                    is AppResult.Success -> toastManager.show(
                        "Encrypted .mhbak exported (${scope.name.lowercase()})",
                        ToastSeverity.SUCCESS,
                    )
                    is AppResult.Failure -> toastManager.show(
                        "Export failed: ${res.error.message}",
                        ToastSeverity.ERROR,
                    )
                }
            },
        )
    }

    fun importBackup(uri: Uri, passphrase: String, mode: RestoreMode) {
        runBackup(
            operation = BackupOperation.IMPORT,
            execute = { onProgress ->
                backupService.importFromUri(
                    uri = uri,
                    passphrase = passphrase.toCharArray(),
                    mode = mode,
                    onProgress = onProgress,
                )
            },
            onResult = { res ->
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
                        "Import failed: ${res.error.message}",
                        ToastSeverity.ERROR,
                    )
                }
            },
        )
    }

    private fun <T> runBackup(
        operation: BackupOperation,
        execute: suspend ((BackupProgress) -> Unit) -> AppResult<T>,
        onResult: (AppResult<T>) -> Unit,
    ) {
        if (_backupProgress.value != null) return
        val initialPhase = if (operation == BackupOperation.EXPORT) BackupPhase.SNAPSHOT else BackupPhase.READ
        _backupProgress.value = BackupProgress(operation, initialPhase)
        val label = if (operation == BackupOperation.EXPORT) "Export" else "Import"
        viewModelScope.launch {
            try {
                val result = execute { progress -> _backupProgress.value = progress }
                _backupProgress.value = null
                onResult(result)
            } catch (ce: CancellationException) {
                _backupProgress.value = null
                throw ce
            } catch (_: Throwable) {
                _backupProgress.value = null
                toastManager.show(
                    text = "$label failed unexpectedly",
                    severity = ToastSeverity.ERROR,
                )
            }
        }
    }
}
