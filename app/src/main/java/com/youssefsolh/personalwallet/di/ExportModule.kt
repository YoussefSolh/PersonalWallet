package com.youssefsolh.personalwallet.di

import com.youssefsolh.personalwallet.data.exporting.ExportRepositoryImpl
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.data.local.dao.ExportDao
import com.youssefsolh.personalwallet.domain.exporting.ExportRepository
import com.youssefsolh.personalwallet.domain.exporting.ExportWords
import com.youssefsolh.personalwallet.presentation.exporting.TranslatedExportWords
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class ExportModule {

    @Binds
    abstract fun bindExportRepository(impl: ExportRepositoryImpl): ExportRepository

    /** New each time, because it has the words of one language. */
    @Binds
    abstract fun bindExportWords(impl: TranslatedExportWords): ExportWords

    companion object {
        @Provides
        fun provideExportDao(database: WalletDatabase): ExportDao = database.exportDao()
    }
}
