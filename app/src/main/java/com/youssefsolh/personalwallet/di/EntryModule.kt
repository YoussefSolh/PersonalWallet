package com.youssefsolh.personalwallet.di

import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.data.local.dao.EntryHistoryDao
import com.youssefsolh.personalwallet.data.repository.EntryHistoryImpl
import com.youssefsolh.personalwallet.domain.repository.EntryHistory
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** For the form of a transaction: what it knows about earlier ones. */
@Module
@InstallIn(SingletonComponent::class)
abstract class EntryModule {

    @Binds
    abstract fun bindEntryHistory(impl: EntryHistoryImpl): EntryHistory

    companion object {
        @Provides
        fun provideEntryHistoryDao(database: WalletDatabase): EntryHistoryDao = database.entryHistoryDao()
    }
}
