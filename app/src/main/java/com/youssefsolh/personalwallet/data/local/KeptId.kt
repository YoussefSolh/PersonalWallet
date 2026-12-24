package com.youssefsolh.personalwallet.data.local

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.youssefsolh.personalwallet.domain.util.resultOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File

/**
 * An id the app can't do without. It is stored twice, in the settings and in a file of its own,
 * because a damaged settings file is replaced by an empty one: the data under the id would still
 * be there, but no screen would find it.
 */
internal class KeptId(private val settings: DataStore<Preferences>, name: String, private val copy: File) {

    val key: Preferences.Key<String> = stringPreferencesKey(name)

    suspend fun read(): String? {
        val stored = settings.data.first()[key]
        val id = stored ?: readCopy() ?: return null
        if (stored == null) settings.edit { it[key] = id }
        // Also when nothing was missing: the first versions kept no copy
        writeCopy(id)
        return id
    }

    suspend fun write(id: String) {
        settings.edit { it[key] = id }
        writeCopy(id)
    }

    suspend fun forget() {
        settings.edit { it.remove(key) }
        withContext(Dispatchers.IO) { copy.delete() }
    }

    private suspend fun readCopy(): String? = withContext(Dispatchers.IO) {
        runCatching { copy.readText().trim().ifEmpty { null } }.getOrNull()
    }

    /** Where there is no room for the copy the settings have to do. */
    private suspend fun writeCopy(id: String) = withContext(Dispatchers.IO) {
        resultOf {
            if (readCopy() != id) {
                // By way of a second file: half an id would be worse than none
                val fresh = File(copy.path + ".new")
                fresh.writeText(id)
                fresh.renameTo(copy)
            }
        }.onFailure { Log.w("KeptId", "Writing the copy failed", it) }
        Unit
    }
}
