package com.cairn.app.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

val Context.cairnDataStore: DataStore<Preferences> by preferencesDataStore(name = "cairn_prefs")

data class CairnPreferences(
    val onboardingDone: Boolean = false,
    val lockEnabled: Boolean = true,
    val autoLockMinutes: Int = 1,
    val darkTheme: Boolean = true,
    val dynamicColor: Boolean = false,
    val backendBaseUrl: String = DEFAULT_BACKEND_URL,
    val authToken: String? = null,
    val authEmail: String? = null,
    val lastArchivedCallTimestamp: Long = 0L
) {
    companion object {
        const val DEFAULT_BACKEND_URL = "https://cairn-backup-backend.onrender.com/"
    }
}

@Singleton
class PreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val store get() = context.cairnDataStore

    val preferences: Flow<CairnPreferences> = store.data.map { p ->
        CairnPreferences(
            onboardingDone = p[ONBOARDING_DONE] ?: false,
            lockEnabled = p[LOCK_ENABLED] ?: true,
            autoLockMinutes = p[AUTO_LOCK_MINUTES] ?: 1,
            darkTheme = p[DARK_THEME] ?: true,
            dynamicColor = p[DYNAMIC_COLOR] ?: false,
            backendBaseUrl = p[BACKEND_URL] ?: CairnPreferences.DEFAULT_BACKEND_URL,
            authToken = p[AUTH_TOKEN],
            authEmail = p[AUTH_EMAIL],
            lastArchivedCallTimestamp = p[LAST_ARCHIVED] ?: 0L
        )
    }

    suspend fun current(): CairnPreferences = preferences.first()

    suspend fun setOnboardingDone(done: Boolean) = edit { it[ONBOARDING_DONE] = done }
    suspend fun setLockEnabled(enabled: Boolean) = edit { it[LOCK_ENABLED] = enabled }
    suspend fun setAutoLockMinutes(minutes: Int) = edit { it[AUTO_LOCK_MINUTES] = minutes }
    suspend fun setDarkTheme(dark: Boolean) = edit { it[DARK_THEME] = dark }
    suspend fun setDynamicColor(dynamic: Boolean) = edit { it[DYNAMIC_COLOR] = dynamic }
    suspend fun setBackendBaseUrl(url: String) = edit { it[BACKEND_URL] = url }
    suspend fun setLastArchivedCallTimestamp(epoch: Long) = edit { it[LAST_ARCHIVED] = epoch }

    suspend fun setAuth(token: String?, email: String?) = edit {
        if (token == null) it.remove(AUTH_TOKEN) else it[AUTH_TOKEN] = token
        if (email == null) it.remove(AUTH_EMAIL) else it[AUTH_EMAIL] = email
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        store.edit(block)
    }

    companion object {
        private val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        private val LOCK_ENABLED = booleanPreferencesKey("lock_enabled")
        private val AUTO_LOCK_MINUTES = intPreferencesKey("auto_lock_minutes")
        private val DARK_THEME = booleanPreferencesKey("dark_theme")
        private val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        private val BACKEND_URL = stringPreferencesKey("backend_base_url")
        private val AUTH_TOKEN = stringPreferencesKey("auth_token")
        private val AUTH_EMAIL = stringPreferencesKey("auth_email")
        private val LAST_ARCHIVED = longPreferencesKey("last_archived_call_timestamp")
    }
}
