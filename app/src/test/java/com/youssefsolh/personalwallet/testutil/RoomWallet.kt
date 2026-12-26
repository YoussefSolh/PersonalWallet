package com.youssefsolh.personalwallet.testutil

import com.youssefsolh.personalwallet.data.repository.PersonDebtRepositoryImpl
import com.youssefsolh.personalwallet.domain.usecase.PersonDebtUseCase
import com.youssefsolh.personalwallet.domain.usecase.SharedExpenseUseCase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.RoomTransactionRunner
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.data.repository.CategoryRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.CurrencyRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.DebitCardRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.RecurringTransactionRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.TransactionRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.WalletRepositoryImpl
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.CheckBalancesUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.InstalmentsUseCase
import com.youssefsolh.personalwallet.domain.usecase.ListTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.ObserveCardUseCase
import com.youssefsolh.personalwallet.domain.usecase.SumTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.UndoDeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.UndoSavedEntryUseCase
import com.youssefsolh.personalwallet.domain.usecase.UpdateTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.WalletBalanceUpdater
import io.mockk.coEvery
import io.mockk.mockk
import java.math.BigDecimal

/**
 * The app's rules on a real database in memory, whose lists follow every change. For tests that
 * have to be sure of the balances: [assertBalances] also checks them against the history.
 */
class RoomWallet(photos: AttachmentRepository = photosOf()) : AutoCloseable {

    val database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), WalletDatabase::class.java)
        .allowMainThreadQueries().build()
    val owner: DataOwner = mockk { coEvery { id() } returns OWNER }
    val runner = RoomTransactionRunner(database, owner)

    val wallets = WalletRepositoryImpl(database.walletDao(), database.currencyDao(), owner)
    val transactions = TransactionRepositoryImpl(database.transactionDao(), owner)
    val currencies = CurrencyRepositoryImpl(database.currencyDao(), runner)
    val categories = CategoryRepositoryImpl(database.categoryDao(), owner)
    val recurring = RecurringTransactionRepositoryImpl(database.recurringTransactionDao(), owner)

    val debitCards = DebitCardRepositoryImpl(database.debitCardDao(), owner)
    val debts = PersonDebtRepositoryImpl(database.personDebtDao(), owner, runner)

    val balances = WalletBalanceUpdater(wallets, currencies)
    val add = AddTransactionUseCase(transactions, balances, runner, debitCards)
    val update = UpdateTransactionUseCase(transactions, balances, runner)
    val delete = DeleteTransactionUseCase(transactions, balances, runner)
    val undoDelete = UndoDeleteTransactionUseCase(transactions, balances, runner)
    val shared = SharedExpenseUseCase(debts, transactions, currencies, categories, balances, add, update, delete, undoDelete, runner)
    val people = PersonDebtUseCase(debts, transactions, wallets, add, delete, undoDelete, runner)
    val undoSaved = UndoSavedEntryUseCase(transactions, delete, balances, runner)
    val instalments = InstalmentsUseCase(recurring, transactions, add, delete, runner)
    val cards = ObserveCardUseCase(wallets, transactions, recurring, categories)
    val list = ListTransactionsUseCase(transactions, categories, wallets, currencies, photos, debts)
    val sum = SumTransactionsUseCase(transactions, wallets, currencies)

    /** Dollars, euros at 0.90 and the app's own categories, with a wallet called "cash" and one called "bank". */
    suspend fun setUp() {
        currencies.insertCurrency(Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true))
        currencies.insertCurrency(Currency(code = "EUR", name = "Euro", symbol = "€", exchangeRateToDefault = BigDecimal("0.9")))
        (DefaultCategories.getDefaultCategories() + SystemCategories.all()).forEach { addCategory(it) }
        addWallet("cash", "100.00")
        addWallet("bank", "1000.00")
    }

    suspend fun addCategory(category: Category) = categories.insertCategory(category)

    suspend fun addWallet(id: String, balance: String, currency: String = "USD") =
        wallets.insertWallet(
            Wallet(id = id, name = id, balance = BigDecimal(balance), openingBalance = BigDecimal(balance), currency = currency)
        )

    suspend fun balanceOf(walletId: String): String = wallets.getWalletById(walletId)!!.balance.toPlainString()

    suspend fun assertBalances(vararg expected: Pair<String, String>) {
        assertThat(expected.associate { (id, _) -> id to balanceOf(id) }).isEqualTo(expected.toMap())
        assertThat(CheckBalancesUseCase(wallets, transactions, runner)().getOrThrow()).isEmpty()
    }

    suspend fun stored(id: String): Transaction = transactions.getTransactionById(id)!!

    override fun close() = database.close()

    companion object {
        const val OWNER = "alex"

        /** What is not said does not matter to the test. */
        fun expense(id: String, amount: String, from: String = "cash", time: Long = 1_000L) = Transaction(
            id = id, amount = BigDecimal(amount), type = TransactionType.EXPENSE, description = id,
            categoryId = "expense_food", fromWalletId = from, toWalletId = null, timestamp = time
        )

        fun income(id: String, amount: String, to: String = "cash", time: Long = 1_000L) = Transaction(
            id = id, amount = BigDecimal(amount), type = TransactionType.INCOME, description = id,
            categoryId = "income_salary", fromWalletId = null, toWalletId = to, timestamp = time
        )

        fun transfer(id: String, amount: String, from: String = "bank", to: String = "cash", time: Long = 1_000L) = Transaction(
            id = id, amount = BigDecimal(amount), type = TransactionType.TRANSFER, description = "",
            categoryId = SystemCategories.TRANSFER, fromWalletId = from, toWalletId = to, timestamp = time
        )
    }
}
