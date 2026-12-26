package com.youssefsolh.personalwallet.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/** Whether the user has hidden all amounts. It stays that way until they show them again. */
@Singleton
class HiddenAmountsStore internal constructor(settings: DataStore<Preferences>, note: File) {

    @Inject constructor(@ApplicationContext context: Context, settings: DataStore<Preferences>) : this(settings, noteIn(context))

    private val switch = NotedSwitch(settings, booleanPreferencesKey("amounts_hidden"), note)

    val areHidden: Flow<Boolean> = switch.enabled

    suspend fun setHidden(hidden: Boolean) = switch.set(hidden)

    internal companion object {
        fun noteIn(context: Context) = File(context.noBackupFilesDir, "amounts_hidden")
    }
}
