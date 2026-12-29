package com.bidunnn.musehub.core.security

import android.app.Activity
import android.view.WindowManager

object PrivacyWindowHelper {
    fun setSecureFlag(activity: Activity, enabled: Boolean) {
        if (enabled) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}
