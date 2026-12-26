package com.youssefsolh.personalwallet.data.importing

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.youssefsolh.personalwallet.data.local.AndroidKeyVault
import com.youssefsolh.personalwallet.data.local.KeyVault
import com.youssefsolh.personalwallet.data.local.SealedText
import com.youssefsolh.personalwallet.domain.matching.ReadingMemory
import com.youssefsolh.personalwallet.domain.matching.RememberedReading
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/** How to read the statements of each wallet. Encrypted, because words and names of the files can be told from it. */
@Singleton
class ReadingMemoryStore(private val settings: DataStore<Preferences>, vault: KeyVault) : ReadingMemory {

    @Inject constructor(settings: DataStore<Preferences>) : this(settings, AndroidKeyVault)

    private val note = SealedText(vault, alias = "statement_readings")
    private val changes = Mutex()

    override suspend fun get(walletId: String): RememberedReading? = read()[walletId]

    override suspend fun set(walletId: String, reading: RememberedReading) = changes.withLock {
        // The latest one goes to the end, so that those of wallets that are gone fall out some day
        val all = (read() - walletId + (walletId to reading)).entries.toList().takeLast(MOST).associate { it.toPair() }
        val sealed = withContext(Dispatchers.IO) { runCatching { note.seal(json.encodeToString(all)) } }
            // Then the app asks about the columns once more
            .onFailure { Log.w(TAG, "The columns can't be remembered: ${it.javaClass.simpleName}") }
            .getOrNull()
        settings.edit { if (sealed == null) it.remove(KEY) else it[KEY] = sealed }
        Unit
    }

    private suspend fun read(): Map<String, RememberedReading> {
        val sealed = settings.data.first()[KEY] ?: return emptyMap()
        val text = withContext(Dispatchers.IO) { note.open(sealed) } ?: return emptyMap()
        return try {
            json.decodeFromString<Map<String, RememberedReading>>(text)
        } catch (e: IllegalArgumentException) {
            // From a later version of the app
            emptyMap()
        }
    }

    companion object {
        /** Not encrypted, from a test build. Nothing reads it any more. */
        internal val OPEN_NOTE = stringPreferencesKey("statement_readings")
        private val KEY = stringPreferencesKey("sealed_statement_readings")
        private const val TAG = "ReadingMemoryStore"
        private const val MOST = 20
        private val json = Json { ignoreUnknownKeys = true }
    }
}
