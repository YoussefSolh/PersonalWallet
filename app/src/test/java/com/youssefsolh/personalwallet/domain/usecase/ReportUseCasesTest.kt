package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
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

class ReportUseCasesTest {

    private lateinit var store: InMemoryWalletStore
    private lateinit var summary: GetIncomeExpenseSummaryUseCase
    private lateinit var spending: GetSpendingByCategoryUseCase
    private val categoryRepository: CategoryRepository = mockk()

    @Before
    fun setup() {
        store = InMemoryWalletStore()
        store.addCurrency("USD", "1", isDefault = true)
        store.addCurrency("EUR", "0.8")
        store.addWallet("usd", "0", "USD")
        store.addWallet("eur", "0", "EUR")
        val amounts = ReportAmounts(store.transactionRepository, store.walletRepository, store.currencyRepository)
        summary = GetIncomeExpenseSummaryUseCase(amounts)
        spending = GetSpendingByCategoryUseCase(amounts, categoryRepository)
        coEvery { categoryRepository.getAllCategories() } returns flowOf(
            listOf(
                Category(id = "food", name = "Food", icon = "", color = "#000000", type = TransactionType.EXPENSE),
                Category(id = "rent", name = "Rent", icon = "", color = "#000000", type = TransactionType.EXPENSE)
            )
        )
    }

    private fun put(id: String, type: TransactionType, amount: String, wallet: String, category: String, time: Long = 100) {
        store.transactions[id] = Transaction(
            id = id, amount = BigDecimal(amount), type = type, description = id, categoryId = category,
            fromWalletId = if (type == TransactionType.INCOME) null else wallet,
            toWalletId = if (type == TransactionType.INCOME) wallet else null,
            timestamp = time
        )
    }

    @Test
    fun `summary converts every wallet to the default currency to the cent`() = runTest {
        put("i1", TransactionType.INCOME, "1000.00", "usd", "salary")
        put("i2", TransactionType.INCOME, "80.00", "eur", "salary") // = 100 USD
        put("e1", TransactionType.EXPENSE, "10.01", "usd", "food")
        put("e2", TransactionType.EXPENSE, "8.00", "eur", "food") // = 10 USD

        val result = summary(0, 1000, "Month").getOrThrow()

        assertThat(result.totalIncome).isEqualTo(BigDecimal("1100.00"))
        assertThat(result.totalExpense).isEqualTo(BigDecimal("20.01"))
        assertThat(result.netIncome).isEqualTo(BigDecimal("1079.99"))
        assertThat(result.currencyCode).isEqualTo("USD")
    }

    @Test
    fun `rows outside the period and balance adjustments are left out`() = runTest {
        put("old", TransactionType.EXPENSE, "5", "usd", "food", time = 5000)
        put("adj", TransactionType.INCOME, "50", "usd", SystemCategories.ADJUSTMENT_INCOME)
        put("e", TransactionType.EXPENSE, "1", "usd", "food")

        val result = summary(0, 1000, "Month").getOrThrow()

        assertThat(result.totalIncome).isEqualTo(BigDecimal("0.00"))
        assertThat(result.totalExpense).isEqualTo(BigDecimal("1.00"))
    }

    @Test
    fun `transfers do not count as income or expense`() = runTest {
        store.transactions["t"] = Transaction(
            id = "t", amount = BigDecimal("10"), type = TransactionType.TRANSFER, description = "t",
            categoryId = SystemCategories.TRANSFER, fromWalletId = "usd", toWalletId = "eur", timestamp = 100
        )

        val result = summary(0, 1000, "Month").getOrThrow()

        assertThat(result.totalIncome.signum()).isEqualTo(0)
        assertThat(result.totalExpense.signum()).isEqualTo(0)
    }

    @Test
    fun `spending groups by category with percentages, largest first`() = runTest {
        put("e1", TransactionType.EXPENSE, "30", "usd", "food")
        put("e2", TransactionType.EXPENSE, "56", "eur", "rent") // = 70 USD
        put("i", TransactionType.INCOME, "500", "usd", "salary")

        val result = spending(0, 1000).getOrThrow()

        assertThat(result.map { it.categoryId }).containsExactly("rent", "food").inOrder()
        assertThat(result[0].totalAmount).isEqualTo(BigDecimal("70.00"))
        assertThat(result[0].percentage).isEqualTo(70f)
        assertThat(result[1].categoryName).isEqualTo("Food")
        assertThat(result.sumOf { it.percentage.toDouble() }).isWithin(0.01).of(100.0)
    }

    @Test
    fun `unknown category is named Unknown`() = runTest {
        put("e", TransactionType.EXPENSE, "1", "usd", "gone")

        assertThat(spending(0, 1000).getOrThrow().single().categoryName).isEqualTo("Unknown")
    }

    @Test
    fun `no spending gives an empty list`() = runTest {
        assertThat(spending(0, 1000).getOrThrow()).isEmpty()
    }

    @Test
    fun `failure is reported`() = runTest {
        coEvery { categoryRepository.getAllCategories() } throws IllegalStateException("db")
        put("e", TransactionType.EXPENSE, "1", "usd", "food")

        assertThat(spending(0, 1000).isFailure).isTrue()
    }
}
