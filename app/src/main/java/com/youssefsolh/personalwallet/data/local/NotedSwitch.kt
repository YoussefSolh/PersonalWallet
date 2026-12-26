package com.youssefsolh.personalwallet.data.local

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File

/**
 * A switch that protects something and has to stay on: the app lock, or the one that hides all amounts.
 *
 * A damaged settings file is replaced by an empty one, and that must not turn it off. So there is also a [note]: a file
 * of its own that exists as long as the switch is on. It counts when the settings have no answer.
 */
internal class NotedSwitch(
    private val settings: DataStore<Preferences>,
    private val key: Preferences.Key<Boolean>,
    private val note: File
) {
    val enabled: Flow<Boolean> = settings.data
        .map { it[key] }
        .distinctUntilChanged()
        // Also written here: it may have been turned on before there was a note
        .map { stored -> stored?.also(::writeNote) ?: note.exists() }
        .flowOn(Dispatchers.IO)

    suspend fun set(enabled: Boolean) {
        settings.edit { it[key] = enabled }
        withContext(Dispatchers.IO) { writeNote(enabled) }
    }

    /** The settings are what counts, so a failure here can wait for the next time they are read. */
    private fun writeNote(enabled: Boolean) {
        runCatching { if (enabled) note.createNewFile() else note.delete() }
            .onFailure { Log.w("NotedSwitch", "Writing the note failed", it) }
    }
}
