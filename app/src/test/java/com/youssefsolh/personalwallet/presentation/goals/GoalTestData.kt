package com.youssefsolh.personalwallet.presentation.goals

import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.usecase.AddCurrencyUseCase
import com.youssefsolh.personalwallet.domain.usecase.AddDueTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.CheckBalancesUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteWalletUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetPeriodsUseCase
import com.youssefsolh.personalwallet.domain.usecase.ListTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.ObserveGoalsUseCase
import com.youssefsolh.personalwallet.domain.usecase.SaveRecurringTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.SavingsGoalUseCase
import com.youssefsolh.personalwallet.domain.usecase.WalletBalanceUpdater
import com.youssefsolh.personalwallet.testutil.FakeDailyWork
import com.youssefsolh.personalwallet.testutil.FakePeriodSettings
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import com.youssefsolh.personalwallet.testutil.photosOf
import io.mockk.coEvery
import io.mockk.mockk
import java.math.BigDecimal
import kotlinx.coroutines.flow.flowOf

/** The view models of the goals on the real rules, with the data in memory. */
class GoalTestData {
    val store = InMemoryWalletStore().apply {
        addCurrency("USD", "1", isDefault = true)
        addCurrency("EUR", "0.5")
        // Nobody has set a rate for this one
        addCurrency("XXX", "0")
        addCurrency("JPY", "100", decimals = 0)
        addCurrency("KWD", "0.25", decimals = 3)
    }
    private val updater = WalletBalanceUpdater(store.walletRepository, store.currencyRepository)
    private val add = AddTransactionUseCase(store.transactionRepository, updater, store.runner, store.debitCards)
    private val deleteWallet = DeleteWalletUseCase(store.walletRepository, store.transactionRepository, store.debitCards, store.runner, store.personDebtRepository)
    val goals = SavingsGoalUseCase(
        store.walletRepository, store.transactionRepository, store.recurringRepository, add, deleteWallet, updater, store.runner
    )
    val periodSettings = FakePeriodSettings()
    val getPeriods = GetPeriodsUseCase(periodSettings)
    val observe = ObserveGoalsUseCase(store.walletRepository, store.transactionRepository, store.currencyRepository, getPeriods)
    private val categories: CategoryRepository = mockk {
        coEvery { getAllCategoriesIncludingDeleted() } returns flowOf(SystemCategories.all())
    }
    val list = ListTransactionsUseCase(
        store.transactionRepository, categories, store.walletRepository, store.currencyRepository, photosOf(), store.personDebtRepository
    )
    val saveRecurring = SaveRecurringTransactionUseCase(store.recurringRepository, store.runner, updater)
    val addDue = AddDueTransactionsUseCase(store.recurringRepository, store.walletRepository, add, store.runner, FakeDailyWork())
    val addCurrency = AddCurrencyUseCase(store.currencyRepository, store.runner)
    val check = CheckBalancesUseCase(store.walletRepository, store.transactionRepository, store.runner)

    fun everyday(id: String, balance: String, currency: String = "USD") {
        store.wallets[id] = Wallet(
            id = id, name = id, balance = BigDecimal(balance), openingBalance = BigDecimal(balance),
            currency = currency, currencySymbol = currency, currencyDecimals = store.currencies.getValue(currency).decimals
        )
    }

    fun goal(id: String, saved: String = "0", target: String = "1200", date: Long? = null, currency: String = "USD", created: Long = 0L) {
        store.wallets[id] = Wallet(
            id = id, name = "🏖️ $id", balance = BigDecimal(saved), openingBalance = BigDecimal(saved), currency = currency,
            currencySymbol = currency, currencyDecimals = store.currencies.getValue(currency).decimals,
            kind = WalletKind.SAVINGS, goalAmount = BigDecimal(target), goalDate = date, createdAt = created
        )
    }

    /** One that is over: it does not change the balances. */
    fun pastTransfer(id: String, from: String, to: String, amount: String) {
        store.transactions[id] = Transaction(
            id = id, amount = BigDecimal(amount), type = TransactionType.TRANSFER, description = "", categoryId = SystemCategories.TRANSFER,
            fromWalletId = from, toWalletId = to, timestamp = 1L, destinationAmount = BigDecimal(amount)
        )
    }

    fun balance(id: String): BigDecimal = store.balanceOf(id).stripTrailingZeros()

    companion object {
        const val DAY = 24L * 60 * 60 * 1000
    }
}
