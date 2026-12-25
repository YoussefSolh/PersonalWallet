package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Report
import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionPart
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal
import java.util.Calendar
import java.util.TimeZone

class GetReportUseCaseTest {

    private lateinit var store: InMemoryWalletStore
    private lateinit var getReport: GetReportUseCase
    private val categoryRepository: CategoryRepository = mockk()

    private val utc = TimeZone.getTimeZone("UTC")
    private val food = Category(id = "food", name = "Food", icon = "", color = "#000000", type = TransactionType.EXPENSE)
    private val rent = Category(id = "rent", name = "Rent", icon = "", color = "#000000", type = TransactionType.EXPENSE)

    @Before
    fun setup() {
        store = InMemoryWalletStore()
        store.addCurrency("USD", "1", isDefault = true)
        store.addCurrency("EUR", "0.8")
        store.addWallet("usd", "0", "USD")
        store.addWallet("eur", "0", "EUR")
        val amounts = ReportAmounts(store.transactionRepository, store.walletRepository, store.currencyRepository)
        getReport = GetReportUseCase(amounts, categoryRepository)
        coEvery { categoryRepository.getAllCategoriesIncludingDeleted() } returns flowOf(listOf(food, rent))
    }

    private fun put(id: String, type: TransactionType, amount: String, wallet: String, category: String, time: Long = 100) {
        store.transactions[id] = Transaction(
            id = id, amount = BigDecimal(amount), type = type, description = id, categoryId = category,
            fromWalletId = if (type == TransactionType.INCOME) null else wallet,
            toWalletId = if (type == TransactionType.INCOME) wallet else null,
            timestamp = time
        )
    }

    private suspend fun report(start: Long = 0, end: Long = 1000): Report =
        getReport(start, end, utc, Calendar.MONDAY).getOrThrow()

    @Test
    fun `totals convert every wallet to the default currency to the cent`() = runTest {
        put("i1", TransactionType.INCOME, "1000.00", "usd", "salary")
        put("i2", TransactionType.INCOME, "80.00", "eur", "salary") // = 100 USD
        put("e1", TransactionType.EXPENSE, "10.01", "usd", "food")
        put("e2", TransactionType.EXPENSE, "8.00", "eur", "food") // = 10 USD

        val result = report()

        assertThat(result.totalIncome).isEqualTo(BigDecimal("1100.00"))
        assertThat(result.totalExpense).isEqualTo(BigDecimal("20.01"))
        assertThat(result.net).isEqualTo(BigDecimal("1079.99"))
        assertThat(result.currencyCode).isEqualTo("USD")
        assertThat(result.hasConvertedAmounts).isTrue()
        assertThat(result.transactionCount).isEqualTo(4)
        assertThat(result.isEmpty).isFalse()
    }

    @Test
    fun `a report in one currency says nothing was converted`() = runTest {
        put("e1", TransactionType.EXPENSE, "10.01", "usd", "food")

        assertThat(report().hasConvertedAmounts).isFalse()
    }

    @Test
    fun `rows outside the period and balance adjustments are left out`() = runTest {
        put("old", TransactionType.EXPENSE, "5", "usd", "food", time = 5000)
        put("adj", TransactionType.INCOME, "50", "usd", SystemCategories.ADJUSTMENT_INCOME)
        put("e", TransactionType.EXPENSE, "1", "usd", "food")

        val result = report()

        assertThat(result.totalIncome).isEqualTo(BigDecimal("0.00"))
        assertThat(result.totalExpense).isEqualTo(BigDecimal("1.00"))
        assertThat(result.transactionCount).isEqualTo(1)
    }

    @Test
    fun `transfers do not count as income or expense`() = runTest {
        store.transactions["t"] = Transaction(
            id = "t", amount = BigDecimal("10"), type = TransactionType.TRANSFER, description = "t",
            categoryId = SystemCategories.TRANSFER, fromWalletId = "usd", toWalletId = "eur", timestamp = 100
        )

        val result = report()

        assertThat(result.totalIncome.signum()).isEqualTo(0)
        assertThat(result.totalExpense.signum()).isEqualTo(0)
        assertThat(result.isEmpty).isTrue()
    }

    @Test
    fun `spending is grouped by category with its share, largest first`() = runTest {
        put("e1", TransactionType.EXPENSE, "20", "usd", "food")
        put("e2", TransactionType.EXPENSE, "10", "usd", "food")
        put("e3", TransactionType.EXPENSE, "56", "eur", "rent") // = 70 USD
        put("i", TransactionType.INCOME, "500", "usd", "salary")

        val categories = report().categories

        assertThat(categories.map { it.categoryId }).containsExactly("rent", "food").inOrder()
        assertThat(categories[0].totalAmount).isEqualTo(BigDecimal("70.00"))
        assertThat(categories[0].share).isWithin(0.0001).of(0.7)
        assertThat(categories[0].category).isEqualTo(rent)
        assertThat(categories[1].transactionCount).isEqualTo(2)
        assertThat(categories[1].share).isWithin(0.0001).of(0.3)
        assertThat(categories.sumOf { it.share }).isWithin(0.001).of(1.0)
    }

    @Test
    fun `a main category has its subcategories added up, and can be opened up`() = runTest {
        val bakery = food.copy(id = "bakery", name = "Bakery", parentId = "food")
        val market = food.copy(id = "market", name = "Market", parentId = "food")
        coEvery { categoryRepository.getAllCategoriesIncludingDeleted() } returns flowOf(listOf(food, bakery, market, rent))
        put("e1", TransactionType.EXPENSE, "5", "usd", "bakery")
        put("e2", TransactionType.EXPENSE, "16", "eur", "market") // = 20 USD
        put("e3", TransactionType.EXPENSE, "10", "usd", "food")
        put("e4", TransactionType.EXPENSE, "5", "usd", "market")
        put("e5", TransactionType.EXPENSE, "10", "usd", "rent")

        val (whole, single) = report().categories

        assertThat(whole.categoryId).isEqualTo("food")
        assertThat(whole.totalAmount).isEqualTo(BigDecimal("40.00"))
        assertThat(whole.transactionCount).isEqualTo(4)
        assertThat(whole.share).isWithin(0.0001).of(0.8)
        // What was booked on the main category itself is a part like the others
        assertThat(whole.parts.map { it.categoryId to it.totalAmount.toPlainString() })
            .containsExactly("market" to "25.00", "food" to "10.00", "bakery" to "5.00").inOrder()
        assertThat(whole.parts.sumOf { it.share }).isWithin(0.0001).of(0.8)
        assertThat(single.categoryId).isEqualTo("rent")
        assertThat(single.parts).isEmpty()
    }

    @Test
    fun `spending on one subcategory only still says which one`() = runTest {
        val bakery = food.copy(id = "bakery", name = "Bakery", parentId = "food")
        coEvery { categoryRepository.getAllCategoriesIncludingDeleted() } returns flowOf(listOf(food, bakery))
        put("e1", TransactionType.EXPENSE, "5", "usd", "bakery")

        val spending = report().categories.single()

        assertThat(spending.category).isEqualTo(food)
        assertThat(spending.parts.map { it.categoryId }).containsExactly("bakery")
    }

    @Test
    fun `a category that no longer exists is kept without its details`() = runTest {
        put("e", TransactionType.EXPENSE, "1", "usd", "gone")

        val spending = report().categories.single()

        assertThat(spending.categoryId).isEqualTo("gone")
        assertThat(spending.category).isNull()
    }

    @Test
    fun `categories with the same amount keep one order`() = runTest {
        put("e1", TransactionType.EXPENSE, "5", "usd", "rent")
        put("e2", TransactionType.EXPENSE, "5", "usd", "food")

        assertThat(report().categories.map { it.categoryId }).containsExactly("food", "rent").inOrder()
    }

    @Test
    fun `a period with nothing in it is an empty report, not a failure`() = runTest {
        val result = report()

        assertThat(result.isEmpty).isTrue()
        assertThat(result.categories).isEmpty()
        assertThat(result.totalIncome).isEqualTo(BigDecimal("0.00"))
        assertThat(result.net.signum()).isEqualTo(0)
        // The steps are still there, so the chart keeps its axis
        assertThat(result.buckets).hasSize(1)
    }

    @Test
    fun `income and spending are added up per step, empty steps included`() = runTest {
        val day = 24L * 60 * 60 * 1000
        val start = 0L // 1 January 1970, a Thursday
        val end = 4 * day - 1
        put("i", TransactionType.INCOME, "100", "usd", "salary", time = 10)
        put("e1", TransactionType.EXPENSE, "30", "usd", "food", time = 20)
        put("e2", TransactionType.EXPENSE, "8", "eur", "food", time = 2 * day) // first millisecond of day 3, = 10 USD
        put("e3", TransactionType.EXPENSE, "5", "usd", "rent", time = 4 * day - 1) // last millisecond of day 4
        put("late", TransactionType.EXPENSE, "99", "usd", "rent", time = 4 * day)

        val result = report(start, end)

        assertThat(result.granularity).isEqualTo(ReportGranularity.DAY)
        assertThat(result.buckets).hasSize(4)
        assertThat(result.buckets.map { it.income }).containsExactly(
            BigDecimal("100.00"), BigDecimal("0.00"), BigDecimal("0.00"), BigDecimal("0.00")
        ).inOrder()
        assertThat(result.buckets.map { it.expense }).containsExactly(
            BigDecimal("30.00"), BigDecimal("0.00"), BigDecimal("10.00"), BigDecimal("5.00")
        ).inOrder()
        assertThat(result.buckets[2].start).isEqualTo(2 * day)
        assertThat(result.buckets[3].end).isEqualTo(end)
        assertThat(result.totalExpense).isEqualTo(BigDecimal("45.00"))
        assertThat(result.startDate).isEqualTo(start)
        assertThat(result.endDate).isEqualTo(end)
    }

    @Test
    fun `a long period is cut into months`() = runTest {
        val calendar = Calendar.getInstance(utc).apply { clear() }
        calendar.set(2026, Calendar.JANUARY, 1)
        val start = calendar.timeInMillis
        calendar.set(2026, Calendar.MARCH, 15)
        put("e", TransactionType.EXPENSE, "12.50", "usd", "food", time = calendar.timeInMillis)
        calendar.set(2027, Calendar.JANUARY, 1)
        val end = calendar.timeInMillis - 1

        val result = report(start, end)

        assertThat(result.granularity).isEqualTo(ReportGranularity.MONTH)
        assertThat(result.buckets).hasSize(12)
        assertThat(result.buckets.indexOfFirst { it.expense.signum() > 0 }).isEqualTo(2)
        assertThat(result.buckets[2].expense).isEqualTo(BigDecimal("12.50"))
    }

    @Test
    fun `what has no exchange rate is left out and named, never counted one to one`() = runTest {
        store.addCurrency("XXX", "0")
        store.addWallet("odd", "0", "XXX")
        put("e", TransactionType.EXPENSE, "7", "odd", "food")

        val onlyThat = report()
        assertThat(onlyThat.totalExpense).isEqualTo(BigDecimal("0.00"))
        assertThat(onlyThat.withoutRate).containsExactly("XXX")
        // "Nothing in this period" would be wrong
        assertThat(onlyThat.isEmpty).isFalse()

        put("f", TransactionType.EXPENSE, "3", "usd", "food")
        assertThat(report().totalExpense).isEqualTo(BigDecimal("3.00"))
    }

    @Test
    fun `everything is rounded to the decimals of the default currency`() = runTest {
        store.addCurrency("USD", "0.0066")
        store.addCurrency("JPY", "1", isDefault = true, decimals = 0)
        // Each is 151.5... JPY
        put("a", TransactionType.EXPENSE, "1.00", "usd", "food")
        put("b", TransactionType.EXPENSE, "1.00", "usd", "rent")

        val report = report()
        assertThat(report.categories.map { it.totalAmount }).containsExactly(BigDecimal("152"), BigDecimal("152"))
        assertThat(report.totalExpense).isEqualTo(BigDecimal("304"))
        assertThat(report.unit.decimals).isEqualTo(0)
    }

    @Test
    fun `failure is reported`() = runTest {
        coEvery { categoryRepository.getAllCategoriesIncludingDeleted() } throws IllegalStateException("db")
        put("e", TransactionType.EXPENSE, "1", "usd", "food")

        assertThat(getReport(0, 1000, utc, Calendar.MONDAY).isFailure).isTrue()
    }

    @Test
    fun `a split transaction counts in each of its categories, and once`() = runTest {
        put("plain", TransactionType.EXPENSE, "10.00", "usd", "food")
        put("receipt", TransactionType.EXPENSE, "55.00", "usd", "food")
        store.transactions["receipt"] = store.transactions.getValue("receipt").copy(
            parts = listOf(
                TransactionPart("food", BigDecimal("30.00")), TransactionPart("rent", BigDecimal("15.00")),
                TransactionPart("food", BigDecimal("10.00"))
            )
        )

        val result = report()

        assertThat(result.totalExpense).isEqualTo(BigDecimal("65.00"))
        assertThat(result.transactionCount).isEqualTo(2)
        assertThat(result.categories.map { Triple(it.categoryId, it.totalAmount, it.transactionCount) }).containsExactly(
            Triple("food", BigDecimal("50.00"), 2), Triple("rent", BigDecimal("15.00"), 1)
        ).inOrder()
    }

    @Test
    fun `converted parts add up to the converted whole`() = runTest {
        store.addCurrency("EUR", "3")
        put("receipt", TransactionType.EXPENSE, "3.00", "eur", "food")
        store.transactions["receipt"] = store.transactions.getValue("receipt").copy(
            // A third each: 0.33, 0.33 and 0.33 would not make up 1.00
            parts = listOf("food", "rent", "gone").map { TransactionPart(it, BigDecimal("1.00")) }
        )

        val result = report()

        assertThat(result.totalExpense).isEqualTo(BigDecimal("1.00"))
        assertThat(result.categories.map { it.totalAmount }.reduce(BigDecimal::add)).isEqualTo(BigDecimal("1.00"))
    }
}
