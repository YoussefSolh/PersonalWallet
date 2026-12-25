package com.youssefsolh.personalwallet.data.importing

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.youssefsolh.personalwallet.data.local.AndroidKeyVault
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.KeyVault
import com.youssefsolh.personalwallet.data.local.SealedText
import com.youssefsolh.personalwallet.domain.importing.LastImport
import com.youssefsolh.personalwallet.domain.importing.LastImportStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/** Encrypted, because the note says by how much the import has changed the start of a wallet. */
@Singleton
class LastImportStoreImpl(
    private val settings: DataStore<Preferences>,
    private val owner: DataOwner,
    vault: KeyVault
) : LastImportStore {

    @Inject constructor(settings: DataStore<Preferences>, owner: DataOwner) : this(settings, owner, AndroidKeyVault)

    private val note = SealedText(vault, alias = "last_import")

    private suspend fun key() = stringPreferencesKey("last_import_" + owner.id())

    override suspend fun get(): LastImport? {
        val sealed = settings.data.first()[key()] ?: return null
        val text = withContext(Dispatchers.IO) { note.open(sealed) } ?: return null
        return try {
            json.decodeFromString<LastImport>(text)
        } catch (e: SerializationException) {
            // From a later version of the app
            null
        }
    }

    override suspend fun set(import: LastImport?) {
        val key = key()
        val sealed = import?.let {
            withContext(Dispatchers.IO) { runCatching { note.seal(json.encodeToString(LastImport.serializer(), it)) } }
                // Then it can't be undone. That is no reason to let the import itself fail
                .onFailure { Log.w(TAG, "The import can't be noted down: ${it.javaClass.simpleName}") }
                .getOrNull()
        }
        settings.edit { if (sealed == null) it.remove(key) else it[key] = sealed }
        if (sealed == null) withContext(Dispatchers.IO) { note.forgetKey() }
    }

    private companion object {
        const val TAG = "LastImportStore"
        val json = Json { ignoreUnknownKeys = true }
    }
}
