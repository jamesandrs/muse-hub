package com.bidunnn.musehub.core.backup

import android.content.Context
import androidx.room.withTransaction
import com.bidunnn.musehub.core.database.AccountEntity
import com.bidunnn.musehub.core.database.ApprovalCategory
import com.bidunnn.musehub.core.database.ApprovalDecision
import com.bidunnn.musehub.core.database.ApprovalRuleEntity
import com.bidunnn.musehub.core.database.FolderEntity
import com.bidunnn.musehub.core.database.MuseHubDatabase
import com.bidunnn.musehub.core.database.SkillKind
import com.bidunnn.musehub.core.database.SkillPromptEntity
import com.bidunnn.musehub.core.database.TaskBoardEntity
import com.bidunnn.musehub.core.database.TaskStatus
import com.bidunnn.musehub.core.database.TunnelConfigEntity
import com.bidunnn.musehub.core.database.TunnelKind
import com.bidunnn.musehub.core.security.KeystoreSecretVault
import com.bidunnn.musehub.core.security.SecretVault
import java.io.File

object BackupBenchmarkFixture {
    const val ACCOUNT_COUNT = 100
    const val FOLDER_COUNT = 25
    const val TUNNEL_COUNT = 20
    const val RULE_COUNT = 2_000
    const val SKILL_COUNT = 100
    const val TASK_COUNT = 200
    const val TOTAL_ROWS = ACCOUNT_COUNT + FOLDER_COUNT + TUNNEL_COUNT + RULE_COUNT + SKILL_COUNT + TASK_COUNT

    val secretRefs: List<String> = (0 until TUNNEL_COUNT).map { "bench:secret:$it" }

    fun freshVault(context: Context): KeystoreSecretVault {
        val dir = context.noBackupFilesDir
        File(dir, "secret_vault.bin").delete()
        File(dir, "secret_vault.bin.tmp").delete()
        return KeystoreSecretVault(context)
    }

    suspend fun seedSource(database: MuseHubDatabase, vault: SecretVault) {
        val accounts = (0 until ACCOUNT_COUNT).map { i ->
            AccountEntity(
                id = "bench-acc-$i",
                displayName = "Bench $i",
                folderId = "bench-folder-${i % FOLDER_COUNT}",
                sortOrder = i,
                profileKey = "mh_bench_$i",
                createdAtMs = 1_000L + i,
            )
        }
        val folders = (0 until FOLDER_COUNT).map { i ->
            FolderEntity(id = "bench-folder-$i", name = "Folder $i", sortOrder = i)
        }
        val tunnels = (0 until TUNNEL_COUNT).map { i ->
            TunnelConfigEntity(
                id = "bench-tunnel-$i",
                accountId = "bench-acc-$i",
                kind = TunnelKind.SOCKS5,
                host = "127.0.0.1",
                port = 7_800 + i,
                secretRef = secretRefs[i],
            )
        }
        val rules = (0 until RULE_COUNT).map { n ->
            ApprovalRuleEntity(
                id = "bench-rule-$n",
                accountId = "bench-acc-${n % ACCOUNT_COUNT}",
                category = ApprovalCategory.BROWSE,
                hostPattern = "host-$n.example",
                decision = ApprovalDecision.ALWAYS_ALLOW,
                createdAtMs = 1_000L + n,
            )
        }
        val skills = (0 until SKILL_COUNT).map { i ->
            SkillPromptEntity(
                id = "bench-skill-$i",
                kind = SkillKind.SKILL,
                title = "Bench Skill $i",
                slashCommand = "/bench$i",
                body = "x".repeat(2_000),
                updatedAtMs = 1_000L + i,
            )
        }
        val tasks = (0 until TASK_COUNT).map { i ->
            TaskBoardEntity(
                id = "bench-task-$i",
                accountId = "bench-acc-${i % ACCOUNT_COUNT}",
                title = "Bench task $i",
                status = TaskStatus.QUEUED,
                updatedAtMs = 1_000L + i,
            )
        }
        database.withTransaction {
            folders.forEach { database.folderDao().upsert(it) }
            accounts.forEach { database.accountDao().upsert(it) }
            tunnels.forEach { database.tunnelDao().upsert(it) }
            rules.forEach { database.approvalDao().upsertRule(it) }
            skills.forEach { database.vaultDao().upsert(it) }
            tasks.forEach { database.taskDao().upsert(it) }
        }
        secretRefs.forEachIndexed { i, ref ->
            val result = vault.put(ref, "bench-secret-value-$i")
            check(result is com.bidunnn.musehub.core.common.AppResult.Success) { "Failed to seed $ref" }
        }
    }
}
