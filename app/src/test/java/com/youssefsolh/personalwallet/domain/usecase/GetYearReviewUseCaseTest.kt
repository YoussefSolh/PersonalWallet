package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.util.TimeZone

class GetYearReviewUseCaseTest {

    private val previousZone = TimeZone.getDefault()
    private val store = InMemoryWalletStore()
    private val categories: CategoryRepository = mockk()
    private val reportAmounts = ReportAmounts(store.transactionRepository, store.walletRepository, store.currencyRepository)
    private val getReport = GetReportUseCase(reportAmounts, categories)
    private val getReview = GetYearReviewUseCase(
        getReport, reportAmounts, FindBiggestEntryUseCase(store.transactionRepository, store.walletRepository, store.currencyRepository),
        store.transactionRepository, store.walletRepository, store.currencyRepository, store.recurringRepository
    )

    private fun millis(text: String) = LocalDate.parse(text).toEpochDay() * LocalDays.DAY_MILLIS + LocalDays.DAY_MILLIS / 2

    @Before
    fun setup() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        store.addCurrency("USD", "1", isDefault = true)
        store.addCurrency("EUR", "0.8")
        store.addWallet("cash", "0", "USD")
        store.addWallet("euros", "0", "EUR")
        store.addWallet("holiday", "0", "USD")
        store.wallets["holiday"] = store.wallets.getValue("holiday").copy(kind = WalletKind.SAVINGS)
        coEvery { categories.getAllCategoriesIncludingDeleted() } returns
            flowOf(listOf("food", "rent", "fun").map { Category(id = it, name = it, icon = "", color = "", type = TransactionType.EXPENSE) })
    }

    @After
    fun restoreZone() = TimeZone.setDefault(previousZone)

    private fun put(
        id: String, on: String, amount: String, category: String = "food", type: TransactionType = TransactionType.EXPENSE,
        from: String? = "cash", to: String? = null, description: String = ""
    ) {
        store.transactions[id] = Transaction(
            id = id, amount = BigDecimal(amount), type = type, description = description, categoryId = category, fromWalletId = from, toWalletId = to,
            timestamp = millis(on), originalCurrency = store.wallets[from ?: to]?.currency ?: "USD"
        )
    }

    private suspend fun review(now: String = "2027-01-05", year: String = "2026-06-01") = getReview(millis(year), millis(now)).getOrThrow()

    @Test
    fun `the numbers are those of the report of that year`() = runTest {
        put("1", "2026-01-10", "10")
        put("2", "2026-04-10", "80", category = "rent", from = "euros")
        put("3", "2026-04-11", "30", category = "fun")
        put("4", "2026-05-11", "500", category = SystemCategories.LOAN_REPAID)
        put("5", "2026-05-01", "1000", category = "salary", type = TransactionType.INCOME, from = null, to = "cash")
        put("6", "2027-01-02", "999")

        val review = review()!!
        val report = getReport(review.start, review.end).getOrThrow()
        assertThat(review.year).isEqualTo(2026)
        assertThat(review.isOver).isTrue()
        assertThat(review.expense).isEqualTo(report.totalExpense)
        assertThat(review.expense).isEqualTo(BigDecimal("140.00"))
        assertThat(review.net).isEqualTo(report.net)
        assertThat(LocalDate.ofEpochDay(LocalDays.number(review.topMonth!!.start))).isEqualTo(LocalDate.of(2026, 4, 1))
        assertThat(review.categories.map { it.categoryId }).containsExactly("rent", "fun", "food").inOrder()
        assertThat(review.biggest!!.transaction.id).isEqualTo("2")
        // From the first entry on, the 10th of January
        assertThat(review.countedDays).isEqualTo(356)
        assertThat(review.quietDays).isEqualTo(353)
    }

    @Test
    fun `categories are compared with a year that was noted from its beginning, and no other`() = runTest {
        put("1", "2025-06-10", "10")
        put("2", "2026-02-10", "15")
        assertThat(review()!!.categories.single().change).isNull()

        put("3", "2025-01-03", "10")
        assertThat(review()!!.categories.single().change).isEqualTo(-0.25)
    }

    @Test
    fun `in December the same days of both years are compared`() = runTest {
        put("1", "2025-01-10", "10")
        put("2", "2025-12-24", "90")
        put("3", "2026-02-10", "15")
        val review = review(now = "2026-12-05")!!
        assertThat(review.isOver).isFalse()
        assertThat(review.categories.single().change).isEqualTo(0.5)
        assertThat(review.countedDays).isEqualTo(339)
    }

    @Test
    fun `with little data there are few facts, and with none no review`() = runTest {
        assertThat(review()).isNull()
        put("1", "2026-12-20", "10")
        val review = review()!!
        assertThat(review.topMonth).isNull()
        assertThat(review.quietDays).isNull()
        assertThat(review.putAside).isNull()
        assertThat(review.subscriptions).isNull()
        assertThat(review.biggest!!.amount).isEqualTo(BigDecimal("10"))
    }

    @Test
    fun `savings are what went into goals and stayed there`() = runTest {
        put("0", "2026-02-01", "1")
        put("1", "2026-02-01", "100", category = SystemCategories.TRANSFER, type = TransactionType.TRANSFER, to = "holiday")
        put("2", "2026-03-01", "30", category = SystemCategories.TRANSFER, type = TransactionType.TRANSFER, from = "holiday", to = "cash")
        put("3", "2026-03-01", "77", category = SystemCategories.TRANSFER, type = TransactionType.TRANSFER, to = "euros")
        assertThat(review()!!.putAside).isEqualTo(BigDecimal("70"))
    }

    @Test
    fun `subscriptions are what their rules have booked, each entry once`() = runTest {
        val rule = RecurringTransaction(
            id = "r", amount = BigDecimal("12"), type = TransactionType.EXPENSE, description = "Films", categoryId = "fun", fromWalletId = "cash", toWalletId = null,
            frequency = RecurrenceFrequency.MONTHLY, startDate = millis("2026-01-05"), isSubscription = true
        )
        store.recurring["r"] = rule
        store.recurring["same"] = rule.copy(id = "same")
        store.recurring["rent"] = rule.copy(id = "rent", description = "Rent", categoryId = "rent", isSubscription = false)
        put("1", "2026-01-05", "10", category = "fun", description = "Films")
        put("2", "2026-02-05", "12", category = "fun", description = "films")
        put("3", "2026-02-06", "50", category = "fun", description = "Concert")
        put("4", "2026-02-06", "500", category = "rent", description = "Rent")
        assertThat(review()!!.subscriptions).isEqualTo(YearSubscriptions(1, BigDecimal("22")))
    }

    @Test
    fun `a year can be looked back at from its December on`() {
        val year = millis("2026-01-01")
        assertThat(YearReview.isReady(year, millis("2026-11-30"))).isFalse()
        assertThat(YearReview.isReady(year, millis("2026-12-01"))).isTrue()
        assertThat(YearReview.isReady(year, millis("2028-02-01"))).isTrue()
        assertThat(YearReview.isReady(year, millis("2025-12-31"))).isFalse()
    }
}
