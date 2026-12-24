package com.youssefsolh.personalwallet.di

import com.youssefsolh.personalwallet.data.local.CheckRecordStore
import com.youssefsolh.personalwallet.domain.repository.CheckRecord
import com.youssefsolh.personalwallet.domain.util.Background
import com.youssefsolh.personalwallet.presentation.home.DataCheckNotice
import com.youssefsolh.personalwallet.presentation.home.HomeNoticeSource
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import dagger.multibindings.Multibinds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

@Module
@InstallIn(SingletonComponent::class)
abstract class HomeModule {

    @Multibinds
    abstract fun homeNoticeSources(): Set<@JvmSuppressWildcards HomeNoticeSource>

    @Binds
    @IntoSet
    abstract fun bindDataCheckNotice(notice: DataCheckNotice): HomeNoticeSource

    @Binds
    abstract fun bindCheckRecord(store: CheckRecordStore): CheckRecord

    companion object {
        @Provides
        @Background
        fun provideBackground(): CoroutineDispatcher = Dispatchers.Default
    }
}
