package com.youssefsolh.personalwallet.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.youssefsolh.personalwallet.data.local.FinishedChanges
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.data.local.dataStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object PreferencesModule {

    @Provides
    @Singleton
    fun provideUserPreferences(
        @ApplicationContext context: Context,
        settings: DataStore<Preferences>
    ): UserPreferences {
        return UserPreferences(context, settings)
    }

    /** For parts of the app that keep settings of their own. There is one store for the whole app. */
    @Provides
    @Singleton
    fun provideSettingsStore(@ApplicationContext context: Context): DataStore<Preferences> = FinishedChanges(context.dataStore)

    @Provides
    fun provideBackupTimeStore(userPreferences: UserPreferences): com.youssefsolh.personalwallet.data.local.BackupTimeStore =
        userPreferences
}
