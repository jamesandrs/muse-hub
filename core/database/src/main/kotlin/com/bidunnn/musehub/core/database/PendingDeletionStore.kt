package com.bidunnn.musehub.core.database

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

@Singleton
class PendingDeletionStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    private val pendingKey = stringSetPreferencesKey("pending_profile_deletions")

    suspend fun enqueue(profileKey: String) {
        val key = profileKey.trim()
        if (key.isEmpty()) return
        dataStore.edit { prefs ->
            val current = prefs[pendingKey].orEmpty()
            prefs[pendingKey] = current + key
        }
    }

    suspend fun peekAll(): Set<String> = dataStore.data.first()[pendingKey].orEmpty()

    suspend fun remove(profileKey: String) {
        dataStore.edit { prefs ->
            val current = prefs[pendingKey].orEmpty()
            prefs[pendingKey] = current - profileKey
        }
    }
}
