package com.bidunnn.musehub.core.backup

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewFeature
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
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
import com.bidunnn.musehub.core.security.SecretVault
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import java.util.UUID
import kotlinx.serialization.json.Json

data class RestoreSummary(val accountsAdded: Int, val rulesAdded: Int, val droppedBlockedRules: Int, val scope: BackupScope)
data class MwbImportSummary(val format: MwbFormat, val accountsAdded: Int, val groupsAdded: Int, val entriesAdded: Int, val cookiesImported: Int)

@Singleton
class BackupService @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: MuseHubDatabase,
    private val secretVault: SecretVault,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    suspend fun exportToUri(
        uri: Uri,
        passphrase: CharArray,
        scope: BackupScope,
        singleAccountId: String? = null,
        includeCookies: Boolean = false,
    ): AppResult<Unit> = withContext(Dispatchers.Default) {
        val payload = buildPayload(scope, singleAccountId, includeCookies)
        val rawJson = json.encodeToString(payload)
        val encrypted = when (val enc = MhbakCodec.encode(rawJson, passphrase, scope, includeCookies)) {
            is AppResult.Success -> enc.value
            is AppResult.Failure -> return@withContext enc
        }
        withContext(Dispatchers.IO) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { it.write(encrypted) }
                    ?: return@withContext AppResult.Failure(AppError.Io("Unable to open backup destination"))
                AppResult.Success(Unit)
            } catch (e: Exception) {
                AppResult.Failure(AppError.Io("Backup write failed", e))
            }
        }
    }

    suspend fun importFromUri(
        uri: Uri,
        passphrase: CharArray,
        mode: RestoreMode,
    ): AppResult<RestoreSummary> = withContext(Dispatchers.Default) {
        val bytes = withContext(Dispatchers.IO) {
            try {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            } catch (_: Exception) { null }
        } ?: return@withContext AppResult.Failure(AppError.Io("Unable to read backup file"))
        val decoded = when (val dec = MhbakCodec.decode(bytes, passphrase)) {
            is AppResult.Success -> dec.value
            is AppResult.Failure -> return@withContext dec
        }
        val payload = try {
            json.decodeFromString<BackupPayload>(decoded.payloadJson)
        } catch (_: Exception) {
            return@withContext AppResult.Failure(AppError.Validation("Corrupt backup JSON payload"))
        }
        val existingAccounts = database.accountDao().getAll().map { it.toBackup() }
        val existingRules = existingAccounts.flatMap { acc -> database.approvalDao().getRules(acc.id).map { it.toBackup() } }
        val plan = when (val p = BackupMergePlanner.plan(payload, existingAccounts, existingRules, mode)) {
            is AppResult.Success -> p.value
            is AppResult.Failure -> return@withContext p
        }
        withContext(Dispatchers.IO) {
            database.withTransaction {
                if (mode == RestoreMode.REPLACE) {
                    existingAccounts.forEach { acc ->
                        database.approvalDao().getRules(acc.id).forEach { database.approvalDao().deleteRule(it.id) }
                        database.accountDao().deleteById(acc.id)
                    }
                }
                payload.folders.forEach { f -> database.folderDao().upsert(FolderEntity(f.id, f.name, f.sortOrder)) }
                plan.accountsToUpsert.forEach { a -> database.accountDao().upsert(a.toEntity()) }
                payload.tunnelConfigs.forEach { t ->
                    if (mode == RestoreMode.REPLACE || database.tunnelDao().getById(t.id) == null) {
                        database.tunnelDao().upsert(TunnelConfigEntity(t.id, t.accountId, t.kind, t.targetRegionCode, t.allowAnySupportedRegion, t.killSwitchEnabled, t.host, t.port, secretRef = t.secretRef))
                    }
                }
                plan.rulesToUpsert.forEach { r ->
                    val dec = runCatching { ApprovalDecision.valueOf(r.decision) }.getOrDefault(ApprovalDecision.ALWAYS_ALLOW)
                    database.approvalDao().upsertRule(ApprovalRuleEntity(r.id, r.accountId, r.category, r.hostPattern, r.includeSubdomains, r.recipientScope, dec, r.createdAtMs))
                }
                payload.skillsPrompts.forEach { s ->
                    database.vaultDao().upsert(SkillPromptEntity(s.id, s.kind, s.title, s.slashCommand, s.format, s.body, "[]", s.isPinned, s.updatedAtMs))
                }
                payload.tasks.forEach { tk ->
                    database.taskDao().upsert(TaskBoardEntity(tk.id, tk.accountId, tk.title, tk.status, tk.linkedChatUrl, tk.updatedAtMs))
                }
            }
            payload.secrets.forEach { (ref, value) -> secretVault.put(ref, value) }
        }
        if (decoded.includeCookies && payload.cookiesByProfileKey.isNotEmpty()) {
            restoreCookiesOnMain(payload.cookiesByProfileKey)
        }
        AppResult.Success(RestoreSummary(plan.accountsToUpsert.size, plan.rulesToUpsert.size, plan.droppedBlockedRules, decoded.scope))
    }

    suspend fun importMwbFromUri(
        uri: Uri,
        passphrase: CharArray,
        includeCookies: Boolean = false,
    ): AppResult<MwbImportSummary> = withContext(Dispatchers.Default) {
        val bytes = withContext(Dispatchers.IO) {
            try { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } } catch (_: Exception) { null }
        } ?: return@withContext AppResult.Failure(AppError.Io("Unable to read .mwb file"))
        val archive = when (val opened = MwbImporter.open(bytes, passphrase)) {
            is AppResult.Success -> opened.value
            is AppResult.Failure -> return@withContext opened
        }
        val existingAccounts = database.accountDao().getAll()
        val usedNames = existingAccounts.map { it.displayName.lowercase() }.toMutableSet()
        val existingFolders = database.folderDao().observeAll().first()
        val usedFolders = existingFolders.map { it.name.lowercase() }.toMutableSet()
        val existingVault = database.vaultDao().observeAll().first().map { it.kind to it.title.lowercase() }.toMutableSet()
        val now = System.currentTimeMillis()
        var nextOrder = existingAccounts.size
        val cookiesToRestore = linkedMapOf<String, String>()
        var addedAccounts = 0
        var addedGroups = 0
        var addedEntries = 0
        withContext(Dispatchers.IO) {
            database.withTransaction {
                val folderByName = linkedMapOf<String, String>()
                for (g in archive.groups) {
                    if (usedFolders.add(g.name.lowercase())) {
                        val fid = UUID.randomUUID().toString()
                        database.folderDao().upsert(FolderEntity(fid, g.name, folderByName.size))
                        folderByName[g.name] = fid
                        addedGroups++
                    }
                }
                for (a in archive.accounts) {
                    if (!usedNames.add(a.name.lowercase())) continue
                    val id = UUID.randomUUID().toString()
                    val profileKey = "mh_${id.take(12)}"
                    val matchedFolder = archive.groups.firstOrNull { a.name in it.memberNames }?.let { folderByName[it.name] }
                    database.accountDao().upsert(AccountEntity(id = id, displayName = a.name, folderId = matchedFolder, sortOrder = nextOrder++, profileKey = profileKey, isPinnedKeepAlive = a.pinned, createdAtMs = now))
                    addedAccounts++
                    if (includeCookies && a.sourceId != null) {
                        val list = archive.cookiesByAccountId[a.sourceId].orEmpty()
                        if (list.isNotEmpty()) {
                            cookiesToRestore[profileKey] = list.joinToString("; ") { "${it.name}=${it.value}" }
                        }
                    }
                }
                for (e in archive.entries) {
                    if (!existingVault.add(e.kind to e.name.lowercase())) continue
                    val slug = "/" + e.name.trim().lowercase().replace(Regex("[^a-z0-9]+"), "-").trim(45.toChar()).ifBlank { "skill" }.take(24)
                    database.vaultDao().upsert(SkillPromptEntity(UUID.randomUUID().toString(), e.kind, e.name, slug, com.bidunnn.musehub.core.database.SkillFormat.MD, e.body, "[]", false, now))
                    addedEntries++
                }
            }
        }
        if (cookiesToRestore.isNotEmpty()) restoreCookiesOnMain(cookiesToRestore)
        AppResult.Success(MwbImportSummary(archive.format, addedAccounts, addedGroups, addedEntries, cookiesToRestore.size))
    }

    private suspend fun buildPayload(scope: BackupScope, singleAccountId: String?, includeCookies: Boolean): BackupPayload {
        val allAcc = database.accountDao().getAll()
        val accounts = if (scope == BackupScope.PROFILE && singleAccountId != null) allAcc.filter { it.id == singleAccountId } else allAcc
        val accIds = accounts.map { it.id }.toSet()
        val folders = if (scope == BackupScope.APP) database.folderDao().observeAll().first().map { BackupFolder(it.id, it.name, it.sortOrder) } else emptyList()
        val tunnels = database.tunnelDao().observeAll().first().filter { it.accountId == null || it.accountId in accIds }
        val rules = accounts.flatMap { acc -> database.approvalDao().getRules(acc.id).map { it.toBackup() } }
        val skills = if (scope == BackupScope.APP) database.vaultDao().observeAll().first().map { BackupSkillPrompt(it.id, it.kind, it.title, it.slashCommand, it.format, it.body, it.isPinned, it.updatedAtMs) } else emptyList()
        val tasks = database.taskDao().observeAll().first().filter { it.accountId in accIds }.map { BackupTaskItem(it.id, it.accountId, it.title, it.status, it.linkedChatUrl, it.updatedAtMs) }
        val secrets = linkedMapOf<String, String>()
        tunnels.mapNotNull { it.secretRef }.distinct().forEach { ref ->
            val v = (secretVault.get(ref) as? AppResult.Success)?.value
            if (v != null) secrets[ref] = v
        }
        val cookies = if (includeCookies) collectCookiesOnMain(accounts.map { it.profileKey }) else emptyMap()
        return BackupPayload(
            schemaVersion = 1,
            exportedAtMs = System.currentTimeMillis(),
            accounts = accounts.map { it.toBackup() },
            folders = folders,
            tunnelConfigs = tunnels.map { BackupTunnelConfig(it.id, it.accountId, it.kind, it.targetRegionCode, it.allowAnySupportedRegion, it.killSwitchEnabled, it.host, it.port, it.secretRef) },
            approvalRules = rules,
            skillsPrompts = skills,
            tasks = tasks,
            secrets = secrets,
            cookiesByProfileKey = cookies,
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

    private suspend fun restoreCookiesOnMain(cookiesByKey: Map<String, String>) = withContext(Dispatchers.Main) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return@withContext
        val store = ProfileStore.getInstance()
        for ((key, header) in cookiesByKey) {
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
        }
    }

    private fun AccountEntity.toBackup() = BackupAccount(id, displayName, folderId, sortOrder, avatarStyle, profileKey, isolationMode, assignedSlotIndex, isPinnedKeepAlive, isSleeping, isWatched, autoApproveLevel, lastChatUrl, lastSnippet, regionPresetId, spoofConfigJson, tunnelConfigId, createdAtMs)
    private fun BackupAccount.toEntity() = AccountEntity(id, displayName, folderId, sortOrder, avatarUri = null, avatarStyle = avatarStyle, profileKey = profileKey, isolationMode = isolationMode, assignedSlotIndex = assignedSlotIndex, isPinnedKeepAlive = isPinnedKeepAlive, isSleeping = isSleeping, isWatched = isWatched, autoApproveLevel = autoApproveLevel, lastChatUrl = lastChatUrl, lastSnippet = lastSnippet, regionPresetId = regionPresetId, spoofConfigJson = spoofConfigJson, tunnelConfigId = tunnelConfigId, createdAtMs = createdAtMs)
    private fun ApprovalRuleEntity.toBackup() = BackupApprovalRule(id, accountId, category, hostPattern, includeSubdomains, recipientScope, decision.name, createdAtMs)
}
