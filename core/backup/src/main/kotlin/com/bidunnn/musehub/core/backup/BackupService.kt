package com.bidunnn.musehub.core.backup

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.room.withTransaction
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewFeature
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import com.bidunnn.musehub.core.automation.ApprovalLevelCache
import com.bidunnn.musehub.core.common.AppError
import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.database.AccountEntity
import com.bidunnn.musehub.core.database.ApprovalDecision
import com.bidunnn.musehub.core.database.ApprovalRuleEntity
import com.bidunnn.musehub.core.database.FolderEntity
import com.bidunnn.musehub.core.database.MuseHubDatabase
import com.bidunnn.musehub.core.database.SkillPromptEntity
import com.bidunnn.musehub.core.database.TaskBoardEntity
import com.bidunnn.musehub.core.database.TunnelConfigEntity
import com.bidunnn.musehub.core.database.VpnConflictPolicy
import com.bidunnn.musehub.core.security.SecretVault
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString

data class RestoreSummary(val accountsAdded: Int, val rulesAdded: Int, val droppedBlockedRules: Int, val scope: BackupScope)

internal suspend fun <T> withWipedPassphrase(
    passphrase: CharArray,
    operationMutex: Mutex,
    block: suspend () -> T,
): T = try {
    operationMutex.withLock { block() }
} finally {
    passphrase.fill('\u0000')
}

@Singleton
class BackupService @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: MuseHubDatabase,
    private val secretVault: SecretVault,
    private val levelCache: ApprovalLevelCache,
) {
    private val operationMutex = Mutex()

    suspend fun exportToUri(
        uri: Uri,
        passphrase: CharArray,
        scope: BackupScope,
        singleAccountId: String? = null,
        includeCookies: Boolean = false,
        onProgress: (BackupProgress) -> Unit = {},
    ): AppResult<Unit> = withWipedPassphrase(passphrase, operationMutex) {
        withContext(Dispatchers.Default) {
                onProgress(BackupProgress(BackupOperation.EXPORT, BackupPhase.SNAPSHOT))
                val payloadResult = withContext(Dispatchers.IO) {
                    buildPayload(scope, singleAccountId, includeCookies)
                }
                val payload = when (payloadResult) {
                    is AppResult.Success -> payloadResult.value
                    is AppResult.Failure -> return@withContext AppResult.Failure(payloadResult.error)
                }
                onProgress(BackupProgress(BackupOperation.EXPORT, BackupPhase.SERIALIZE))
                val rawJson = BackupJson.encodeToString(payload)
                onProgress(BackupProgress(BackupOperation.EXPORT, BackupPhase.ENCRYPT))
                val encrypted = when (val enc = MhbakCodec.encode(rawJson, passphrase, scope, includeCookies)) {
                    is AppResult.Success -> enc.value
                    is AppResult.Failure -> return@withContext enc
                }
                withContext(Dispatchers.IO) {
                    onProgress(BackupProgress(BackupOperation.EXPORT, BackupPhase.WRITE, 0f))
                    try {
                        val out = context.contentResolver.openOutputStream(uri)
                            ?: return@withContext AppResult.Failure(AppError.Io("Unable to open backup destination"))
                        out.use { stream ->
                            var offset = 0
                            val chunkSize = 64 * 1024
                            while (offset < encrypted.size) {
                                val count = minOf(chunkSize, encrypted.size - offset)
                                stream.write(encrypted, offset, count)
                                offset += count
                                onProgress(
                                    BackupProgress(
                                        BackupOperation.EXPORT,
                                        BackupPhase.WRITE,
                                        offset.toFloat() / encrypted.size,
                                    ),
                                )
                            }
                            if (encrypted.isEmpty()) {
                                onProgress(BackupProgress(BackupOperation.EXPORT, BackupPhase.WRITE, 1f))
                            }
                        }
                        AppResult.Success(Unit)
                    } catch (e: Exception) {
                        AppResult.Failure(AppError.Io("Backup write failed", e))
                    }
                }
            }
    }

    suspend fun importFromUri(
        uri: Uri,
        passphrase: CharArray,
        mode: RestoreMode,
        onProgress: (BackupProgress) -> Unit = {},
    ): AppResult<RestoreSummary> = withWipedPassphrase(passphrase, operationMutex) {
        withContext(Dispatchers.Default) {
                onProgress(BackupProgress(BackupOperation.IMPORT, BackupPhase.READ))
                val bytes = withContext(Dispatchers.IO) {
                    readBackupBytes(uri, onProgress)
                } ?: return@withContext AppResult.Failure(AppError.Io("Unable to read backup file"))
                onProgress(BackupProgress(BackupOperation.IMPORT, BackupPhase.DECRYPT))
                val decoded = when (val dec = MhbakCodec.decode(bytes, passphrase)) {
                    is AppResult.Success -> dec.value
                    is AppResult.Failure -> return@withContext dec
                }
                onProgress(BackupProgress(BackupOperation.IMPORT, BackupPhase.PARSE))
                val payload = try {
                    BackupJson.decodeFromString<BackupPayload>(decoded.payloadJson)
                } catch (_: Exception) {
                    return@withContext AppResult.Failure(AppError.Validation("Corrupt backup JSON payload"))
                }
                onProgress(BackupProgress(BackupOperation.IMPORT, BackupPhase.PLAN))
                val planResult = withContext(Dispatchers.IO) {
                    val existingAccounts = database.accountDao().getAll().map { it.toBackup() }
                    val existingAccountIds = existingAccounts.map { it.id }
                    val existingRules = if (existingAccountIds.isEmpty()) {
                        emptyList()
                    } else {
                        database.approvalDao().getAllRules()
                            .filter { it.accountId in existingAccountIds }
                            .map { it.toBackup() }
                    }
                    when (val p = BackupMergePlanner.plan(payload, existingAccounts, existingRules, mode)) {
                        is AppResult.Success -> AppResult.Success(existingAccounts to p.value)
                        is AppResult.Failure -> p
                    }
                }
                val (existingAccounts, plan) = when (planResult) {
                    is AppResult.Success -> planResult.value
                    is AppResult.Failure -> return@withContext AppResult.Failure(planResult.error)
                }
                val applyResult = withContext(Dispatchers.IO) {
                    applyRestore(payload, plan, existingAccounts, mode, onProgress)
                }
                if (applyResult is AppResult.Failure) {
                    return@withContext AppResult.Failure(applyResult.error)
                }
                if (decoded.includeCookies && payload.cookiesByProfileKey.isNotEmpty()) {
                    restoreCookiesOnMain(payload.cookiesByProfileKey, onProgress)
                }
                AppResult.Success(
                    RestoreSummary(
                        plan.accountsToUpsert.size,
                        plan.rulesToUpsert.size,
                        plan.droppedBlockedRules,
                        decoded.scope,
                    ),
                )
            }
    }

    private suspend fun applyRestore(
        payload: BackupPayload,
        plan: RestorePlan,
        existingAccounts: List<BackupAccount>,
        mode: RestoreMode,
        onProgress: (BackupProgress) -> Unit,
    ): AppResult<Unit> {
        val existingAccountIds = existingAccounts.map { it.id }
        (existingAccountIds + plan.accountsToUpsert.map { it.id }).forEach(levelCache::clear)
        val folderEntities = payload.folders.map { FolderEntity(it.id, it.name, it.sortOrder) }
        val accountEntities = plan.accountsToUpsert.map { it.toEntity() }
        val existingTunnelIds = database.tunnelDao().getAllIds().toSet()
        val tunnelEntities = payload.tunnelConfigs
            .filter { mode == RestoreMode.REPLACE || it.id !in existingTunnelIds }
            .map {
                TunnelConfigEntity(
                    it.id,
                    it.accountId,
                    it.kind,
                    it.targetRegionCode,
                    it.allowAnySupportedRegion,
                    it.killSwitchEnabled,
                    it.host,
                    it.port,
                    secretRef = it.secretRef,
                )
            }
        val ruleEntities = plan.rulesToUpsert.map { r ->
            val dec = runCatching { ApprovalDecision.valueOf(r.decision) }
                .getOrDefault(ApprovalDecision.ALWAYS_ALLOW)
            ApprovalRuleEntity(
                r.id,
                r.accountId,
                r.category,
                r.hostPattern,
                r.includeSubdomains,
                r.recipientScope,
                dec,
                r.createdAtMs,
            )
        }
        val skillEntities = payload.skillsPrompts.map {
            SkillPromptEntity(
                it.id,
                it.kind,
                it.title,
                it.slashCommand,
                it.format,
                it.body,
                "[]",
                it.isPinned,
                it.updatedAtMs,
            )
        }
        val taskEntities = payload.tasks.map {
            TaskBoardEntity(it.id, it.accountId, it.title, it.status, it.linkedChatUrl, it.updatedAtMs)
        }
        val totalRows = folderEntities.size + accountEntities.size + tunnelEntities.size +
            ruleEntities.size + skillEntities.size + taskEntities.size
        var completedRows = 0
        fun reportBatch(size: Int) {
            if (size == 0 || totalRows == 0) return
            completedRows += size
            onProgress(
                BackupProgress(
                    BackupOperation.IMPORT,
                    BackupPhase.APPLY_DB,
                    completedRows.toFloat() / totalRows,
                ),
            )
        }
        onProgress(BackupProgress(BackupOperation.IMPORT, BackupPhase.APPLY_DB, if (totalRows == 0) 1f else 0f))
        database.withTransaction {
            if (mode == RestoreMode.REPLACE && existingAccountIds.isNotEmpty()) {
                database.approvalDao().deleteRulesForAccounts(existingAccountIds)
                database.accountDao().deleteByIds(existingAccountIds)
            }
            if (folderEntities.isNotEmpty()) {
                database.folderDao().upsertAll(folderEntities)
                reportBatch(folderEntities.size)
            }
            if (accountEntities.isNotEmpty()) {
                database.accountDao().upsertAll(accountEntities)
                reportBatch(accountEntities.size)
            }
            if (tunnelEntities.isNotEmpty()) {
                database.tunnelDao().upsertAll(tunnelEntities)
                reportBatch(tunnelEntities.size)
            }
            if (ruleEntities.isNotEmpty()) {
                database.approvalDao().upsertRules(ruleEntities)
                reportBatch(ruleEntities.size)
            }
            if (skillEntities.isNotEmpty()) {
                database.vaultDao().upsertAll(skillEntities)
                reportBatch(skillEntities.size)
            }
            if (taskEntities.isNotEmpty()) {
                database.taskDao().upsertAll(taskEntities)
                reportBatch(taskEntities.size)
            }
        }
        onProgress(BackupProgress(BackupOperation.IMPORT, BackupPhase.APPLY_SECRETS))
        val secretsResult = secretVault.putAll(payload.secrets)
        if (secretsResult is AppResult.Failure) {
            return AppResult.Failure(AppError.Io("Failed to restore backup secrets"))
        }
        return AppResult.Success(Unit)
    }

    private fun readBackupBytes(uri: Uri, onProgress: (BackupProgress) -> Unit): ByteArray? {
        return try {
            val total = querySize(uri)
            val out = ByteArrayOutputStream()
            val input = context.contentResolver.openInputStream(uri) ?: return null
            input.use { stream ->
                val buffer = ByteArray(64 * 1024)
                var readTotal = 0L
                while (true) {
                    val n = stream.read(buffer)
                    if (n < 0) break
                    if (n == 0) continue
                    out.write(buffer, 0, n)
                    readTotal += n
                    val fraction = if (total != null && total > 0) {
                        (readTotal.toFloat() / total).coerceIn(0f, 1f)
                    } else {
                        null
                    }
                    onProgress(BackupProgress(BackupOperation.IMPORT, BackupPhase.READ, fraction))
                }
            }
            if (total != null && total > 0) {
                onProgress(BackupProgress(BackupOperation.IMPORT, BackupPhase.READ, 1f))
            }
            out.toByteArray()
        } catch (_: Exception) {
            null
        }
    }

    private fun querySize(uri: Uri): Long? = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null
        }
    } catch (_: Exception) {
        null
    }

    private suspend fun buildPayload(
        scope: BackupScope,
        singleAccountId: String?,
        includeCookies: Boolean,
    ): AppResult<BackupPayload> {
        val accounts = if (scope == BackupScope.PROFILE) {
            val acc = singleAccountId?.let { database.accountDao().getById(it) }
            if (acc == null) emptyList() else listOf(acc)
        } else {
            database.accountDao().getAll()
        }
        val accIds = accounts.map { it.id }.toSet()
        val folders = if (scope == BackupScope.APP) {
            database.folderDao().getAll().map { BackupFolder(it.id, it.name, it.sortOrder) }
        } else {
            emptyList()
        }
        val tunnels = database.tunnelDao().getAll().filter { it.accountId == null || it.accountId in accIds }
        val rules = if (accIds.isEmpty()) {
            emptyList()
        } else {
            database.approvalDao().getRulesForAccounts(accIds.toList()).map { it.toBackup() }
        }
        val skills = if (scope == BackupScope.APP) {
            database.vaultDao().getAll().map {
                BackupSkillPrompt(it.id, it.kind, it.title, it.slashCommand, it.format, it.body, it.isPinned, it.updatedAtMs)
            }
        } else {
            emptyList()
        }
        val tasks = database.taskDao().getAll()
            .filter { it.accountId in accIds }
            .map { BackupTaskItem(it.id, it.accountId, it.title, it.status, it.linkedChatUrl, it.updatedAtMs) }
        val secretRefs = tunnels.mapNotNull { it.secretRef }.toSet()
        val secrets = if (secretRefs.isEmpty()) {
            emptyMap()
        } else {
            when (val res = secretVault.getAll(secretRefs)) {
                is AppResult.Success -> res.value
                is AppResult.Failure -> return AppResult.Failure(res.error)
            }
        }
        val cookies = if (includeCookies) collectCookiesOnMain(accounts.map { it.profileKey }) else emptyMap()
        return AppResult.Success(
            BackupPayload(
                schemaVersion = 1,
                exportedAtMs = System.currentTimeMillis(),
                accounts = accounts.map { it.toBackup() },
                folders = folders,
                tunnelConfigs = tunnels.map {
                    BackupTunnelConfig(
                        it.id,
                        it.accountId,
                        it.kind,
                        it.targetRegionCode,
                        it.allowAnySupportedRegion,
                        it.killSwitchEnabled,
                        it.host,
                        it.port,
                        it.secretRef,
                    )
                },
                approvalRules = rules,
                skillsPrompts = skills,
                tasks = tasks,
                secrets = secrets,
                cookiesByProfileKey = cookies,
            ),
        )
    }

    private suspend fun collectCookiesOnMain(profileKeys: List<String>): Map<String, String> = withContext(Dispatchers.Main) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return@withContext emptyMap()
        val store = ProfileStore.getInstance()
        val out = linkedMapOf<String, String>()
        for (key in profileKeys) {
            val raw = store.getProfile(key)?.cookieManager?.getCookie("https://muse.ai")
            if (!raw.isNullOrBlank()) out[key] = raw
        }
        out
    }

    private suspend fun restoreCookiesOnMain(
        cookiesByKey: Map<String, String>,
        onProgress: (BackupProgress) -> Unit,
    ) = withContext(Dispatchers.Main) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return@withContext
        val store = ProfileStore.getInstance()
        val entries = cookiesByKey.entries.toList()
        entries.forEachIndexed { index, (key, header) ->
            val cm = store.getOrCreateProfile(key).cookieManager
            for (pair in header.split(";")) {
                val trimmed = pair.trim()
                if (trimmed.contains("=")) {
                    suspendCancellableCoroutine { cont ->
                        cm.setCookie("https://muse.ai", "$trimmed; Path=/; Secure") { cont.resume(Unit) }
                    }
                }
            }
            cm.flush()
            onProgress(
                BackupProgress(
                    BackupOperation.IMPORT,
                    BackupPhase.RESTORE_COOKIES,
                    (index + 1).toFloat() / entries.size,
                ),
            )
        }
    }

    private fun AccountEntity.toBackup() = BackupAccount(
        id = id, displayName = displayName, folderId = folderId, sortOrder = sortOrder, avatarStyle = avatarStyle,
        profileKey = profileKey, isolationMode = isolationMode, assignedSlotIndex = assignedSlotIndex,
        isPinnedKeepAlive = isPinnedKeepAlive, isSleeping = isSleeping, isWatched = isWatched,
        autoApproveLevel = autoApproveLevel, lastChatUrl = lastChatUrl, lastSnippet = lastSnippet,
        regionPresetId = regionPresetId, spoofConfigJson = spoofConfigJson, tunnelConfigId = tunnelConfigId,
        vpnConflictPolicy = vpnConflictPolicy.name, createdAtMs = createdAtMs,
    )
    private fun BackupAccount.toEntity() = AccountEntity(
        id = id, displayName = displayName, folderId = folderId, sortOrder = sortOrder, avatarUri = null,
        avatarStyle = avatarStyle, profileKey = profileKey, isolationMode = isolationMode,
        assignedSlotIndex = assignedSlotIndex, isPinnedKeepAlive = isPinnedKeepAlive, isSleeping = isSleeping,
        isWatched = isWatched, autoApproveLevel = autoApproveLevel, lastChatUrl = lastChatUrl,
        lastSnippet = lastSnippet, regionPresetId = regionPresetId, spoofConfigJson = spoofConfigJson,
        tunnelConfigId = tunnelConfigId, vpnConflictPolicy = runCatching { VpnConflictPolicy.valueOf(vpnConflictPolicy) }.getOrDefault(VpnConflictPolicy.ASK_ON_CONFLICT),
        createdAtMs = createdAtMs,
    )
    private fun ApprovalRuleEntity.toBackup() = BackupApprovalRule(id, accountId, category, hostPattern, includeSubdomains, recipientScope, decision.name, createdAtMs)
}
