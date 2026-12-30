package com.bidunnn.musehub.core.ui.feedback

import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class ToastSeverity { SUCCESS, INFO, WARNING, ERROR }

data class ToastAction(val label: String, val onClick: () -> Unit)

data class ToastMessage(
    val id: Long,
    val text: String,
    val severity: ToastSeverity,
    val requiresAcknowledgment: Boolean,
    val durationMillis: Long,
    val action: ToastAction? = null,
)

object ToastDurations {
    const val SUCCESS_MS = 3_000L
    const val INFO_MS = 4_000L
    const val WARNING_MS = 5_000L
    const val ERROR_MS = 6_000L

    fun forSeverity(severity: ToastSeverity): Long = when (severity) {
        ToastSeverity.SUCCESS -> SUCCESS_MS
        ToastSeverity.INFO -> INFO_MS
        ToastSeverity.WARNING -> WARNING_MS
        ToastSeverity.ERROR -> ERROR_MS
    }
}

@Singleton
class ToastManager @Inject constructor() {
    private val nextId = AtomicLong(1L)
    private val _toasts = MutableStateFlow<List<ToastMessage>>(emptyList())
    val toasts: StateFlow<List<ToastMessage>> = _toasts.asStateFlow()

    fun show(
        text: String,
        severity: ToastSeverity,
        requiresAcknowledgment: Boolean = false,
        action: ToastAction? = null,
    ): Long {
        require(text.isNotBlank()) { "Toast text cannot be blank" }
        require(action == null || requiresAcknowledgment) { "Toast actions require acknowledgment" }
        val id = nextId.getAndIncrement()
        val message = ToastMessage(
            id = id,
            text = text,
            severity = severity,
            requiresAcknowledgment = requiresAcknowledgment,
            durationMillis = if (requiresAcknowledgment) 0L else ToastDurations.forSeverity(severity),
            action = action,
        )
        _toasts.update { current ->
            if (requiresAcknowledgment) {
                listOf(message) + current.filter { it.requiresAcknowledgment }
            } else {
                val duplicateIndex = current.indexOfFirst { it.text == text && it.severity == severity }
                if (duplicateIndex >= 0) {
                    current.toMutableList().apply { set(duplicateIndex, message) }
                } else {
                    current + message
                }
            }
        }
        return id
    }

    fun dismiss(id: Long) {
        _toasts.update { current -> current.filterNot { it.id == id } }
    }

    fun clear() {
        _toasts.update { emptyList() }
    }
}
