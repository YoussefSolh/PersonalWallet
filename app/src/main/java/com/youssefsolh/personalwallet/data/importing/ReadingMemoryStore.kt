package com.youssefsolh.personalwallet.data.importing

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.youssefsolh.personalwallet.domain.matching.ReadingMemory
import com.youssefsolh.personalwallet.domain.matching.RememberedReading
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/** Which column is which, and no more: nothing of what is in a statement. */
@Singleton
class ReadingMemoryStore @Inject constructor(private val settings: DataStore<Preferences>) : ReadingMemory {

    override suspend fun get(walletId: String): RememberedReading? = read(settings.data.first())[walletId]

    override suspend fun set(walletId: String, reading: RememberedReading) {
        settings.edit { preferences ->
            // The latest one goes to the end, so that those of wallets that are gone fall out some day
            val all = (read(preferences) - walletId + (walletId to reading)).entries.toList().takeLast(MOST).associate { it.toPair() }
            preferences[KEY] = json.encodeToString(all)
        }
    }

    private fun read(preferences: Preferences): Map<String, RememberedReading> = try {
        preferences[KEY]?.let { json.decodeFromString<Map<String, RememberedReading>>(it) }.orEmpty()
    } catch (e: IllegalArgumentException) {
        // From a later version of the app
        emptyMap()
    }

    private companion object {
        val KEY = stringPreferencesKey("statement_readings")
        const val MOST = 20
        val json = Json { ignoreUnknownKeys = true }
    }
}
