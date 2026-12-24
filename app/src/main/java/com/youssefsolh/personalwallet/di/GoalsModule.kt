package com.youssefsolh.personalwallet.di

import com.youssefsolh.personalwallet.presentation.goals.GoalReachedNotice
import com.youssefsolh.personalwallet.presentation.home.HomeNoticeSource
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

@Module
@InstallIn(SingletonComponent::class)
abstract class GoalsModule {

    @Binds
    @IntoSet
    abstract fun bindGoalReachedNotice(impl: GoalReachedNotice): HomeNoticeSource
}
