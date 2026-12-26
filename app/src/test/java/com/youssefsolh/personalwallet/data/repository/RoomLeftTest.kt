package com.youssefsolh.personalwallet.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.RoomTransactionRunner
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.domain.left.ObserveLeftUseCase
import com.youssefsolh.personalwallet.domain.left.PayDay
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.AnswerBillUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetBudgetStatusUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetPeriodsUseCase
import com.youssefsolh.personalwallet.domain.usecase.ReportAmounts
import com.youssefsolh.personalwallet.domain.usecase.UpdateTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.WalletBalanceUpdater
import com.youssefsolh.personalwallet.testutil.FakeDebitCards
import com.youssefsolh.personalwallet.testutil.FakePayDaySettings
import com.youssefsolh.personalwallet.testutil.FakePeriodSettings
import com.youssefsolh.personalwallet.testutil.FixedTime
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal

/** What is left until pay day follows every change of a real database, without being asked again. */
@RunWith(RobolectricTestRunner::class)
class RoomLeftTest {

    @get:Rule
    val time = FixedTime()

    private val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext(),
        WalletDatabase::class.java
    ).allowMainThreadQueries().build()

    private val owner: DataOwner = mockk { coEvery { id() } returns "alex" }
    private val runner = RoomTransactionRunner(database, owner)
    private val wallets = WalletRepositoryImpl(database.walletDao(), database.currencyDao(), owner)
    private val transactions = TransactionRepositoryImpl(database.transactionDao(), owner)
    private val currencies = CurrencyRepositoryImpl(database.currencyDao(), runner)
    private val categories = CategoryRepositoryImpl(database.categoryDao(), owner)
    private val budgets = BudgetRepositoryImpl(database.budgetDao(), owner, runner)
    private val recurring = RecurringTransactionRepositoryImpl(database.recurringTransactionDao(), owner)
    private val debts = PersonDebtRepositoryImpl(database.personDebtDao(), owner, runner)
    private val periodSettings = FakePeriodSettings(startDay = 25)
    private val payDaySettings = FakePayDaySettings()
    private val getPeriods = GetPeriodsUseCase(periodSettings)
    private val observe = ObserveLeftUseCase(
        wallets, currencies, categories, recurring, debts, budgets, transactions,
        GetBudgetStatusUseCase(budgets, categories, currencies, ReportAmounts(transactions, wallets, currencies), getPeriods),
        getPeriods, periodSettings, payDaySettings
    )
    private val updater = WalletBalanceUpdater(wallets, currencies)
    private val add = AddTransactionUseCase(transactions, updater, runner, FakeDebitCards())

    private val now = time.at("2026-03-15T10:30")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Somebody looks at the number all the time. */
    private val shown = observe { now }.map { it.left?.amount }.stateIn(scope, SharingStarted.Eagerly, null)

    @Before
    fun setup() = runBlocking {
        currencies.insertCurrency(Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true))
        wallets.insertWallet(Wallet(id = "w", name = "Pocket", balance = BigDecimal("1000"), openingBalance = BigDecimal("1000")))
        for (id in listOf("food", "fuel")) {
            categories.insertCategory(Category(id, id, icon = "🍎", color = "#000000", type = TransactionType.EXPENSE))
        }
        assertShown("1000")
    }

    @After
    fun close() {
        scope.cancel()
        database.close()
    }

    private suspend fun assertShown(expected: String) {
        val amount = BigDecimal(expected)
        val found = withTimeoutOrNull(10_000) { shown.first { it != null && it.compareTo(amount) == 0 } }
        assertWithMessage("It still shows ${shown.value} instead of $expected").that(found).isNotNull()
    }

    private val lunch = Transaction(
        id = "lunch", amount = BigDecimal("30"), type = TransactionType.EXPENSE, description = "", categoryId = "food",
        fromWalletId = "w", toWalletId = null, timestamp = now
    )

    @Test
    fun `an entry, a budget, a bill, a debt and a balance change it at once`() = runBlocking {
        budgets.setBudget(Budget(id = "b", categoryId = "food", amount = BigDecimal("200"), currency = "USD"))
        assertShown("800")

        // Lunch is what the budget is for
        add(lunch).getOrThrow()
        add(lunch.copy(id = "petrol", amount = BigDecimal("50"), categoryId = "fuel")).getOrThrow()
        assertShown("750")
        // Only the category is another one: no balance and no budget has been touched
        val stored = transactions.getTransactionById("petrol")!!
        transactions.updateTransaction(stored.copy(categoryId = "food"))
        assertShown("800")
        UpdateTransactionUseCase(transactions, updater, runner)(stored, stored.copy(amount = BigDecimal("250"))).getOrThrow()
        assertShown("550")

        recurring.insert(
            RecurringTransaction(
                id = "r", amount = BigDecimal("100"), type = TransactionType.EXPENSE, description = "Power", categoryId = "fuel",
                fromWalletId = "w", toWalletId = null, frequency = RecurrenceFrequency.MONTHLY, startDate = now, asksFirst = true
            )
        )
        assertShown("450")
        // It turned out to be less than usual
        AnswerBillUseCase(recurring, wallets, add, runner).add("r", 0, now, amount = BigDecimal("80")).getOrThrow()
        assertShown("470")

        debts.insertDebt(
            PersonDebt(
                id = "d", person = "Maya", direction = DebtDirection.BORROWED, amount = BigDecimal("20"), currency = "USD",
                date = now, dueDate = time.at("2026-03-20")
            )
        )
        assertShown("450")

        // What a corrected balance books: 2000 instead of 640
        val correction = lunch.copy(
            id = "correction", amount = BigDecimal("1360"), type = TransactionType.INCOME,
            categoryId = SystemCategories.ADJUSTMENT_INCOME, fromWalletId = null, toWalletId = "w"
        )
        add(correction).getOrThrow()
        assertShown("1810")
        budgets.deleteBudget("b")
        assertShown("1980")
    }

    @Test
    fun `so do the pay day and the day the month starts on`() = runBlocking {
        budgets.setBudget(Budget(id = "b", categoryId = "food", amount = BigDecimal("310"), currency = "USD"))
        assertShown("690")
        // Of the ten days that are left of the budget, five are before the 20th
        payDaySettings.setPayDay(PayDay.DayOfMonth(20))
        assertShown("845")
        // Now it has just begun, and five of its 31 days are before the 20th
        periodSettings.setMonthStartDay(15)
        assertShown("950")
        assertThat(observe { now }.first().payDay).isEqualTo(PayDay.DayOfMonth(20))
    }
}
