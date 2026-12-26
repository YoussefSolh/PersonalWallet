package com.youssefsolh.personalwallet.di

import com.youssefsolh.personalwallet.data.local.DailyWorkSettings
import com.youssefsolh.personalwallet.data.local.DeletionNoteFile
import com.youssefsolh.personalwallet.data.local.DeviceDataCleanerImpl
import com.youssefsolh.personalwallet.data.local.RoomDataMaintenance
import com.youssefsolh.personalwallet.data.local.RoomTransactionRunner
import com.youssefsolh.personalwallet.data.remote.rates.OpenExchangeRateSource
import com.youssefsolh.personalwallet.data.repository.BudgetRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.CategoryRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.CurrencyRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.CircleRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.LoanRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.BelongingRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.DebitCardRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.PersonDebtRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.RecurringTransactionRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.TransactionRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.WalletRepositoryImpl
import com.youssefsolh.personalwallet.domain.repository.BudgetRepository
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.DailyWorkStore
import com.youssefsolh.personalwallet.domain.repository.DataMaintenance
import com.youssefsolh.personalwallet.domain.repository.DeletionNote
import com.youssefsolh.personalwallet.domain.repository.DeviceDataCleaner
import com.youssefsolh.personalwallet.domain.repository.ExchangeRateSource
import com.youssefsolh.personalwallet.domain.repository.CircleRepository
import com.youssefsolh.personalwallet.domain.repository.LoanRepository
import com.youssefsolh.personalwallet.domain.repository.BelongingRepository
import com.youssefsolh.personalwallet.domain.repository.DebitCardRepository
import com.youssefsolh.personalwallet.domain.repository.PersonDebtRepository
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindWalletRepository(
        walletRepositoryImpl: WalletRepositoryImpl
    ): WalletRepository

    @Binds
    @Singleton
    abstract fun bindTransactionRepository(
        transactionRepositoryImpl: TransactionRepositoryImpl
    ): TransactionRepository

    @Binds
    @Singleton
    abstract fun bindCategoryRepository(
        categoryRepositoryImpl: CategoryRepositoryImpl
    ): CategoryRepository

    @Binds
    @Singleton
    abstract fun bindCurrencyRepository(
        currencyRepositoryImpl: CurrencyRepositoryImpl
    ): CurrencyRepository

    @Binds
    @Singleton
    abstract fun bindTransactionRunner(
        roomTransactionRunner: RoomTransactionRunner
    ): TransactionRunner

    @Binds
    @Singleton
    abstract fun bindUserDataRepository(
        impl: com.youssefsolh.personalwallet.data.repository.UserDataRepositoryImpl
    ): com.youssefsolh.personalwallet.domain.repository.UserDataRepository

    @Binds
    @Singleton
    abstract fun bindBudgetRepository(impl: BudgetRepositoryImpl): BudgetRepository

    @Binds
    @Singleton
    abstract fun bindRecurringTransactionRepository(
        impl: RecurringTransactionRepositoryImpl
    ): RecurringTransactionRepository

    @Binds
    @Singleton
    abstract fun bindExchangeRateSource(impl: OpenExchangeRateSource): ExchangeRateSource

    @Binds
    @Singleton
    abstract fun bindPersonDebtRepository(impl: PersonDebtRepositoryImpl): PersonDebtRepository

    @Binds
    @Singleton
    abstract fun bindDebitCardRepository(impl: DebitCardRepositoryImpl): DebitCardRepository

    @Binds
    @Singleton
    abstract fun bindCircleRepository(impl: CircleRepositoryImpl): CircleRepository

    @Binds
    @Singleton
    abstract fun bindLoanRepository(impl: LoanRepositoryImpl): LoanRepository

    @Binds
    @Singleton
    abstract fun bindBelongingRepository(impl: BelongingRepositoryImpl): BelongingRepository

    @Binds
    @Singleton
    abstract fun bindDataMaintenance(impl: RoomDataMaintenance): DataMaintenance

    @Binds
    @Singleton
    abstract fun bindDeviceDataCleaner(impl: DeviceDataCleanerImpl): DeviceDataCleaner

    @Binds
    @Singleton
    abstract fun bindDailyWorkStore(impl: DailyWorkSettings): DailyWorkStore

    @Binds
    @Singleton
    abstract fun bindDeletionNote(impl: DeletionNoteFile): DeletionNote
}
