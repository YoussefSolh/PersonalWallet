package com.youssefsolh.personalwallet.di

import com.youssefsolh.personalwallet.domain.planned.PlannedSource
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds

/** The parts of the app that plan payments of their own. Each adds itself with `@Binds @IntoSet` in a module of its own. */
@Module
@InstallIn(SingletonComponent::class)
abstract class PlannedModule {

    @Multibinds
    abstract fun plannedSources(): Set<PlannedSource>
}
