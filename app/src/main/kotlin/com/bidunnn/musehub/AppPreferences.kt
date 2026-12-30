package com.bidunnn.musehub

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.bidunnn.musehub.core.ui.theme.ThemeMode
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Singleton
class AppPreferences @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    private val themeKey = stringPreferencesKey("theme_mode")
    private val flagSecureKey = booleanPreferencesKey("flag_secure")
    private val hidePreviewsKey = booleanPreferencesKey("hide_notification_previews")
    private val biometricLockKey = booleanPreferencesKey("biometric_lock")
    private val firstStartupPermissionsRequestedKey = booleanPreferencesKey("first_startup_permissions_requested")

    val themeMode: Flow<ThemeMode> = dataStore.data.map { prefs ->
        prefs[themeKey]?.let { raw -> runCatching { ThemeMode.valueOf(raw) }.getOrNull() } ?: ThemeMode.SYSTEM
    }

    val flagSecureEnabled: Flow<Boolean> = dataStore.data.map { it[flagSecureKey] ?: false }
    val hideNotificationPreviews: Flow<Boolean> = dataStore.data.map { it[hidePreviewsKey] ?: false }
    val biometricLockEnabled: Flow<Boolean> = dataStore.data.map { it[biometricLockKey] ?: false }
    val firstStartupPermissionsRequested: Flow<Boolean> = dataStore.data.map { it[firstStartupPermissionsRequestedKey] ?: false }

    suspend fun setThemeMode(mode: ThemeMode) { dataStore.edit { it[themeKey] = mode.name } }
    suspend fun setFlagSecure(enabled: Boolean) { dataStore.edit { it[flagSecureKey] = enabled } }
    suspend fun setHidePreviews(enabled: Boolean) { dataStore.edit { it[hidePreviewsKey] = enabled } }
    suspend fun setBiometricLock(enabled: Boolean) { dataStore.edit { it[biometricLockKey] = enabled } }
    suspend fun setFirstStartupPermissionsRequested(value: Boolean) {
        dataStore.edit { it[firstStartupPermissionsRequestedKey] = value }
    }
}
