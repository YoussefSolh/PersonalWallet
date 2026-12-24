package com.youssefsolh.personalwallet.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.youssefsolh.personalwallet.data.backup.AutoBackupInterval
import com.youssefsolh.personalwallet.data.backup.AutoBackupSettings
import com.youssefsolh.personalwallet.domain.model.SkippedRate
import com.youssefsolh.personalwallet.domain.util.parseOutsideNumber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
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
) : BackupTimeStore {
    companion object {
        private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(
            name = "user_preferences",
            // An unreadable file would otherwise fail every start of the app. The settings are
            // lost, the data is not: the guest id is kept a second time, see readGuestIdCopy
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
        )
        private val THEME_MODE_KEY = stringPreferencesKey("theme_mode")
        private val RESTORE_PROMPTED_EMAIL_KEY = stringPreferencesKey("restore_prompted_email")
        private val GUEST_USER_ID_KEY = stringPreferencesKey("guest_user_id")
        private val SESSION_MODE_KEY = stringPreferencesKey("session_mode")
        private fun lastBackupTimeKey(userId: String) = longPreferencesKey("last_backup_time_$userId")
        private fun restoreTimeKey(userId: String) = longPreferencesKey("restore_time_$userId")
        private val MOVE_DATA_ANSWERED_KEY = stringSetPreferencesKey("move_data_answered")
        private fun autoBackupIntervalKey(userId: String) = stringPreferencesKey("auto_backup_interval_$userId")
        private fun autoBackupWifiKey(userId: String) = booleanPreferencesKey("auto_backup_wifi_only_$userId")
        private fun autoBackupFailedKey(userId: String) = booleanPreferencesKey("auto_backup_failed_$userId")
        private val AUTO_RATES_KEY = booleanPreferencesKey("auto_exchange_rates")
        private val RATES_UPDATED_KEY = longPreferencesKey("exchange_rates_updated_at")
        private val RATES_TRIED_KEY = longPreferencesKey("exchange_rates_tried_at")
        private val RATES_SKIPPED_KEY = stringSetPreferencesKey("exchange_rates_skipped")
        private val APP_LOCK_KEY = booleanPreferencesKey("app_lock_enabled")

        const val SESSION_GOOGLE = "google"
        const val SESSION_GUEST = "guest"

        /** Signed out on purpose. Different from nothing stored, which older installs have while signed in. */
        const val SESSION_SIGNED_OUT = "signed_out"
    }

    private val guestIdMutex = Mutex()

    private val appLock = AppLockSetting(context.dataStore, APP_LOCK_KEY, note = File(context.noBackupFilesDir, "app_lock"))

    /** Whether the app asks for fingerprint, face or the device PIN when opened. */
    val appLockEnabled: Flow<Boolean> = appLock.enabled

    suspend fun setAppLockEnabled(enabled: Boolean) = appLock.set(enabled)

    /** One of the SESSION_ constants, or null when the app was never signed in to since this was added. */
    suspend fun getSessionMode(): String? = context.dataStore.data.first()[SESSION_MODE_KEY]

    suspend fun setSessionMode(mode: String) {
        context.dataStore.edit { it[SESSION_MODE_KEY] = mode }
    }

    /** Whether exchange rates are updated from the internet every day. Off until the user turns it on. */
    val autoRates: Flow<Boolean> = context.dataStore.data.map { it[AUTO_RATES_KEY] ?: false }

    suspend fun setAutoRates(enabled: Boolean) {
        context.dataStore.edit { it[AUTO_RATES_KEY] = enabled }
    }

    val ratesUpdatedAt: Flow<Long?> = context.dataStore.data.map { it[RATES_UPDATED_KEY] }

    /** [skipped] replaces what the update before had left for the user to decide on. */
    suspend fun setRatesUpdatedAt(time: Long, skipped: List<SkippedRate>) {
        context.dataStore.edit {
            it[RATES_UPDATED_KEY] = time
            it[RATES_TRIED_KEY] = time
            it[RATES_SKIPPED_KEY] = skipped.map { rate -> "${rate.code} ${rate.baseCode} ${rate.rate}" }.toSet()
        }
    }

    /** The rates that the last update did not save, because they looked wrong. */
    val skippedRates: Flow<List<SkippedRate>> = context.dataStore.data.map { preferences ->
        preferences[RATES_SKIPPED_KEY].orEmpty().sorted().mapNotNull { text ->
            // The settings file is the app's own, but one bad entry must not keep the screen from opening
            runCatching {
                val (code, baseCode, rate) = text.split(" ")
                SkippedRate(code, baseCode, parseOutsideNumber(rate))
            }.getOrNull()
        }
    }

    /** When the daily update last ran, whether or not the service had the rates. */
    val ratesTriedAt: Flow<Long?> = context.dataStore.data.map { it[RATES_TRIED_KEY] }

    /** Null forgets it, so that the update is due again. */
    suspend fun setRatesTriedAt(time: Long?) {
        context.dataStore.edit { if (time == null) it.remove(RATES_TRIED_KEY) else it[RATES_TRIED_KEY] = time }
    }

    /** Automatic backups go to the Drive of one account, so each account has its own setting. */
    fun autoBackup(userId: String): Flow<AutoBackupSettings> = context.dataStore.data.map { preferences ->
        val stored = preferences[autoBackupIntervalKey(userId)]
        AutoBackupSettings(
            interval = AutoBackupInterval.entries.firstOrNull { it.name == stored } ?: AutoBackupInterval.OFF,
            wifiOnly = preferences[autoBackupWifiKey(userId)] ?: true,
            lastFailed = preferences[autoBackupFailedKey(userId)] ?: false
        )
    }

    suspend fun setAutoBackup(userId: String, settings: AutoBackupSettings) {
        context.dataStore.edit {
            it[autoBackupIntervalKey(userId)] = settings.interval.name
            it[autoBackupWifiKey(userId)] = settings.wifiOnly
            it[autoBackupFailedKey(userId)] = settings.lastFailed
        }
    }

    suspend fun setAutoBackupFailed(userId: String, failed: Boolean) {
        context.dataStore.edit { it[autoBackupFailedKey(userId)] = failed }
    }

    /** See [DatabaseRecovery.isAutoBackupHeld]. */
    fun isAutoBackupHeld(): Boolean = DatabaseRecovery.isAutoBackupHeld(context)

    override suspend fun releaseAutoBackup() = DatabaseRecovery.releaseAutoBackup(context)

    /** Removes everything that is stored under the user's id. */
    suspend fun forget(userId: String) {
        context.dataStore.edit {
            it.remove(lastBackupTimeKey(userId))
            it.remove(restoreTimeKey(userId))
            it.remove(autoBackupIntervalKey(userId))
            it.remove(autoBackupWifiKey(userId))
            it.remove(autoBackupFailedKey(userId))
            it[MOVE_DATA_ANSWERED_KEY] = it[MOVE_DATA_ANSWERED_KEY].orEmpty() - userId
        }
    }

    /** Whether the account was already asked if it wants this device's guest wallets. */
    suspend fun hasAnsweredMoveData(userId: String): Boolean =
        userId in context.dataStore.data.first()[MOVE_DATA_ANSWERED_KEY].orEmpty()

    suspend fun markMoveDataAnswered(userId: String) {
        context.dataStore.edit { it[MOVE_DATA_ANSWERED_KEY] = it[MOVE_DATA_ANSWERED_KEY].orEmpty() + userId }
    }

    /** Returns this device's guest id, creating and storing one on first use. */
    suspend fun getOrCreateGuestUserId(): String = guestIdMutex.withLock {
        val stored = getGuestUserId()
        val id = stored ?: readGuestIdCopy() ?: "guest_${UUID.randomUUID()}"
        if (stored == null) setGuestUserId(id)
        if (!guestIdCopied) {
            writeGuestIdCopy(id)
            guestIdCopied = true
        }
        id
    }

    /**
     * A guest's wallets belong to this id. It is kept in a file of its own as well, so that
     * they are not lost to view when the settings file is damaged.
     */
    private val guestIdFile = File(context.noBackupFilesDir, "guest_id")
    private var guestIdCopied = false

    private suspend fun readGuestIdCopy(): String? = withContext(Dispatchers.IO) {
        runCatching { guestIdFile.readText().trim().takeIf { it.startsWith("guest_") } }.getOrNull()
    }

    private suspend fun writeGuestIdCopy(id: String) = withContext(Dispatchers.IO) {
        runCatching { if (readGuestIdCopy() != id) guestIdFile.writeText(id) }
        Unit
    }

    /** Time of the account's last successful Drive backup, or null. */
    override fun lastBackupTime(userId: String): Flow<Long?> = context.dataStore.data.map { it[lastBackupTimeKey(userId)] }

    override suspend fun setLastBackupTime(userId: String, time: Long?) {
        context.dataStore.edit { preferences ->
            if (time == null) preferences.remove(lastBackupTimeKey(userId)) else preferences[lastBackupTimeKey(userId)] = time
        }
    }

    override fun restoreTime(userId: String): Flow<Long?> = context.dataStore.data.map { it[restoreTimeKey(userId)] }

    override suspend fun setRestoreTime(userId: String, time: Long?) {
        context.dataStore.edit { preferences ->
            if (time == null) preferences.remove(restoreTimeKey(userId)) else preferences[restoreTimeKey(userId)] = time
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
}
