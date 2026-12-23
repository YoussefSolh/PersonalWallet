package com.youssefsolh.personalwallet.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Theme mode options for the app
 */
enum class ThemeMode {
    LIGHT,
    DARK,
    SYSTEM;

    companion object {
        fun fromString(value: String): ThemeMode {
            return values().find { it.name == value } ?: SYSTEM
        }
    }
}

/**
 * Repository for user preferences using DataStore
 */
@Singleton
class UserPreferences @Inject constructor(
    private val context: Context
) : LastBackupTimeStore {
    companion object {
        private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "user_preferences")
        private val THEME_MODE_KEY = stringPreferencesKey("theme_mode")
        private val RESTORE_PROMPTED_EMAIL_KEY = stringPreferencesKey("restore_prompted_email")
        private val GUEST_USER_ID_KEY = stringPreferencesKey("guest_user_id")
        private val ORPHANED_DATA_MIGRATED_KEY = booleanPreferencesKey("orphaned_data_migrated")
        private val SESSION_MODE_KEY = stringPreferencesKey("session_mode")
        private fun lastBackupTimeKey(userId: String) = longPreferencesKey("last_backup_time_$userId")
        private val APP_LOCK_KEY = booleanPreferencesKey("app_lock_enabled")

        const val SESSION_GOOGLE = "google"
        const val SESSION_GUEST = "guest"
    }

    private val guestIdMutex = Mutex()

    /** Whether the app asks for fingerprint, face or the device PIN when opened. */
    val appLockEnabled: Flow<Boolean> = context.dataStore.data.map { it[APP_LOCK_KEY] ?: false }

    suspend fun setAppLockEnabled(enabled: Boolean) {
        context.dataStore.edit { it[APP_LOCK_KEY] = enabled }
    }

    /** "google", "guest", or null when nobody is signed in. */
    suspend fun getSessionMode(): String? = context.dataStore.data.first()[SESSION_MODE_KEY]

    suspend fun setSessionMode(mode: String?) {
        context.dataStore.edit { preferences ->
            if (mode == null) preferences.remove(SESSION_MODE_KEY) else preferences[SESSION_MODE_KEY] = mode
        }
    }

    /** Returns this device's guest id, creating and storing one on first use. */
    suspend fun getOrCreateGuestUserId(): String = guestIdMutex.withLock {
        getGuestUserId() ?: "guest_${UUID.randomUUID()}".also { setGuestUserId(it) }
    }

    /** Time of the account's last successful Drive backup, or null. */
    override fun lastBackupTime(userId: String): Flow<Long?> = context.dataStore.data.map { it[lastBackupTimeKey(userId)] }

    override suspend fun setLastBackupTime(userId: String, time: Long?) {
        context.dataStore.edit { preferences ->
            if (time == null) preferences.remove(lastBackupTimeKey(userId)) else preferences[lastBackupTimeKey(userId)] = time
        }
    }

    /**
     * Get the current theme mode as a Flow
     */
    val themeMode: Flow<ThemeMode> = context.dataStore.data.map { preferences ->
        val themeModeString = preferences[THEME_MODE_KEY] ?: ThemeMode.SYSTEM.name
        ThemeMode.fromString(themeModeString)
    }

    /**
     * Set the theme mode
     */
    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { preferences ->
            preferences[THEME_MODE_KEY] = mode.name
        }
    }

    /**
     * Check if the user has been prompted to restore backup for this email
     */
    suspend fun hasBeenPromptedForRestore(email: String): Boolean {
        val preferences = context.dataStore.data.map { it[RESTORE_PROMPTED_EMAIL_KEY] }
        return preferences.map { it == email }.map { it ?: false }.first()
    }

    /**
     * Mark that the user has been prompted to restore backup for this email
     */
    suspend fun markRestorePrompted(email: String) {
        context.dataStore.edit { preferences ->
            preferences[RESTORE_PROMPTED_EMAIL_KEY] = email
        }
    }

    /**
     * Clear the restore prompted state (for testing or when signing out)
     */
    suspend fun clearRestorePrompted() {
        context.dataStore.edit { preferences ->
            preferences.remove(RESTORE_PROMPTED_EMAIL_KEY)
        }
    }

    /**
     * Get the stored guest user ID
     */
    suspend fun getGuestUserId(): String? {
        val preferences = context.dataStore.data.first()
        return preferences[GUEST_USER_ID_KEY]
    }

    /**
     * Set the guest user ID
     */
    suspend fun setGuestUserId(guestId: String) {
        context.dataStore.edit { preferences ->
            preferences[GUEST_USER_ID_KEY] = guestId
        }
    }

    /**
     * Clear the guest user ID
     */
    suspend fun clearGuestUserId() {
        context.dataStore.edit { preferences ->
            preferences.remove(GUEST_USER_ID_KEY)
        }
    }

    /**
     * Check if orphaned data has been migrated
     */
    suspend fun isOrphanedDataMigrated(): Boolean {
        val preferences = context.dataStore.data.first()
        return preferences[ORPHANED_DATA_MIGRATED_KEY] ?: false
    }

    /**
     * Mark orphaned data as migrated
     */
    suspend fun setOrphanedDataMigrated(migrated: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[ORPHANED_DATA_MIGRATED_KEY] = migrated
        }
    }
}
