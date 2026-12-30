package com.bidunnn.musehub.core.ui.feedback

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

enum class ToastSeverity { SUCCESS, INFO, WARNING, ERROR }

object ToastDurations {
    fun forSeverity(severity: ToastSeverity): Int = when (severity) {
        ToastSeverity.SUCCESS, ToastSeverity.INFO -> Toast.LENGTH_SHORT
        ToastSeverity.WARNING, ToastSeverity.ERROR -> Toast.LENGTH_LONG
    }
}

@Singleton
class ToastManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    fun show(text: String, severity: ToastSeverity) {
        require(text.isNotBlank()) { "Toast text cannot be blank" }
        val duration = ToastDurations.forSeverity(severity)
        val showToast = { Toast.makeText(context, text, duration).show() }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            showToast()
        } else {
            mainHandler.post { showToast() }
        }
    }
}
