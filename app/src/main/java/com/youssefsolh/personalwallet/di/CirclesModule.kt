package com.youssefsolh.personalwallet.di

import com.youssefsolh.personalwallet.domain.planned.PlannedSource
import com.youssefsolh.personalwallet.presentation.circles.CirclePlans
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

/** Lets savings circles count in the forecasts. */
@Module
@InstallIn(SingletonComponent::class)
abstract class CirclesModule {

    @Binds
    @IntoSet
    abstract fun plans(impl: CirclePlans): PlannedSource
}
