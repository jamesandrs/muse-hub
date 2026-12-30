package com.bidunnn.musehub.feature.vault

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.database.AccountDao
import com.bidunnn.musehub.core.database.AccountEntity
import com.bidunnn.musehub.core.database.SkillFormat
import com.bidunnn.musehub.core.database.SkillKind
import com.bidunnn.musehub.core.database.SkillPromptEntity
import com.bidunnn.musehub.core.database.TaskBoardEntity
import com.bidunnn.musehub.core.database.TaskDao
import com.bidunnn.musehub.core.database.TaskStatus
import com.bidunnn.musehub.core.database.VaultDao
import com.bidunnn.musehub.core.ui.feedback.ToastManager
import com.bidunnn.musehub.core.ui.feedback.ToastSeverity
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class VaultViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val vaultDao: VaultDao,
    private val taskDao: TaskDao,
    accountDao: AccountDao,
    private val toastManager: ToastManager,
) : ViewModel() {
    val items: StateFlow<List<SkillPromptEntity>> = vaultDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val accounts: StateFlow<List<AccountEntity>> = accountDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val tasks: StateFlow<List<TaskBoardEntity>> = taskDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun addItem(kind: SkillKind, title: String, slash: String, body: String) {
        if (title.isBlank() || body.isBlank()) return
        viewModelScope.launch {
            vaultDao.upsert(
                SkillPromptEntity(
                    id = UUID.randomUUID().toString(),
                    kind = kind,
                    title = title.trim().take(64),
                    slashCommand = SkillImportParser.normalizeSlug(slash.ifBlank { title }),
                    format = SkillFormat.MD,
                    body = body.trim(),
                    updatedAtMs = System.currentTimeMillis(),
                ),
            )
            toastManager.show("Saved ${title.trim()}", ToastSeverity.SUCCESS)
        }
    }

    fun deleteItem(id: String) {
        viewModelScope.launch {
            vaultDao.deleteById(id)
            toastManager.show("Deleted skill", ToastSeverity.INFO)
        }
    }

    fun importFromUri(uri: Uri) {
        viewModelScope.launch {
            val read = withContext(Dispatchers.IO) {
                try {
                    val name = queryDisplayName(uri) ?: "imported.md"
                    val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    if (text == null) null else name to text
                } catch (_: Exception) { null }
            }
            if (read == null) {
                toastManager.show("Unable to read selected file", ToastSeverity.ERROR)
                return@launch
            }
            when (val parsed = SkillImportParser.parseFile(read.first, read.second)) {
                is AppResult.Success -> {
                    val now = System.currentTimeMillis()
                    parsed.value.forEach { imp ->
                        vaultDao.upsert(SkillPromptEntity(UUID.randomUUID().toString(), imp.kind, imp.title, imp.slashCommand, imp.format, imp.body, updatedAtMs = now))
                    }
                    toastManager.show("Imported ${parsed.value.size} item(s) from ${read.first}", ToastSeverity.SUCCESS)
                }
                is AppResult.Failure -> toastManager.show(parsed.error.message, ToastSeverity.ERROR)
            }
        }
    }

    fun exportTeamJsonToUri(uri: Uri) {
        viewModelScope.launch {
            val payload = items.value.map {
                ImportedSkill(it.title, it.slashCommand ?: it.title, it.body, it.kind, it.format)
            }
            val jsonText = SkillImportParser.exportTeamJson(payload)
            val ok = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(jsonText.toByteArray(Charsets.UTF_8)) } != null
                } catch (_: Exception) { false }
            }
            if (ok) {
                toastManager.show("Exported ${payload.size} secret-free item(s)", ToastSeverity.SUCCESS)
            } else {
                toastManager.show("Export failed", ToastSeverity.ERROR)
            }
        }
    }

    fun queueBroadcast(message: String, targetAccountIds: Set<String>) {
        val clean = message.trim()
        if (clean.isEmpty() || targetAccountIds.isEmpty()) {
            toastManager.show("Enter a message and verify at least one recipient", ToastSeverity.WARNING)
            return
        }
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            targetAccountIds.forEach { accId ->
                taskDao.upsert(TaskBoardEntity(UUID.randomUUID().toString(), accId, clean.take(96), TaskStatus.QUEUED, updatedAtMs = now))
            }
            toastManager.show("Queued broadcast for ${targetAccountIds.size} verified account(s)", ToastSeverity.SUCCESS)
        }
    }

    fun cycleTaskStatus(task: TaskBoardEntity) {
        val next = when (task.status) {
            TaskStatus.QUEUED -> TaskStatus.WORKING
            TaskStatus.WORKING -> TaskStatus.REVIEW
            TaskStatus.REVIEW -> TaskStatus.DONE
            TaskStatus.DONE, TaskStatus.FAILED -> TaskStatus.QUEUED
        }
        viewModelScope.launch {
            taskDao.updateStatus(task.id, next, System.currentTimeMillis())
            toastManager.show("Task moved to ${next.name.lowercase()}", ToastSeverity.INFO)
        }
    }

    fun deleteTask(id: String) {
        viewModelScope.launch {
            taskDao.deleteById(id)
            toastManager.show("Task deleted", ToastSeverity.INFO)
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }
}
