package com.youssefsolh.personalwallet.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore

/**
 * The file all settings are in. There may be only one of these for a file, so a part of the app
 * that keeps settings of its own takes the `DataStore<Preferences>` from Hilt.
 *
 * An unreadable file would otherwise fail every start of the app. The settings are lost, the
 * data is not: the id it is kept under is stored a second time, see [UserPreferences].
 */
internal val Context.dataStore: DataStore<Preferences> by preferencesDataStore(
    name = "user_preferences",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)
