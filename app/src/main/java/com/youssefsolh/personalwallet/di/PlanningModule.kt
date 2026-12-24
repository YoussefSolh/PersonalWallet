package com.youssefsolh.personalwallet.di

import com.youssefsolh.personalwallet.data.local.PeriodSettingsStore
import com.youssefsolh.personalwallet.data.reminders.ReminderSettingsStore
import com.youssefsolh.personalwallet.domain.repository.PeriodSettings
import com.youssefsolh.personalwallet.domain.repository.ReminderStore
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Budgets and their periods, bills and reminders. */
@Module
@InstallIn(SingletonComponent::class)
abstract class PlanningModule {

    @Binds
    abstract fun bindPeriodSettings(impl: PeriodSettingsStore): PeriodSettings

    @Binds
    abstract fun bindReminderStore(impl: ReminderSettingsStore): ReminderStore
}
