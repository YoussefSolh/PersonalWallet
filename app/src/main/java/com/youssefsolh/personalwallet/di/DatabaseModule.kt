package com.youssefsolh.personalwallet.di

import com.youssefsolh.personalwallet.data.local.dao.PersonDebtDao
import com.youssefsolh.personalwallet.data.local.dao.RecurringTransactionDao
import com.youssefsolh.personalwallet.data.local.dao.AttachmentDao
import com.youssefsolh.personalwallet.data.local.dao.BudgetDao
import android.content.Context
import com.youssefsolh.personalwallet.data.local.DatabaseOpener
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.data.local.dao.CategoryDao
import com.youssefsolh.personalwallet.data.local.dao.CurrencyDao
import com.youssefsolh.personalwallet.data.local.dao.DebitCardDao
import com.youssefsolh.personalwallet.data.local.dao.BelongingDao
import com.youssefsolh.personalwallet.data.local.dao.LoanDao
import com.youssefsolh.personalwallet.data.local.dao.SavingsCircleDao
import com.youssefsolh.personalwallet.data.local.dao.OwnerDao
import com.youssefsolh.personalwallet.data.local.dao.TransactionDao
import com.youssefsolh.personalwallet.data.local.dao.WalletDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabaseOpener(@ApplicationContext context: Context): DatabaseOpener = DatabaseOpener.create(context)

    /** The database is not open yet, so this works on the main thread and also when the key can't be read. */
    @Provides
    @Singleton
    fun provideWalletDatabase(opener: DatabaseOpener): WalletDatabase = opener.database

    @Provides
    fun provideWalletDao(database: WalletDatabase): WalletDao = database.walletDao()

    @Provides
    fun provideTransactionDao(database: WalletDatabase): TransactionDao = database.transactionDao()

    @Provides
    fun provideCategoryDao(database: WalletDatabase): CategoryDao = database.categoryDao()

    @Provides
    fun provideCurrencyDao(database: WalletDatabase): CurrencyDao = database.currencyDao()

    @Provides
    fun provideBudgetDao(database: WalletDatabase): BudgetDao = database.budgetDao()

    @Provides
    fun provideRecurringTransactionDao(database: WalletDatabase): RecurringTransactionDao =
        database.recurringTransactionDao()

    @Provides
    fun providePersonDebtDao(database: WalletDatabase): PersonDebtDao = database.personDebtDao()

    @Provides
    fun provideAttachmentDao(database: WalletDatabase): AttachmentDao = database.attachmentDao()

    @Provides
    fun provideDebitCardDao(database: WalletDatabase): DebitCardDao = database.debitCardDao()

    @Provides
    fun provideBelongingDao(database: WalletDatabase): BelongingDao = database.belongingDao()

    @Provides
    fun provideLoanDao(database: WalletDatabase): LoanDao = database.loanDao()

    @Provides
    fun provideSavingsCircleDao(database: WalletDatabase): SavingsCircleDao = database.savingsCircleDao()

    @Provides
    fun provideOwnerDao(database: WalletDatabase): OwnerDao = database.ownerDao()
}
