package com.youssefsolh.personalwallet.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import com.youssefsolh.personalwallet.domain.repository.CheckRecord
import com.youssefsolh.personalwallet.domain.repository.CheckResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CheckRecordStore @Inject constructor(private val settings: DataStore<Preferences>) : CheckRecord {

    override val result: Flow<CheckResult?> = settings.data.map { read(it) }.distinctUntilChanged()

    override suspend fun save(result: CheckResult) {
        settings.edit { write(it, result) }
    }

    override suspend fun update(change: (CheckResult) -> CheckResult) {
        settings.edit { stored -> read(stored)?.let { write(stored, change(it)) } }
    }

    private fun read(preferences: Preferences): CheckResult? {
        val time = preferences[TIME] ?: return null
        return CheckResult(
            time = time,
            hasWrongBalances = preferences[WRONG_BALANCES] ?: false,
            isFileDamaged = preferences[FILE_DAMAGED] ?: false,
            isClosed = preferences[CLOSED] ?: false
        )
    }

    private fun write(preferences: MutablePreferences, result: CheckResult) {
        preferences[TIME] = result.time
        preferences[WRONG_BALANCES] = result.hasWrongBalances
        preferences[FILE_DAMAGED] = result.isFileDamaged
        preferences[CLOSED] = result.isClosed
    }

    private companion object {
        val TIME = longPreferencesKey("data_check_time")
        val WRONG_BALANCES = booleanPreferencesKey("data_check_wrong_balances")
        val FILE_DAMAGED = booleanPreferencesKey("data_check_file_damaged")
        val CLOSED = booleanPreferencesKey("data_check_notice_closed")
    }
}
