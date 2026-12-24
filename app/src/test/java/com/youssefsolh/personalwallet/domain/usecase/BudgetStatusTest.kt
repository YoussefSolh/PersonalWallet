package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.BudgetPeriod
import com.youssefsolh.personalwallet.domain.model.BudgetStatus
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.BudgetRepository
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.testutil.FakePeriodSettings
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal
import java.util.Calendar

/** What a budget allows, what was spent of it, and what it takes along from earlier periods. */
class BudgetStatusTest {

    @get:Rule
    val time = FixedTime()

    private val store = InMemoryWalletStore()
    private val budgets = linkedMapOf<String, Budget>()
    private val budgetRepository = object : BudgetRepository {
        override suspend fun getBudgets(): Flow<List<Budget>> = flowOf(budgets.values.toList())
        override suspend fun setBudget(budget: Budget) {
            budgets.values.removeAll { it.categoryId == budget.categoryId }
            budgets[budget.id] = budget
        }
        override suspend fun deleteBudget(id: String) { budgets.remove(id) }
    }
    private val categories: CategoryRepository = mockk()
    private val settings = FakePeriodSettings(firstDay = Calendar.MONDAY)
    private val getStatus = GetBudgetStatusUseCase(
        budgetRepository, categories, store.currencyRepository,
        ReportAmounts(store.transactionRepository, store.walletRepository, store.currencyRepository),
        GetPeriodsUseCase(settings)
    )
    private val save = SaveBudgetUseCase(budgetRepository)

    private fun category(id: String, parent: String? = null) =
        Category(id = id, name = id, icon = "🍎", color = "#000000", type = TransactionType.EXPENSE, parentId = parent)

    @Before
    fun setup() {
        store.addCurrency("USD", "1", isDefault = true)
        store.addCurrency("EUR", "0.5")
        store.addWallet("usd", "0", "USD")
        store.addWallet("eur", "0", "EUR")
        coEvery { categories.getAllCategoriesIncludingDeleted() } returns flowOf(listOf(category("food"), category("fuel")))
    }

    private var count = 0

    private fun spend(amount: String, at: String, category: String = "food", wallet: String = "usd") {
        val id = "t${count++}"
        store.transactions[id] = Transaction(
            id = id, amount = BigDecimal(amount), type = TransactionType.EXPENSE, description = "", categoryId = category,
            fromWalletId = wallet, toWalletId = null, timestamp = time.at(at)
        )
    }

    private fun budget(
        amount: String,
        category: String = "food",
        currency: String = "USD",
        period: BudgetPeriod = BudgetPeriod.MONTH,
        countedFrom: String? = null,
        carriesOver: Boolean = false,
        since: String = "2026-01-10T12:00"
    ) {
        budgets[category] = Budget(
            id = category, categoryId = category, amount = BigDecimal(amount), currency = currency,
            createdAt = time.at(since), updatedAt = time.at(since), period = period,
            startDate = countedFrom?.let { time.at(it) }, carriesOver = carriesOver
        )
    }

    private suspend fun status(now: String, category: String = "food"): BudgetStatus =
        getStatus(time.at(now)).getOrThrow().budgets.single { it.budget.categoryId == category }

    @Test
    fun `it shows what is left, for how many days, and how much that is a day`() = runTest {
        budget("400")
        spend("312.75", "2026-03-10T12:00")

        with(status("2026-03-15T10:30")) {
            assertThat(spent).isEqualTo(BigDecimal("312.75"))
            assertThat(remaining).isEqualTo(BigDecimal("87.25"))
            assertThat(daysLeft).isEqualTo(17)
            // 87.25 / 17 = 5.1323..., rounded down so that it lasts
            assertThat(perDay).isEqualTo(BigDecimal("5.13"))
        }
        with(status("2026-03-31T23:00")) {
            assertThat(daysLeft).isEqualTo(1)
            assertThat(perDay).isEqualTo(BigDecimal("87.25"))
        }
    }

    @Test
    fun `with nothing left there is no amount for a day`() = runTest {
        budget("100")
        spend("100", "2026-03-10T12:00")
        with(status("2026-03-15T10:30")) {
            assertThat(isOver).isFalse()
            assertThat(isCloseToLimit).isTrue()
            assertThat(perDay).isNull()
        }
        spend("0.01", "2026-03-10T12:00")
        with(status("2026-03-15T10:30")) {
            assertThat(isOver).isTrue()
            assertThat(perDay).isNull()
        }
    }

    @Test
    fun `the month starts on the user's day, and changing it only cuts the same spending differently`() = runTest {
        budget("100")
        spend("10", "2026-02-24T12:00")
        spend("20", "2026-02-25T00:00")
        spend("40", "2026-03-24T23:59")
        spend("80", "2026-03-25T00:00")

        settings.setMonthStartDay(25)
        with(status("2026-03-15T10:30")) {
            assertThat(spent).isEqualTo(BigDecimal("60.00"))
            assertThat(start).isEqualTo(time.at("2026-02-25"))
            assertThat(end).isEqualTo(time.at("2026-03-25") - 1)
            assertThat(daysLeft).isEqualTo(10)
        }
        assertThat(status("2026-03-25T00:00").spent).isEqualTo(BigDecimal("80.00"))

        settings.setMonthStartDay(1)
        assertThat(status("2026-03-15T10:30").spent).isEqualTo(BigDecimal("120.00"))
    }

    @Test
    fun `pay day on the 31st`() = runTest {
        settings.setMonthStartDay(31)
        budget("100")
        spend("1", "2026-02-27T12:00")
        spend("2", "2026-02-28T12:00")
        spend("4", "2026-03-30T12:00")
        spend("8", "2026-03-31T12:00")
        assertThat(status("2026-02-27T12:00").spent).isEqualTo(BigDecimal("1.00"))
        assertThat(status("2026-03-01T12:00").spent).isEqualTo(BigDecimal("6.00"))
        assertThat(status("2026-03-31T12:00").spent).isEqualTo(BigDecimal("8.00"))
    }

    @Test
    fun `a week starts where the region has it, and two weeks on the chosen day`() = runTest {
        budget("70", period = BudgetPeriod.WEEK)
        budget("140", category = "fuel", period = BudgetPeriod.TWO_WEEKS, countedFrom = "2026-03-20")
        // Sunday and Monday
        spend("5", "2026-03-15T20:00")
        spend("7", "2026-03-16T08:00")
        spend("11", "2026-03-05T12:00", category = "fuel")
        spend("13", "2026-03-06T00:00", category = "fuel")
        spend("17", "2026-03-19T23:59", category = "fuel")
        spend("19", "2026-03-20T00:00", category = "fuel")

        with(status("2026-03-17T12:00")) {
            assertThat(spent).isEqualTo(BigDecimal("7.00"))
            assertThat(daysLeft).isEqualTo(6)
        }
        // The chosen pay day is still to come
        with(status("2026-03-17T12:00", "fuel")) {
            assertThat(start).isEqualTo(time.at("2026-03-06"))
            assertThat(spent).isEqualTo(BigDecimal("30.00"))
            assertThat(daysLeft).isEqualTo(3)
        }
        assertThat(status("2026-03-20T12:00", "fuel").spent).isEqualTo(BigDecimal("19.00"))
    }

    @Test
    fun `a main category includes its subcategories, a subcategory only itself`() = runTest {
        coEvery { categories.getAllCategoriesIncludingDeleted() } returns flowOf(
            listOf(category("food"), category("fruit", "food"), category("bread", "food").copy(isDeleted = true), category("fuel"))
        )
        budget("100")
        budget("30", category = "fruit")
        spend("1", "2026-03-10T12:00", category = "food")
        spend("2", "2026-03-10T12:00", category = "fruit")
        spend("4", "2026-03-10T12:00", category = "bread")
        spend("8", "2026-03-10T12:00", category = "fuel")

        assertThat(status("2026-03-15T10:30").spent).isEqualTo(BigDecimal("7.00"))
        assertThat(status("2026-03-15T10:30", "fruit").spent).isEqualTo(BigDecimal("2.00"))
    }

    @Test
    fun `a budget for everything counts all spending, but not what only changed a balance`() = runTest {
        budget("100", category = Budget.ALL_SPENDING)
        spend("1", "2026-03-10T12:00", category = "food")
        spend("2", "2026-03-10T12:00", category = "no longer there")
        spend("4", "2026-03-10T12:00", category = SystemCategories.DEBT_LENT)
        spend("8", "2026-03-10T12:00", category = SystemCategories.ADJUSTMENT_EXPENSE)
        store.transactions["pay"] = Transaction(
            id = "pay", amount = BigDecimal("16"), type = TransactionType.INCOME, description = "", categoryId = "pay",
            fromWalletId = null, toWalletId = "usd", timestamp = time.at("2026-03-10T12:00")
        )
        store.transactions["move"] = Transaction(
            id = "move", amount = BigDecimal("32"), type = TransactionType.TRANSFER, description = "",
            categoryId = SystemCategories.TRANSFER, fromWalletId = "usd", toWalletId = "eur", timestamp = time.at("2026-03-10T12:00")
        )

        with(status("2026-03-15T10:30", Budget.ALL_SPENDING)) {
            assertThat(spent).isEqualTo(BigDecimal("3.00"))
            assertThat(budget.isForAllSpending).isTrue()
            assertThat(category).isNull()
        }
    }

    @Test
    fun `what is left moves on from month to month`() = runTest {
        budget("100", carriesOver = true, since = "2026-01-20T12:00")
        // Also what was spent before the budget was set, in the same month
        spend("70", "2026-01-05T12:00")
        spend("50", "2026-02-10T12:00")
        spend("10", "2026-03-10T12:00")

        assertThat(status("2026-01-25T12:00").limit).isEqualTo(BigDecimal("100"))
        assertThat(status("2026-02-25T12:00").limit).isEqualTo(BigDecimal("130.00"))
        with(status("2026-03-15T12:00")) {
            assertThat(carriedOver).isEqualTo(BigDecimal("80.00"))
            assertThat(limit).isEqualTo(BigDecimal("180.00"))
            assertThat(remaining).isEqualTo(BigDecimal("170.00"))
        }
        // Three months without spending
        assertThat(status("2026-07-01T00:00").carriedOver).isEqualTo(BigDecimal("470.00"))
    }

    @Test
    fun `each budget takes along what was left in its own categories`() = runTest {
        coEvery { categories.getAllCategoriesIncludingDeleted() } returns flowOf(
            listOf(category("food"), category("fruit", "food"), category("fuel"), category("pets"))
        )
        budget("100", carriesOver = true)
        budget("50", category = "fuel", period = BudgetPeriod.WEEK, carriesOver = true, since = "2026-03-02T12:00")
        budget("20", category = "pets")
        spend("10", "2026-01-15T12:00", category = "food")
        spend("20", "2026-02-15T12:00", category = "fruit")
        spend("40", "2026-02-20T12:00", category = "fuel")
        spend("5", "2026-03-04T12:00", category = "fuel")
        spend("7", "2026-02-10T12:00", category = "pets")

        // Two months of food, a week of fuel, and the budget for pets forgets
        assertThat(status("2026-03-10T12:00").carriedOver).isEqualTo(BigDecimal("170.00"))
        assertThat(status("2026-03-10T12:00", "fuel").carriedOver).isEqualTo(BigDecimal("45.00"))
        assertThat(status("2026-03-10T12:00", "pets").limit).isEqualTo(BigDecimal("20"))

        // For all spending it is everything, whatever else is there
        budget("1000", category = Budget.ALL_SPENDING, carriesOver = true)
        assertThat(status("2026-03-10T12:00", Budget.ALL_SPENDING).carriedOver).isEqualTo(BigDecimal("1923.00"))
    }

    @Test
    fun `what was spent too much is taken from the next period, more than it has if need be`() = runTest {
        budget("100", carriesOver = true)
        spend("340", "2026-01-15T12:00")

        with(status("2026-02-01T00:00")) {
            assertThat(limit).isEqualTo(BigDecimal("-140.00"))
            assertThat(isOver).isTrue()
            assertThat(perDay).isNull()
        }
        assertThat(status("2026-03-01T00:00").limit).isEqualTo(BigDecimal("-40.00"))
        assertThat(status("2026-04-01T00:00").limit).isEqualTo(BigDecimal("60.00"))
    }

    @Test
    fun `without carrying over every period starts anew`() = runTest {
        budget("100")
        spend("340", "2026-01-15T12:00")
        with(status("2026-02-01T00:00")) {
            assertThat(limit).isEqualTo(BigDecimal("100"))
            assertThat(carriedOver).isEqualTo(BigDecimal.ZERO)
        }
    }

    @Test
    fun `carrying over follows the user's month, weeks and two weeks`() = runTest {
        settings.setMonthStartDay(31)
        budget("100", carriesOver = true, since = "2026-01-31T12:00")
        spend("30", "2026-02-27T12:00")
        spend("50", "2026-02-28T12:00")
        assertThat(status("2026-02-28T12:00").carriedOver).isEqualTo(BigDecimal("70.00"))
        assertThat(status("2026-03-31T12:00").carriedOver).isEqualTo(BigDecimal("120.00"))

        budget("10", category = "fuel", period = BudgetPeriod.WEEK, carriesOver = true, since = "2026-03-04T12:00")
        spend("4", "2026-03-08T23:00", category = "fuel")
        spend("4", "2026-03-09T00:00", category = "fuel")
        assertThat(status("2026-03-09T12:00", "fuel").carriedOver).isEqualTo(BigDecimal("6.00"))
        assertThat(status("2026-03-23T12:00", "fuel").carriedOver).isEqualTo(BigDecimal("22.00"))

        budget(
            "20", category = "fuel", period = BudgetPeriod.TWO_WEEKS, countedFrom = "2026-04-03", carriesOver = true,
            since = "2026-03-10T12:00"
        )
        // Set in the two weeks from 6 March, before the chosen day
        assertThat(status("2026-03-19T12:00", "fuel").carriedOver).isEqualTo(BigDecimal.ZERO)
        assertThat(status("2026-04-03T12:00", "fuel").carriedOver).isEqualTo(BigDecimal("32.00"))
    }

    @Test
    fun `carrying over survives the change of the clocks`() = runTest {
        time.moveTo("Asia/Beirut")
        budget("10", period = BudgetPeriod.WEEK, carriesOver = true, since = "2026-03-20T12:00")
        // Midnight of Sunday 29 March does not exist there
        spend("3", "2026-03-29T01:00")
        spend("5", "2026-03-30T00:00")
        assertThat(status("2026-03-30T12:00").carriedOver).isEqualTo(BigDecimal("17.00"))
        assertThat(status("2026-04-06T00:00").carriedOver).isEqualTo(BigDecimal("22.00"))
    }

    @Test
    fun `a limit in another currency is compared in the default one, also what it carries over`() = runTest {
        // 50 EUR are 100 USD
        budget("50", currency = "EUR", carriesOver = true, since = "2026-02-02T12:00")
        spend("20", "2026-02-10T12:00", wallet = "eur")
        spend("30", "2026-03-10T12:00")
        with(status("2026-03-15T12:00")) {
            assertThat(carriedOver).isEqualTo(BigDecimal("60.00"))
            assertThat(limit).isEqualTo(BigDecimal("160.00"))
            assertThat(spent).isEqualTo(BigDecimal("30.00"))
            assertThat(budget.amount).isEqualTo(BigDecimal("50"))
        }
    }

    @Test
    fun `a limit in a currency without a rate is left out, and the currency is named`() = runTest {
        store.addCurrency("LBP", "0", decimals = 0)
        budget("5000000", currency = "LBP")
        budget("100", category = "fuel")

        val shown = getStatus(time.at("2026-03-15T10:30")).getOrThrow()

        assertThat(shown.budgets.map { it.budget.id }).containsExactly("fuel")
        assertThat(shown.withoutRate).containsExactly("LBP")
    }

    @Test
    fun `changing the amount starts the counting anew, saving without a change does not`() = runTest {
        budget("100", carriesOver = true, since = "2026-01-20T12:00")
        val stored = budgets.getValue("food")

        save(stored.copy(amount = BigDecimal("100.00"), updatedAt = 0), now = time.at("2026-03-10T12:00")).getOrThrow()
        assertThat(status("2026-03-15T12:00").carriedOver).isEqualTo(BigDecimal("200.00"))

        save(stored.copy(amount = BigDecimal("150")), now = time.at("2026-03-10T12:00")).getOrThrow()
        assertThat(status("2026-03-15T12:00").carriedOver).isEqualTo(BigDecimal.ZERO)
        // March counts as a whole with the new amount
        assertThat(status("2026-04-15T12:00").carriedOver).isEqualTo(BigDecimal("150.00"))
        assertThat(budgets.getValue("food").createdAt).isEqualTo(stored.createdAt)
    }

    @Test
    fun `switching carrying over on counts from now on`() = runTest {
        budget("100", since = "2026-01-20T12:00")
        save(budgets.getValue("food").copy(carriesOver = true), now = time.at("2026-03-10T12:00")).getOrThrow()
        assertThat(status("2026-03-15T12:00").carriedOver).isEqualTo(BigDecimal.ZERO)
    }

    @Test
    fun `the chosen day is only kept for two weeks`() = runTest {
        val budget = Budget(id = "b", categoryId = "food", amount = BigDecimal.TEN, currency = "USD", startDate = 5L)
        save(budget, now = 7L).getOrThrow()
        assertThat(budgets.getValue("b").startDate).isNull()
        assertThat(listOf(budgets.getValue("b").createdAt, budgets.getValue("b").updatedAt)).containsExactly(7L, 7L)
        save(budget.copy(period = BudgetPeriod.TWO_WEEKS), now = 8L).getOrThrow()
        assertThat(budgets.getValue("b").startDate).isEqualTo(5L)
    }

    @Test
    fun `a time that can not be true does not count for ever`() = runTest {
        budget("1", carriesOver = true, period = BudgetPeriod.WEEK)
        budgets["food"] = budgets.getValue("food").copy(updatedAt = Long.MIN_VALUE)
        assertThat(status("2026-03-15T12:00").carriedOver.toInt()).isLessThan(1_500)
        budgets["food"] = budgets.getValue("food").copy(updatedAt = Long.MAX_VALUE)
        assertThat(status("2026-03-15T12:00").carriedOver).isEqualTo(BigDecimal.ZERO)
    }

    @Test
    fun `only budgets close to their limit are worth a word, the most used first`() = runTest {
        budget("100")
        budget("50", category = "fuel")
        budget("1000", category = Budget.ALL_SPENDING)
        spend("80", "2026-03-10T12:00")
        spend("60", "2026-03-10T12:00", category = "fuel")

        val tight = GetTightBudgetsUseCase(getStatus)(time.at("2026-03-15T12:00")).getOrThrow()

        assertThat(tight.budgets.map { it.budget.categoryId }).containsExactly("fuel", "food").inOrder()
        assertThat(tight.unit.symbol).isEqualTo("USD")
    }

    @Test
    fun `without budgets there is nothing to show`() = runTest {
        assertThat(getStatus(time.at("2026-03-15T12:00")).getOrThrow().budgets).isEmpty()
    }
}
