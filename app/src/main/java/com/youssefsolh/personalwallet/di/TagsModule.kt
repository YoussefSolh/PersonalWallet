package com.youssefsolh.personalwallet.di

import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.data.local.dao.TagDao
import com.youssefsolh.personalwallet.data.repository.TagRepositoryImpl
import com.youssefsolh.personalwallet.domain.repository.TagRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class TagsModule {

    @Binds
    abstract fun bindTagRepository(impl: TagRepositoryImpl): TagRepository

    companion object {
        @Provides
        fun provideTagDao(database: WalletDatabase): TagDao = database.tagDao()
    }
}
