package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.PeriodTotals
import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.BudgetRepository
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.testutil.FakePeriodSettings
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal
import java.util.TimeZone

/** Budgets, and comparing a report with the period before: both add up spending per period. */
class BudgetAndComparisonUseCaseTest {

    private val store = InMemoryWalletStore()
    private val amounts = ReportAmounts(store.transactionRepository, store.walletRepository, store.currencyRepository)
    private val budgetRepository: BudgetRepository = mockk()
    private val categoryRepository: CategoryRepository = mockk()
    private val getStatus = GetBudgetStatusUseCase(
        budgetRepository, categoryRepository, store.currencyRepository, amounts, GetPeriodsUseCase(FakePeriodSettings())
    )
    private val compare = GetReportComparisonUseCase(amounts, GetPeriodsUseCase(FakePeriodSettings()))

    private val day = 24L * 60 * 60 * 1000
    private val march1 = 1_772_323_200_000L // 2026-03-01 00:00 UTC
    private val march15 = march1 + 14 * day
    private val february1 = march1 - 28 * day
    private val previousZone = TimeZone.getDefault()

    @Before
    fun setup() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        store.addCurrency("USD", "1", isDefault = true)
        store.addCurrency("EUR", "0.5")
        store.addWallet("usd", "0", "USD")
        store.addWallet("eur", "0", "EUR")
        coEvery { categoryRepository.getAllCategoriesIncludingDeleted() } returns flowOf(emptyList())
    }

    @After
    fun resetZone() = TimeZone.setDefault(previousZone)

    private fun spend(id: String, amount: String, category: String, at: Long, wallet: String = "usd") {
        store.transactions[id] = Transaction(
            id = id, amount = BigDecimal(amount), type = TransactionType.EXPENSE, description = "",
            categoryId = category, fromWalletId = wallet, toWalletId = null, timestamp = at
        )
    }

    @Test
    fun `spending of this month counts towards the budget, in the default currency`() = runTest {
        coEvery { budgetRepository.getBudgets() } returns flowOf(
            listOf(
                Budget(id = "b1", categoryId = "food", amount = BigDecimal("200"), currency = "USD"),
                // 50 EUR are 100 USD
                Budget(id = "b2", categoryId = "fuel", amount = BigDecimal("50"), currency = "EUR"),
                Budget(id = "b3", categoryId = "pets", amount = BigDecimal("30"), currency = "USD")
            )
        )
        spend("a", "60", "food", march1)
        spend("b", "20", "food", march15, wallet = "eur")
        spend("c", "500", "food", march1 - 1)
        spend("d", "120", "fuel", march15)

        val month = getStatus(march15).getOrThrow()

        assertThat(month.budgets.map { it.start }.distinct()).containsExactly(march1)
        assertThat(month.budgets.map { it.budget.categoryId }).containsExactly("fuel", "food", "pets").inOrder()
        val (fuel, food, pets) = month.budgets
        assertThat(fuel.limit).isEqualTo(BigDecimal("100.00"))
        assertThat(fuel.isOver).isTrue()
        assertThat(food.spent).isEqualTo(BigDecimal("100.00"))
        assertThat(food.remaining).isEqualTo(BigDecimal("100.00"))
        assertThat(food.fraction).isEqualTo(0.5f)
        assertThat(pets.spent).isEqualTo(BigDecimal("0.00"))
    }

    @Test
    fun `a month that is over is compared with the whole month before`() = runTest {
        spend("a", "10", "food", february1)
        spend("b", "30", "food", march1 - 1)
        spend("c", "99", "food", february1 - 1)

        val march31 = march1 + 31 * day - 1
        val totals = compare(march1, march31, ReportGranularity.MONTH, now = march31 + day).getOrThrow()

        assertThat(totals).isEqualTo(PeriodTotals(BigDecimal("0.00"), BigDecimal("40.00"), isPartial = false))
    }

    @Test
    fun `a month that is still going on is compared with the same stretch of the one before`() = runTest {
        spend("a", "10", "food", february1 + 13 * day)
        spend("b", "30", "food", february1 + 15 * day)

        val totals = compare(march1, march1 + 31 * day - 1, ReportGranularity.MONTH, now = march15).getOrThrow()

        val soFar = PeriodTotals(BigDecimal("0.00"), BigDecimal("0.00"), isPartial = true)
        assertThat(totals).isEqualTo(PeriodTotals(BigDecimal("0.00"), BigDecimal("10.00"), isPartial = true, soFar = soFar))
    }

    @Test
    fun `what is dated later than today is not compared with days that have been`() = runTest {
        spend("before", "10", "food", february1)
        spend("today", "7", "food", march15 + day - 1)
        spend("tomorrow", "500", "food", march15 + day)

        val totals = compare(march1, march1 + 31 * day - 1, ReportGranularity.MONTH, now = march15).getOrThrow()

        assertThat(totals?.expense).isEqualTo(BigDecimal("10.00"))
        assertThat(totals?.soFar?.expense).isEqualTo(BigDecimal("7.00"))
    }

    @Test
    fun `whole days are compared, so the time of day makes no difference`() = runTest {
        spend("late on the 15th", "10", "food", february1 + 15 * day - 1)
        spend("on the 16th", "30", "food", february1 + 15 * day)

        for (now in listOf(march15, march15 + day - 1)) {
            val totals = compare(march1, march1 + 31 * day - 1, ReportGranularity.MONTH, now).getOrThrow()
            assertThat(totals?.expense).isEqualTo(BigDecimal("10.00"))
        }
    }

    @Test
    fun `at the end of a long month all of the short one before it counts, and no more`() = runTest {
        spend("last of February", "10", "food", march1 - 1)
        spend("this month", "30", "food", march1)

        val totals = compare(march1, march1 + 31 * day - 1, ReportGranularity.MONTH, now = march1 + 30 * day).getOrThrow()

        val soFar = PeriodTotals(BigDecimal("0.00"), BigDecimal("30.00"), isPartial = true)
        assertThat(totals).isEqualTo(PeriodTotals(BigDecimal("0.00"), BigDecimal("10.00"), isPartial = true, soFar = soFar))
    }

    @Test
    fun `a custom range is compared with as many days before it`() = runTest {
        val end = march15 + 7 * day - 1
        spend("in", "10", "food", march15 - 7 * day)
        spend("too early", "99", "food", march15 - 7 * day - 1)
        spend("in the range itself", "99", "food", march15)

        val totals = compare(march15, end, unit = null, now = end + day).getOrThrow()

        assertThat(totals?.expense).isEqualTo(BigDecimal("10.00"))
    }

    @Test
    fun `without anything before there is no comparison`() = runTest {
        assertThat(compare(march1, march15, unit = null, now = march15 + day).getOrThrow()).isNull()
    }

    @Test
    fun `converted amounts add up to the total shown`() = runTest {
        store.addCurrency("XYZ", "2")
        store.addWallet("xyz", "0", "XYZ")
        // 0.67 XYZ are 0.335 USD
        for (id in listOf("a", "b", "c")) spend(id, "0.67", id, march1, wallet = "xyz")

        val period = amounts.load(march1, march15)

        val perCategory = period.rows.groupBy { it.transaction.categoryId }.values.map { period.sum(it) }
        assertThat(perCategory.reduce { a, b -> a + b }).isEqualTo(period.sum(period.rows))
    }
}
