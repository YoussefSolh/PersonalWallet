package com.youssefsolh.personalwallet.data.importing

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.youssefsolh.personalwallet.data.local.CurrentUserProvider
import com.youssefsolh.personalwallet.domain.importing.LastImport
import com.youssefsolh.personalwallet.domain.importing.LastImportStore
import kotlinx.coroutines.flow.first
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LastImportStoreImpl @Inject constructor(
    private val settings: DataStore<Preferences>,
    private val currentUserProvider: CurrentUserProvider
) : LastImportStore {

    private suspend fun key() = stringPreferencesKey("last_import_" + currentUserProvider.getCurrentUserId())

    override suspend fun get(): LastImport? {
        val text = settings.data.first()[key()] ?: return null
        return try {
            json.decodeFromString<LastImport>(text)
        } catch (e: SerializationException) {
            // From a later version of the app
            null
        }
    }

    override suspend fun set(import: LastImport?) {
        val key = key()
        settings.edit { if (import == null) it.remove(key) else it[key] = json.encodeToString(LastImport.serializer(), import) }
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
