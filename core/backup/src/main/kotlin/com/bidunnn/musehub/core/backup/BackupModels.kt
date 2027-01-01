package com.bidunnn.musehub.core.backup

import com.bidunnn.musehub.core.database.ApprovalCategory
import com.bidunnn.musehub.core.database.ApprovalDecision
import com.bidunnn.musehub.core.database.AuthState
import com.bidunnn.musehub.core.database.AutoApproveLevel
import com.bidunnn.musehub.core.database.IsolationMode
import com.bidunnn.musehub.core.database.SkillFormat
import com.bidunnn.musehub.core.database.SkillKind
import com.bidunnn.musehub.core.database.TaskStatus
import com.bidunnn.musehub.core.database.TunnelKind
import kotlinx.serialization.Serializable

enum class BackupScope(val byteValue: Byte) { APP(0x01), PROFILE(0x02) }
enum class RestoreMode { MERGE, REPLACE }

@Serializable
data class BackupAccount(
    val id: String,
    val displayName: String,
    val folderId: String? = null,
    val sortOrder: Int = 0,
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
    val regionPresetId: String = "sg-sin",
    val spoofConfigJson: String = "{}",
    val tunnelConfigId: String? = null,
    val vpnConflictPolicy: String = "ASK_ON_CONFLICT",
    val createdAtMs: Long,
)

@Serializable
data class BackupFolder(val id: String, val name: String, val sortOrder: Int = 0)

@Serializable
data class BackupTunnelConfig(
    val id: String,
    val accountId: String? = null,
    val kind: TunnelKind = TunnelKind.DIRECT,
    val targetRegionCode: String = "SG",
    val allowAnySupportedRegion: Boolean = false,
    val killSwitchEnabled: Boolean = true,
    val host: String = "",
    val port: Int = 0,
    val secretRef: String? = null,
)

@Serializable
data class BackupApprovalRule(
    val id: String,
    val accountId: String,
    val category: ApprovalCategory,
    val hostPattern: String,
    val includeSubdomains: Boolean = false,
    val recipientScope: String? = null,
    val decision: String = ApprovalDecision.ALWAYS_ALLOW.name,
    val createdAtMs: Long,
)

@Serializable
data class BackupSkillPrompt(
    val id: String,
    val kind: SkillKind,
    val title: String,
    val slashCommand: String? = null,
    val format: SkillFormat = SkillFormat.MD,
    val body: String,
    val isPinned: Boolean = false,
    val updatedAtMs: Long,
)

@Serializable
data class BackupTaskItem(
    val id: String,
    val accountId: String,
    val title: String,
    val status: TaskStatus = TaskStatus.QUEUED,
    val linkedChatUrl: String? = null,
    val updatedAtMs: Long,
)

@Serializable
data class BackupPayload(
    val schemaVersion: Int = 1,
    val exportedAtMs: Long = 0L,
    val accounts: List<BackupAccount> = emptyList(),
    val folders: List<BackupFolder> = emptyList(),
    val tunnelConfigs: List<BackupTunnelConfig> = emptyList(),
    val approvalRules: List<BackupApprovalRule> = emptyList(),
    val skillsPrompts: List<BackupSkillPrompt> = emptyList(),
    val tasks: List<BackupTaskItem> = emptyList(),
    val secrets: Map<String, String> = emptyMap(),
    val cookiesByProfileKey: Map<String, String> = emptyMap(),
)
