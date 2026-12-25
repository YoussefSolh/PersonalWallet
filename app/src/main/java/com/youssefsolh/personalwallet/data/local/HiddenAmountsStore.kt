package com.youssefsolh.personalwallet.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Whether the user has hidden all amounts. It stays that way until they show them again. */
@Singleton
class HiddenAmountsStore @Inject constructor(private val settings: DataStore<Preferences>) {

    val areHidden: Flow<Boolean> = settings.data.map { it[HIDDEN] ?: false }.distinctUntilChanged()

    suspend fun setHidden(hidden: Boolean) {
        settings.edit { it[HIDDEN] = hidden }
    }

    private companion object {
        val HIDDEN = booleanPreferencesKey("amounts_hidden")
    }
}
