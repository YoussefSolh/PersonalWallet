package com.youssefsolh.personalwallet.di

import android.content.Context
import com.youssefsolh.personalwallet.data.crash.CrashNotes
import com.youssefsolh.personalwallet.data.crash.LastExits
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object CrashModule {

    /** One for the whole app, so that Home notices when the report has been read or deleted. */
    @Provides
    @Singleton
    fun provideCrashNotes(@ApplicationContext context: Context): CrashNotes = CrashNotes.of(context)

    @Provides
    fun provideLastExits(@ApplicationContext context: Context, notes: CrashNotes): LastExits = LastExits(context, notes)
}
