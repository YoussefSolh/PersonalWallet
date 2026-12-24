package com.youssefsolh.personalwallet.di

import com.youssefsolh.personalwallet.presentation.home.HomeNoticeSource
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds

@Module
@InstallIn(SingletonComponent::class)
abstract class HomeModule {

    @Multibinds
    abstract fun homeNoticeSources(): Set<@JvmSuppressWildcards HomeNoticeSource>
}
