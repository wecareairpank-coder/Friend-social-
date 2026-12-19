package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.friendSocialPrefs by preferencesDataStore(name = "friend_social_prefs")

class ThemePreferences(private val context: Context) {
    private val darkModeKey = booleanPreferencesKey("dark_mode_enabled")
    private val soundEnabledKey = booleanPreferencesKey("sound_enabled")

    val darkModeFlow: Flow<Boolean> = context.friendSocialPrefs.data
        .map { prefs -> prefs[darkModeKey] ?: true }

    val soundEnabledFlow: Flow<Boolean> = context.friendSocialPrefs.data
        .map { prefs -> prefs[soundEnabledKey] ?: true }

    suspend fun setDarkMode(enabled: Boolean) {
        context.friendSocialPrefs.edit { it[darkModeKey] = enabled }
    }

    suspend fun setSoundEnabled(enabled: Boolean) {
        context.friendSocialPrefs.edit { it[soundEnabledKey] = enabled }
    }
}
