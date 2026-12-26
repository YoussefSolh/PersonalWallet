package com.youssefsolh.personalwallet.di

import com.youssefsolh.personalwallet.data.backup.BackupAlerts
import com.youssefsolh.personalwallet.data.reminders.AlertMarksStore
import com.youssefsolh.personalwallet.domain.repository.AlertStore
import com.youssefsolh.personalwallet.domain.usecase.AlertSource
import com.youssefsolh.personalwallet.domain.usecase.BillAlerts
import com.youssefsolh.personalwallet.domain.usecase.BudgetAlerts
import com.youssefsolh.personalwallet.domain.usecase.CardBillAlerts
import com.youssefsolh.personalwallet.domain.usecase.CardExpiryAlerts
import com.youssefsolh.personalwallet.domain.usecase.CircleAlerts
import com.youssefsolh.personalwallet.domain.usecase.DebtAlerts
import com.youssefsolh.personalwallet.domain.usecase.InterestAlerts
import com.youssefsolh.personalwallet.domain.usecase.LowBalanceAlerts
import com.youssefsolh.personalwallet.presentation.alerts.CardBillNotice
import com.youssefsolh.personalwallet.presentation.alerts.InterestNotice
import com.youssefsolh.personalwallet.presentation.alerts.LowBalanceNotice
import com.youssefsolh.personalwallet.presentation.home.HomeNoticeSource
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

/** The parts of the app that have something to tell. */
@Module
@InstallIn(SingletonComponent::class)
abstract class AlertsModule {

    @Binds
    abstract fun alertStore(impl: AlertMarksStore): AlertStore

    @Binds
    @IntoSet
    abstract fun cardBills(impl: CardBillAlerts): AlertSource

    @Binds
    @IntoSet
    abstract fun bills(impl: BillAlerts): AlertSource

    @Binds
    @IntoSet
    abstract fun debts(impl: DebtAlerts): AlertSource

    @Binds
    @IntoSet
    abstract fun circles(impl: CircleAlerts): AlertSource

    @Binds
    @IntoSet
    abstract fun budgets(impl: BudgetAlerts): AlertSource

    @Binds
    @IntoSet
    abstract fun lowBalances(impl: LowBalanceAlerts): AlertSource

    @Binds
    @IntoSet
    abstract fun interest(impl: InterestAlerts): AlertSource

    @Binds
    @IntoSet
    abstract fun cardExpiry(impl: CardExpiryAlerts): AlertSource

    @Binds
    @IntoSet
    abstract fun backups(impl: BackupAlerts): AlertSource

    @Binds
    @IntoSet
    abstract fun cardBillNotice(impl: CardBillNotice): HomeNoticeSource

    @Binds
    @IntoSet
    abstract fun lowBalanceNotice(impl: LowBalanceNotice): HomeNoticeSource

    @Binds
    @IntoSet
    abstract fun interestNotice(impl: InterestNotice): HomeNoticeSource
}
