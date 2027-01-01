package com.bidunnn.musehub.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts ORDER BY sortOrder ASC, createdAtMs ASC")
    fun observeAll(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<AccountEntity?>

    @Query("SELECT * FROM accounts ORDER BY sortOrder ASC, createdAtMs ASC")
    suspend fun getAll(): List<AccountEntity>

    @Query("SELECT * FROM accounts WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): AccountEntity?

    @Upsert
    suspend fun upsert(entity: AccountEntity)

    @Upsert
    suspend fun upsertAll(entities: List<AccountEntity>)

    @Query("DELETE FROM accounts WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM accounts WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("UPDATE accounts SET isSleeping = :sleeping WHERE id = :id")
    suspend fun setSleeping(id: String, sleeping: Boolean)

    @Query("UPDATE accounts SET isPinnedKeepAlive = :pinned WHERE id = :id")
    suspend fun setPinned(id: String, pinned: Boolean)

    @Query("UPDATE accounts SET isWatched = :watched WHERE id = :id")
    suspend fun setWatched(id: String, watched: Boolean)

    @Query("UPDATE accounts SET lastChatUrl = :url, lastSnippet = :snippet, lastActiveAtEpochMs = :activeMs WHERE id = :id")
    suspend fun updateChatState(id: String, url: String, snippet: String, activeMs: Long)

    @Query("UPDATE accounts SET quotaWeeklyPercent = :pct, quotaBonusText = :bonus, quotaResetAtUtcMs = :resetMs, quotaFetchedAtMs = :fetchedMs WHERE id = :id")
    suspend fun updateQuota(id: String, pct: Int?, bonus: String?, resetMs: Long?, fetchedMs: Long)

    @Query("UPDATE accounts SET lastAuthState = :state WHERE id = :id")
    suspend fun updateAuthState(id: String, state: AuthState)

    @Query("UPDATE accounts SET avatarUri = :avatarUri WHERE id = :id")
    suspend fun updateAvatar(id: String, avatarUri: String?)

    @Query("UPDATE accounts SET avatarLocalPath = :localPath, avatarSourceUrl = :sourceUrl, avatarSource = :source, avatarFetchedAtMs = :fetchedAtMs, avatarFetchFailedAtMs = NULL, avatarFailureCount = 0, avatarUri = NULL WHERE id = :id")
    suspend fun updateAvatarSuccess(id: String, localPath: String, sourceUrl: String?, source: String, fetchedAtMs: Long)

    @Query("UPDATE accounts SET avatarFetchFailedAtMs = :failedAtMs, avatarFailureCount = :failureCount WHERE id = :id")
    suspend fun updateAvatarFailure(id: String, failedAtMs: Long, failureCount: Int)
}

@Dao
interface FolderDao {
    @Query("SELECT * FROM folders ORDER BY sortOrder ASC, name ASC")
    fun observeAll(): Flow<List<FolderEntity>>

    @Upsert
    suspend fun upsert(folder: FolderEntity)

    @Query("SELECT * FROM folders ORDER BY sortOrder ASC, name ASC")
    suspend fun getAll(): List<FolderEntity>

    @Upsert
    suspend fun upsertAll(entities: List<FolderEntity>)

    @Query("DELETE FROM folders WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface TunnelDao {
    @Query("SELECT * FROM tunnel_configs ORDER BY id ASC")
    fun observeAll(): Flow<List<TunnelConfigEntity>>

    @Query("SELECT * FROM tunnel_configs WHERE accountId = :accountId LIMIT 1")
    fun observeByAccount(accountId: String): Flow<TunnelConfigEntity?>

    @Query("SELECT * FROM tunnel_configs WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): TunnelConfigEntity?

    @Query("SELECT * FROM tunnel_configs ORDER BY id ASC")
    suspend fun getAll(): List<TunnelConfigEntity>

    @Query("SELECT id FROM tunnel_configs")
    suspend fun getAllIds(): List<String>

    @Upsert
    suspend fun upsert(config: TunnelConfigEntity)

    @Upsert
    suspend fun upsertAll(entities: List<TunnelConfigEntity>)

    @Query("DELETE FROM tunnel_configs WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("UPDATE tunnel_configs SET lastVerifiedLoc = :loc, lastVerifiedColo = :colo, lastRttMs = :rttMs, lastVerifiedAtMs = :verifiedAtMs WHERE id = :id")
    suspend fun updateVerification(id: String, loc: String?, colo: String?, rttMs: Int?, verifiedAtMs: Long)
}

@Dao
interface ApprovalDao {
    @Query("SELECT * FROM approval_rules WHERE accountId = :accountId ORDER BY createdAtMs DESC")
    fun observeRules(accountId: String): Flow<List<ApprovalRuleEntity>>

    @Query("SELECT * FROM approval_rules WHERE accountId = :accountId")
    suspend fun getRules(accountId: String): List<ApprovalRuleEntity>

    @Query("SELECT * FROM approval_rules")
    suspend fun getAllRules(): List<ApprovalRuleEntity>

    @Query("SELECT * FROM approval_rules WHERE accountId IN (:accountIds)")
    suspend fun getRulesForAccounts(accountIds: List<String>): List<ApprovalRuleEntity>

    @Upsert
    suspend fun upsertRule(rule: ApprovalRuleEntity)

    @Upsert
    suspend fun upsertRules(rules: List<ApprovalRuleEntity>)

    @Query("DELETE FROM approval_rules WHERE id = :id")
    suspend fun deleteRule(id: String)

    @Query("DELETE FROM approval_rules WHERE accountId IN (:accountIds)")
    suspend fun deleteRulesForAccounts(accountIds: List<String>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAuditIgnore(event: AuditEventEntity): Long

    @Query("SELECT * FROM audit_events ORDER BY timestampMs DESC LIMIT :limit")
    fun observeRecentAudit(limit: Int = 100): Flow<List<AuditEventEntity>>

    @Query("UPDATE audit_events SET createdTrustRule = 0, outcomeStatus = 'trust_revoked' WHERE id = :id")
    suspend fun markTrustRevoked(id: String)

    @Query("UPDATE audit_events SET decision=:decision, source=:source, outcomeStatus=:outcomeStatus, errorDetail=:errorDetail, durationMs=:durationMs, timestampMs=:timestampMs, createdTrustRule=:createdTrustRule, trustRuleId=:trustRuleId, trustRuleScope=:trustRuleScope, buttonMatched=:buttonMatched WHERE approvalId=:approvalId")
    suspend fun updateAuditOutcome(
        approvalId: String,
        decision: ApprovalDecision,
        source: ApprovalSource,
        outcomeStatus: String,
        errorDetail: String?,
        durationMs: Long?,
        timestampMs: Long,
        createdTrustRule: Boolean,
        trustRuleId: String?,
        trustRuleScope: String?,
        buttonMatched: String?,
    )
}

@Dao
interface VaultDao {
    @Query("SELECT * FROM skills_prompts ORDER BY isPinned DESC, updatedAtMs DESC")
    fun observeAll(): Flow<List<SkillPromptEntity>>

    @Query("SELECT * FROM skills_prompts WHERE kind = :kind ORDER BY isPinned DESC, updatedAtMs DESC")
    fun observeByKind(kind: SkillKind): Flow<List<SkillPromptEntity>>

    @Query("SELECT * FROM skills_prompts ORDER BY isPinned DESC, updatedAtMs DESC")
    suspend fun getAll(): List<SkillPromptEntity>

    @Upsert
    suspend fun upsert(item: SkillPromptEntity)

    @Upsert
    suspend fun upsertAll(items: List<SkillPromptEntity>)

    @Query("DELETE FROM skills_prompts WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface TaskDao {
    @Query("SELECT * FROM task_board ORDER BY updatedAtMs DESC")
    fun observeAll(): Flow<List<TaskBoardEntity>>

    @Query("SELECT * FROM task_board ORDER BY updatedAtMs DESC")
    suspend fun getAll(): List<TaskBoardEntity>

    @Upsert
    suspend fun upsert(task: TaskBoardEntity)

    @Upsert
    suspend fun upsertAll(tasks: List<TaskBoardEntity>)

    @Query("UPDATE task_board SET status = :status, updatedAtMs = :updatedAtMs WHERE id = :id")
    suspend fun updateStatus(id: String, status: TaskStatus, updatedAtMs: Long)

    @Query("DELETE FROM task_board WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface DownloadStatsDao {
    @Query("SELECT * FROM downloads ORDER BY createdAtMs DESC")
    fun observeDownloads(): Flow<List<DownloadRecordEntity>>

    @Upsert
    suspend fun upsertDownload(record: DownloadRecordEntity)

    @Query("UPDATE downloads SET bytesLoaded = :loaded, bytesTotal = :total, status = :status WHERE id = :id")
    suspend fun updateDownloadProgress(id: String, loaded: Long, total: Long, status: DownloadStatus)

    @Query("SELECT * FROM daily_stats WHERE dateEpochDay >= :fromEpochDay ORDER BY dateEpochDay ASC")
    fun observeStatsSince(fromEpochDay: Long): Flow<List<DailyStatsEntity>>

    @Upsert
    suspend fun upsertDailyStat(stat: DailyStatsEntity)
}
