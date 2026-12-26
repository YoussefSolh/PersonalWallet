package com.youssefsolh.personalwallet.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.youssefsolh.personalwallet.data.backup.AutoBackupInterval
import com.youssefsolh.personalwallet.data.backup.AutoBackupSettings
import com.youssefsolh.personalwallet.data.importing.ReadingMemoryStore
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.model.SkippedRate
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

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
    private val context: Context,
    private val store: DataStore<Preferences>
) : BackupTimeStore {
    companion object {
        private val THEME_MODE_KEY = stringPreferencesKey("theme_mode")

        /** The address of the connected Google account, for the backups in its Drive. */
        internal val DRIVE_ACCOUNT = stringPreferencesKey("drive_account")

        internal fun lastBackupTimeKey(userId: String) = longPreferencesKey("last_backup_time_$userId")
        private fun restoreTimeKey(userId: String) = longPreferencesKey("restore_time_$userId")
        private fun remindersBeforeKey(userId: String) = stringPreferencesKey("restore_reminders_before_$userId")
        private fun autoBackupIntervalKey(userId: String) = stringPreferencesKey("auto_backup_interval_$userId")
        private fun autoBackupWifiKey(userId: String) = booleanPreferencesKey("auto_backup_wifi_only_$userId")
        private fun autoBackupFailedKey(userId: String) = booleanPreferencesKey("auto_backup_failed_$userId")
        private fun autoBackupProblemKey(userId: String) = stringPreferencesKey("auto_backup_problem_$userId")
        private fun flawsKey(userId: String) = intPreferencesKey("backup_flaws_$userId")
        private fun autoBackupSinceKey(userId: String) = longPreferencesKey("auto_backup_since_$userId")
        private val AUTO_RATES_KEY = booleanPreferencesKey("auto_exchange_rates")
        private val RATES_UPDATED_KEY = longPreferencesKey("exchange_rates_updated_at")
        private val RATES_TRIED_KEY = longPreferencesKey("exchange_rates_tried_at")
        private val RATES_SKIPPED_KEY = stringSetPreferencesKey("exchange_rates_skipped")
        private val APP_LOCK_KEY = booleanPreferencesKey("app_lock_enabled")
    }

    private val appLock = NotedSwitch(store, APP_LOCK_KEY, note = File(context.noBackupFilesDir, "app_lock"))

    /** Whether the app asks for fingerprint, face or the device PIN when opened. */
    val appLockEnabled: Flow<Boolean> = appLock.enabled

    suspend fun setAppLockEnabled(enabled: Boolean) = appLock.set(enabled)

    /** The address of the connected Google account, or null. All the app keeps about a person. */
    val driveAccount: Flow<String?> = store.data.map { it[DRIVE_ACCOUNT] }.distinctUntilChanged()

    suspend fun setDriveAccount(address: String?) {
        store.edit { if (address == null) it.remove(DRIVE_ACCOUNT) else it[DRIVE_ACCOUNT] = address }
    }

    /** Whether exchange rates are updated from the internet every day. Off until the user turns it on. */
    val autoRates: Flow<Boolean> = store.data.map { it[AUTO_RATES_KEY] ?: false }

    suspend fun setAutoRates(enabled: Boolean) {
        store.edit { it[AUTO_RATES_KEY] = enabled }
    }

    val ratesUpdatedAt: Flow<Long?> = store.data.map { it[RATES_UPDATED_KEY] }

    /** [skipped] replaces what the update before had left for the user to decide on. */
    suspend fun setRatesUpdatedAt(time: Long, skipped: List<SkippedRate>) {
        store.edit {
            it[RATES_UPDATED_KEY] = time
            it[RATES_TRIED_KEY] = time
            it[RATES_SKIPPED_KEY] = skipped.map(SkippedRate::toText).toSet()
        }
    }

    /** The rates that the last update did not save, because they looked wrong. */
    val skippedRates: Flow<List<SkippedRate>> =
        store.data.map { it[RATES_SKIPPED_KEY].orEmpty().sorted().mapNotNull(SkippedRate::fromText) }

    /** When the daily update last ran, whether or not the service had the rates. */
    val ratesTriedAt: Flow<Long?> = store.data.map { it[RATES_TRIED_KEY] }

    /** Null forgets it, so that the update is due again. */
    suspend fun setRatesTriedAt(time: Long?) {
        store.edit { if (time == null) it.remove(RATES_TRIED_KEY) else it[RATES_TRIED_KEY] = time }
    }

    /** Each target of automatic backups has settings of its own. For Google Drive [userId] is the owner of the data. */
    fun autoBackup(userId: String): Flow<AutoBackupSettings> = store.data.map { preferences ->
        val interval = preferences[autoBackupIntervalKey(userId)]
        val problem = preferences[autoBackupProblemKey(userId)]
        AutoBackupSettings(
            interval = AutoBackupInterval.entries.firstOrNull { it.name == interval } ?: AutoBackupInterval.OFF,
            wifiOnly = preferences[autoBackupWifiKey(userId)] ?: true,
            lastFailed = preferences[autoBackupFailedKey(userId)] ?: false,
            problem = DomainError.entries.firstOrNull { it.name == problem },
            since = preferences[autoBackupSinceKey(userId)]
        )
    }

    suspend fun setAutoBackup(userId: String, settings: AutoBackupSettings) {
        store.edit {
            it[autoBackupIntervalKey(userId)] = settings.interval.name
            it[autoBackupWifiKey(userId)] = settings.wifiOnly
            it.setFailed(userId, settings.lastFailed, settings.problem)
            if (settings.since == null) it.remove(autoBackupSinceKey(userId)) else it[autoBackupSinceKey(userId)] = settings.since
        }
    }

    /** [problem] is the reason, if there is one that the user can be told. */
    suspend fun setAutoBackupFailed(userId: String, failed: Boolean, problem: DomainError? = null) {
        store.edit { it.setFailed(userId, failed, problem) }
    }

    private fun MutablePreferences.setFailed(userId: String, failed: Boolean, problem: DomainError?) {
        this[autoBackupFailedKey(userId)] = failed
        if (problem == null) remove(autoBackupProblemKey(userId)) else this[autoBackupProblemKey(userId)] = problem.name
    }

    /** See [DatabaseRecovery.isAutoBackupHeld]. */
    fun isAutoBackupHeld(): Boolean = DatabaseRecovery.isAutoBackupHeld(context)

    override fun flaws(userId: String): Flow<Int> = store.data.map { it[flawsKey(userId)] ?: 0 }

    override suspend fun setFlaws(userId: String, count: Int) {
        // Nearly always there are none, and then nothing is written
        if (flaws(userId).first() == count) return
        store.edit { if (count == 0) it.remove(flawsKey(userId)) else it[flawsKey(userId)] = count }
    }

    override suspend fun releaseAutoBackup() = DatabaseRecovery.releaseAutoBackup(context)

    /** Removes all settings, except for how the app looks and whether it is locked. */
    suspend fun forgetEverything() {
        // First, or it would count as soon as the settings have no answer
        withContext(Dispatchers.IO) { HiddenAmountsStore.noteIn(context).delete() }
        val staying = setOf<Preferences.Key<*>>(THEME_MODE_KEY, LookSettings.WALLPAPER_COLORS, LookSettings.DRAWN_ICONS, APP_LOCK_KEY)
        store.edit { settings -> (settings.asMap().keys - staying).forEach { settings.remove(it) } }
    }

    /** Removes notes that no version writes any more. */
    suspend fun forgetOldNotes() {
        if (ReadingMemoryStore.OPEN_NOTE in store.data.first()) store.edit { it.remove(ReadingMemoryStore.OPEN_NOTE) }
    }

    /** Time of the last successful backup, or null. */
    override fun lastBackupTime(userId: String): Flow<Long?> = store.data.map { it[lastBackupTimeKey(userId)] }

    override suspend fun setLastBackupTime(userId: String, time: Long?) {
        store.edit { preferences ->
            if (time == null) preferences.remove(lastBackupTimeKey(userId)) else preferences[lastBackupTimeKey(userId)] = time
        }
    }

    override fun restoreTime(userId: String): Flow<Long?> = store.data.map { it[restoreTimeKey(userId)] }

    override suspend fun setRestoreTime(userId: String, time: Long?) = setRestoreTimes(mapOf(userId to time))

    override suspend fun setRestoreTimes(times: Map<String, Long?>, remindersBefore: Map<String, String?>) {
        store.edit { preferences ->
            times.forEach { (userId, time) ->
                if (time == null) preferences.remove(restoreTimeKey(userId)) else preferences[restoreTimeKey(userId)] = time
                val reminders = remindersBefore[userId].takeIf { time != null }
                if (reminders == null) preferences.remove(remindersBeforeKey(userId)) else preferences[remindersBeforeKey(userId)] = reminders
            }
        }
    }

    override suspend fun remindersBefore(userId: String): String? = store.data.first()[remindersBeforeKey(userId)]

    /**
     * Get the current theme mode as a Flow
     */
    val themeMode: Flow<ThemeMode> = store.data.map { preferences ->
        val themeModeString = preferences[THEME_MODE_KEY] ?: ThemeMode.SYSTEM.name
        ThemeMode.fromString(themeModeString)
    }

    /**
     * Set the theme mode
     */
    suspend fun setThemeMode(mode: ThemeMode) {
        store.edit { preferences ->
            preferences[THEME_MODE_KEY] = mode.name
        }
    }
}
