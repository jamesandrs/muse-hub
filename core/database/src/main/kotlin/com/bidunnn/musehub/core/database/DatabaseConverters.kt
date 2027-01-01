package com.bidunnn.musehub.core.database

import androidx.room.TypeConverter
import com.bidunnn.musehub.core.common.quota.QuotaAttributionTier
import com.bidunnn.musehub.core.common.quota.QuotaBucketKind
import com.bidunnn.musehub.core.common.quota.QuotaSourceStatus

class DatabaseConverters {
    @TypeConverter fun fromVpnConflictPolicy(v: VpnConflictPolicy): String = v.name
    @TypeConverter fun toVpnConflictPolicy(v: String): VpnConflictPolicy = VpnConflictPolicy.valueOf(v)
    @TypeConverter fun fromIsolation(v: IsolationMode): String = v.name
    @TypeConverter fun toIsolation(v: String): IsolationMode = IsolationMode.valueOf(v)
    @TypeConverter fun fromAuth(v: AuthState): String = v.name
    @TypeConverter fun toAuth(v: String): AuthState = AuthState.valueOf(v)
    @TypeConverter fun fromAutoLevel(v: AutoApproveLevel): String = v.name
    @TypeConverter fun toAutoLevel(v: String): AutoApproveLevel = AutoApproveLevel.valueOf(v)
    @TypeConverter fun fromTunnelKind(v: TunnelKind): String = v.name
    @TypeConverter fun toTunnelKind(v: String): TunnelKind = TunnelKind.valueOf(v)
    @TypeConverter fun fromCategory(v: ApprovalCategory): String = v.name
    @TypeConverter fun toCategory(v: String): ApprovalCategory = ApprovalCategory.valueOf(v)
    @TypeConverter fun fromDecision(v: ApprovalDecision): String = v.name
    @TypeConverter fun toDecision(v: String): ApprovalDecision = ApprovalDecision.valueOf(v)
    @TypeConverter fun fromSource(v: ApprovalSource): String = v.name
    @TypeConverter fun toSource(v: String): ApprovalSource = ApprovalSource.valueOf(v)
    @TypeConverter fun fromSkillKind(v: SkillKind): String = v.name
    @TypeConverter fun toSkillKind(v: String): SkillKind = SkillKind.valueOf(v)
    @TypeConverter fun fromSkillFormat(v: SkillFormat): String = v.name
    @TypeConverter fun toSkillFormat(v: String): SkillFormat = SkillFormat.valueOf(v)
    @TypeConverter fun fromTaskStatus(v: TaskStatus): String = v.name
    @TypeConverter fun toTaskStatus(v: String): TaskStatus = TaskStatus.valueOf(v)
    @TypeConverter fun fromDownloadSource(v: DownloadSource): String = v.name
    @TypeConverter fun toDownloadSource(v: String): DownloadSource = DownloadSource.valueOf(v)
    @TypeConverter fun fromDownloadStatus(v: DownloadStatus): String = v.name
    @TypeConverter fun toDownloadStatus(v: String): DownloadStatus = DownloadStatus.valueOf(v)
    @TypeConverter fun fromQuotaSourceStatus(v: QuotaSourceStatus): String = v.name
    @TypeConverter fun toQuotaSourceStatus(v: String): QuotaSourceStatus = QuotaSourceStatus.valueOf(v)
    @TypeConverter fun fromQuotaAttributionTier(v: QuotaAttributionTier): String = v.name
    @TypeConverter fun toQuotaAttributionTier(v: String): QuotaAttributionTier = QuotaAttributionTier.valueOf(v)
    @TypeConverter fun fromQuotaBucketKind(v: QuotaBucketKind): String = v.name
    @TypeConverter fun toQuotaBucketKind(v: String): QuotaBucketKind = QuotaBucketKind.valueOf(v)
}
