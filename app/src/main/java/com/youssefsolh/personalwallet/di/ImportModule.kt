package com.youssefsolh.personalwallet.di

import com.youssefsolh.personalwallet.data.importing.ImportRepositoryImpl
import com.youssefsolh.personalwallet.data.importing.LastImportStoreImpl
import com.youssefsolh.personalwallet.data.importing.ReadingMemoryStore
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.data.local.dao.ImportDao
import com.youssefsolh.personalwallet.domain.importing.BuiltInCategoryNames
import com.youssefsolh.personalwallet.domain.importing.ImportRepository
import com.youssefsolh.personalwallet.domain.importing.LastImportStore
import com.youssefsolh.personalwallet.domain.matching.ReadingMemory
import com.youssefsolh.personalwallet.presentation.importing.TranslatedCategoryNames
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class ImportModule {

    @Binds
    abstract fun bindImportRepository(impl: ImportRepositoryImpl): ImportRepository

    @Binds
    abstract fun bindLastImportStore(impl: LastImportStoreImpl): LastImportStore

    @Binds
    abstract fun bindBuiltInCategoryNames(impl: TranslatedCategoryNames): BuiltInCategoryNames

    @Binds
    abstract fun bindReadingMemory(impl: ReadingMemoryStore): ReadingMemory

    companion object {
        @Provides
        fun provideImportDao(database: WalletDatabase): ImportDao = database.importDao()
    }
}
