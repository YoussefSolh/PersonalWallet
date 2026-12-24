package com.youssefsolh.personalwallet.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import com.youssefsolh.personalwallet.domain.model.DailyWorkTimes
import com.youssefsolh.personalwallet.domain.repository.DailyWorkStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DailyWorkSettings @Inject constructor(private val store: DataStore<Preferences>) : DailyWorkStore {

    override val times: Flow<DailyWorkTimes> =
        store.data.map { DailyWorkTimes(last = it[LAST], gapSeenAt = it[GAP_SEEN_AT]) }.distinctUntilChanged()

    override suspend fun save(times: DailyWorkTimes) {
        store.edit {
            it.put(LAST, times.last)
            it.put(GAP_SEEN_AT, times.gapSeenAt)
        }
    }

    private fun MutablePreferences.put(key: Preferences.Key<Long>, value: Long?) {
        if (value == null) remove(key) else this[key] = value
    }

    private companion object {
        val LAST = longPreferencesKey("daily_work_last")
        val GAP_SEEN_AT = longPreferencesKey("daily_work_gap_seen_at")
    }
}
