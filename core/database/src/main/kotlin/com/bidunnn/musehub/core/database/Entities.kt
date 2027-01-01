package com.bidunnn.musehub.core.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.bidunnn.musehub.core.common.quota.QuotaAttributionTier
import com.bidunnn.musehub.core.common.quota.QuotaBucketKind
import com.bidunnn.musehub.core.common.quota.QuotaSourceStatus

@Entity(
    tableName = "accounts",
    indices = [
        Index(value = ["profileKey"], unique = true),
        Index(value = ["folderId"]),
        Index(value = ["sortOrder"]),
    ],
)
data class AccountEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val folderId: String? = null,
    val sortOrder: Int = 0,
    val avatarUri: String? = null,
    val avatarLocalPath: String? = null,
    val avatarSourceUrl: String? = null,
    val avatarSource: String = "NONE",
    val avatarFetchedAtMs: Long? = null,
    val avatarFetchFailedAtMs: Long? = null,
    val avatarFailureCount: Int = 0,
    val avatarStyle: String = "sunset",
    val profileKey: String,
    val isolationMode: IsolationMode = IsolationMode.SHARED_POOL,
    val assignedSlotIndex: Int? = null,
    val isPinnedKeepAlive: Boolean = false,
    val isSleeping: Boolean = false,
    val isWatched: Boolean = false,
    val autoApproveLevel: AutoApproveLevel = AutoApproveLevel.L0_OFF,
    val lastChatUrl: String = "https://muse.ai",
    val lastSnippet: String = "",
    val lastActiveAtEpochMs: Long = 0L,
    val lastAuthState: AuthState = AuthState.UNKNOWN,
    val quotaWeeklyPercent: Int? = null,
    val quotaBonusText: String? = null,
    val quotaResetAtUtcMs: Long? = null,
    val quotaFetchedAtMs: Long? = null,
    val regionPresetId: String = "sg-sin",
    val spoofConfigJson: String = "{}",
    val tunnelConfigId: String? = null,
    val vpnConflictPolicy: VpnConflictPolicy = VpnConflictPolicy.ASK_ON_CONFLICT,
    val createdAtMs: Long,
)

@Entity(tableName = "folders")
data class FolderEntity(
    @PrimaryKey val id: String,
    val name: String,
    val sortOrder: Int = 0,
)

@Entity(
    tableName = "tunnel_configs",
    indices = [Index(value = ["accountId"])],
)
data class TunnelConfigEntity(
    @PrimaryKey val id: String,
    val accountId: String? = null,
    val kind: TunnelKind = TunnelKind.DIRECT,
    val targetRegionCode: String = "SG",
    val allowAnySupportedRegion: Boolean = false,
    val killSwitchEnabled: Boolean = true,
    val host: String = "",
    val port: Int = 0,
    val bootstrapConfigId: String? = null,
    val secretRef: String? = null,
    val warpAccountTag: String? = null,
    val lastVerifiedLoc: String? = null,
    val lastVerifiedColo: String? = null,
    val lastRttMs: Int? = null,
    val lastVerifiedAtMs: Long? = null,
)

@Entity(
    tableName = "approval_rules",
    indices = [Index(value = ["accountId", "category", "hostPattern"], unique = true)],
)
data class ApprovalRuleEntity(
    @PrimaryKey val id: String,
    val accountId: String,
    val category: ApprovalCategory,
    val hostPattern: String,
    val includeSubdomains: Boolean = false,
    val recipientScope: String? = null,
    val decision: ApprovalDecision,
    val createdAtMs: Long,
)

@Entity(
    tableName = "audit_events",
    indices = [
        Index(value = ["approvalId"], unique = true),
        Index(value = ["timestampMs"]),
    ],
)
data class AuditEventEntity(
    @PrimaryKey val id: String,
    val accountId: String,
    @ColumnInfo(defaultValue = "''") val accountDisplayName: String = "",
    @ColumnInfo(defaultValue = "'shared'") val slotLabel: String = "shared",
    val approvalId: String,
    @ColumnInfo(defaultValue = "''") val toolAction: String = "",
    val category: ApprovalCategory,
    val targetHost: String = "",
    val repository: String? = null,
    val branchRef: String? = null,
    val targetPath: String? = null,
    val summary: String = "",
    val source: ApprovalSource,
    val decision: ApprovalDecision,
    @ColumnInfo(defaultValue = "''") val policyLevel: String = "",
    @ColumnInfo(defaultValue = "0") val createdTrustRule: Boolean = false,
    val trustRuleId: String? = null,
    val trustRuleScope: String? = null,
    val buttonMatched: String? = null,
    @ColumnInfo(defaultValue = "'data-testid'") val matchStrategy: String = "data-testid",
    @ColumnInfo(defaultValue = "'fresh_mutation'") val triggerSource: String = "fresh_mutation",
    @ColumnInfo(defaultValue = "'foreground'") val appState: String = "foreground",
    @ColumnInfo(defaultValue = "'visible'") val visibilityState: String = "visible",
    val queuePosition: Int? = null,
    val queueTotal: Int? = null,
    val dedupeCooldownInfo: String? = null,
    @ColumnInfo(defaultValue = "'resolved'") val outcomeStatus: String = "resolved",
    val reason: String? = null,
    val errorDetail: String? = null,
    val durationMs: Long? = null,
    val timestampMs: Long,
)

@Entity(tableName = "skills_prompts")
data class SkillPromptEntity(
    @PrimaryKey val id: String,
    val kind: SkillKind,
    val title: String,
    val slashCommand: String? = null,
    val format: SkillFormat = SkillFormat.MD,
    val body: String,
    val assignedAccountIdsJson: String = "[]",
    val isPinned: Boolean = false,
    val updatedAtMs: Long,
)

@Entity(tableName = "task_board")
data class TaskBoardEntity(
    @PrimaryKey val id: String,
    val accountId: String,
    val title: String,
    val status: TaskStatus = TaskStatus.QUEUED,
    val linkedChatUrl: String? = null,
    val updatedAtMs: Long,
)

@Entity(tableName = "downloads")
data class DownloadRecordEntity(
    @PrimaryKey val id: String,
    val accountId: String,
    val filename: String,
    val mimeType: String,
    val bytesTotal: Long,
    val bytesLoaded: Long,
    val safUri: String,
    val sourceKind: DownloadSource,
    val status: DownloadStatus,
    val createdAtMs: Long,
)

@Entity(
    tableName = "daily_stats",
    primaryKeys = ["dateEpochDay", "accountId"],
)
data class DailyStatsEntity(
    val dateEpochDay: Long,
    val accountId: String,
    val tasksRun: Int = 0,
    val autoApproved: Int = 0,
    val hardBlocked: Int = 0,
)

@Entity(
    tableName = "quota_snapshots",
    indices = [
        Index(value = ["accountId", "capturedAtMs"]),
    ],
)
data class QuotaSnapshotEntity(
    @PrimaryKey val id: String,
    val accountId: String,
    val weeklyFreePercent: Int? = null,
    val bonusRemainingValue: Double? = null,
    val bonusUnitLabel: String? = null,
    val bonusRawText: String? = null,
    val bonusPercentRemaining: Int? = null,
    val bonusLeftText: String? = null,
    @ColumnInfo(defaultValue = "0") val bonusNeverExpires: Boolean = false,
    @ColumnInfo(defaultValue = "0") val bonusStale: Boolean = false,
    val resetAtUtcMs: Long? = null,
    val sourceStatus: QuotaSourceStatus,
    val attributionTier: QuotaAttributionTier,
    val estimatedDeltaPercent: Int? = null,
    val capturedAtMs: Long,
)

@Entity(
    tableName = "quota_attribution_items",
    foreignKeys = [
        ForeignKey(
            entity = QuotaSnapshotEntity::class,
            parentColumns = ["id"],
            childColumns = ["snapshotId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["snapshotId"]),
    ],
)
data class QuotaAttributionItemEntity(
    @PrimaryKey val id: String,
    val snapshotId: String,
    val bucketKind: QuotaBucketKind,
    val label: String,
    val remainingValue: Double? = null,
    val limitValue: Double? = null,
    val unitLabel: String? = null,
    val percentRemaining: Int? = null,
    val isEstimated: Boolean = false,
    val sortOrder: Int = 0,
)
