package com.youssefsolh.personalwallet.di

import com.youssefsolh.personalwallet.data.local.PayDaySettingsStore
import com.youssefsolh.personalwallet.domain.left.PayDaySettings
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** What is left until pay day. */
@Module
@InstallIn(SingletonComponent::class)
abstract class LeftModule {

    @Binds
    abstract fun bindPayDaySettings(impl: PayDaySettingsStore): PayDaySettings
}
