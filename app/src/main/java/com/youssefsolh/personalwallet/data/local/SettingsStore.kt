package com.youssefsolh.personalwallet.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * The file all settings are in. There may be only one of these for a file, so a part of the app
 * that keeps settings of its own takes the `DataStore<Preferences>` from Hilt.
 *
 * An unreadable file would otherwise fail every start of the app. The settings are lost, the
 * data is not: the id it is kept under is stored a second time, see [DataOwner].
 */
internal val Context.dataStore: DataStore<Preferences> by preferencesDataStore(
    name = "user_preferences",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

/**
 * Finishes each change that was begun. A switch is often the last thing somebody taps on a page, and
 * a page that closes stops everything that is still going on for it.
 */
internal class FinishedChanges(private val settings: DataStore<Preferences>) : DataStore<Preferences> by settings {
    override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
        withContext(NonCancellable) { settings.updateData(transform) }
}
