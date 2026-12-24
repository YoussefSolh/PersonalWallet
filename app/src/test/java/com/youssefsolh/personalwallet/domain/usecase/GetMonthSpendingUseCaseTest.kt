package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.testutil.FakePeriodSettings
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal
import java.util.Calendar
import java.util.TimeZone

/** What Home says about the month: what was spent, and whether that is more than on the same days of the last one. */
class GetMonthSpendingUseCaseTest {

    private val store = InMemoryWalletStore()
    private val settings = FakePeriodSettings()
    private val getPeriods = GetPeriodsUseCase(settings)
    private val amounts = ReportAmounts(store.transactionRepository, store.walletRepository, store.currencyRepository)
    private val getSpending = GetMonthSpendingUseCase(getPeriods, amounts, GetReportComparisonUseCase(amounts, getPeriods))

    private val previousZone = TimeZone.getDefault()

    @Before
    fun setup() {
        useZone("UTC")
        store.addCurrency("USD", "1", isDefault = true)
        store.addWallet("cash", "0")
    }

    @After
    fun restoreZone() = TimeZone.setDefault(previousZone)

    private fun useZone(id: String) = TimeZone.setDefault(TimeZone.getTimeZone(id))

    private fun at(month: Int, day: Int, hour: Int = 12, minute: Int = 0): Long = Calendar.getInstance().apply {
        clear()
        set(2026, month, day, hour, minute, 0)
    }.timeInMillis

    private fun spend(amount: String, time: Long, category: String = "food") {
        val id = "t${store.transactions.size}"
        store.transactions[id] = Transaction(
            id = id, amount = BigDecimal(amount), type = TransactionType.EXPENSE, description = "", categoryId = category,
            fromWalletId = "cash", toWalletId = null, timestamp = time
        )
    }

    private suspend fun spending(now: Long) = getSpending(now).getOrThrow()

    @Test
    fun `the month so far is compared with the same whole days of the month before`() = runTest {
        spend("30", at(Calendar.MARCH, 1, 0, 0))
        spend("12.50", at(Calendar.MARCH, 15, 9))
        // Up to the 15th, also later in the day than it is now
        spend("10", at(Calendar.FEBRUARY, 1, 0, 0))
        spend("20", at(Calendar.FEBRUARY, 15, 23, 59))
        spend("400", at(Calendar.FEBRUARY, 16, 0, 0))
        spend("800", at(Calendar.JANUARY, 31, 23, 59))

        val march = spending(at(Calendar.MARCH, 15, 10, 30))

        assertThat(march?.spent).isEqualTo(BigDecimal("42.50"))
        assertThat(march?.spentBefore).isEqualTo(BigDecimal("30.00"))
    }

    @Test
    fun `what is dated later this month is not compared with days that have been`() = runTest {
        spend("40", at(Calendar.MARCH, 2))
        spend("700", at(Calendar.MARCH, 28))
        spend("50", at(Calendar.FEBRUARY, 3))
        spend("700", at(Calendar.FEBRUARY, 28))

        val march = spending(at(Calendar.MARCH, 5))

        assertThat(march?.spent).isEqualTo(BigDecimal("740.00"))
        assertThat(march?.spentSoFar).isEqualTo(BigDecimal("40.00"))
        assertThat(march?.spentBefore).isEqualTo(BigDecimal("50.00"))
    }

    @Test
    fun `at the end of a long month the whole shorter one before it counts`() = runTest {
        spend("1", at(Calendar.MARCH, 31))
        spend("28", at(Calendar.FEBRUARY, 28, 23, 59))

        assertThat(spending(at(Calendar.MARCH, 31))?.spentBefore).isEqualTo(BigDecimal("28.00"))
        assertThat(spending(at(Calendar.MARCH, 27))?.spentBefore).isNull()
    }

    @Test
    fun `days are those of the place the user is in`() = runTest {
        useZone("Pacific/Auckland")
        // Where the clocks changed between the two months, too
        spend("5", at(Calendar.APRIL, 1, 0, 0))
        spend("7", at(Calendar.MARCH, 1, 0, 0))
        spend("9", at(Calendar.MARCH, 10, 23, 59))
        spend("100", at(Calendar.MARCH, 11, 0, 0))
        spend("200", at(Calendar.FEBRUARY, 28, 23, 59))

        val april = spending(at(Calendar.APRIL, 10, 0, 1))

        assertThat(april?.spent).isEqualTo(BigDecimal("5.00"))
        assertThat(april?.spentBefore).isEqualTo(BigDecimal("16.00"))
    }

    @Test
    fun `a month that starts on pay day is compared with the one before that pay day`() = runTest {
        settings.monthStartDay.value = 25
        spend("3", at(Calendar.FEBRUARY, 25))
        spend("4", at(Calendar.MARCH, 2))
        spend("100", at(Calendar.FEBRUARY, 24))
        // Six days: 25 to 30 January
        spend("6", at(Calendar.JANUARY, 25))
        spend("8", at(Calendar.JANUARY, 30))
        spend("50", at(Calendar.JANUARY, 31))

        val month = spending(at(Calendar.MARCH, 2))

        assertThat(month?.spent).isEqualTo(BigDecimal("7.00"))
        assertThat(month?.spentBefore).isEqualTo(BigDecimal("14.00"))
    }

    @Test
    fun `what is no spending does not count`() = runTest {
        spend("3", at(Calendar.MARCH, 2))
        spend("500", at(Calendar.MARCH, 2), category = SystemCategories.DEBT_LENT)
        spend("70", at(Calendar.FEBRUARY, 2), category = SystemCategories.ADJUSTMENT_EXPENSE)

        val march = spending(at(Calendar.MARCH, 3))

        assertThat(march?.spent).isEqualTo(BigDecimal("3.00"))
        assertThat(march?.spentBefore).isNull()
    }

    @Test
    fun `there is something to tell as soon as one of the two has spending`() = runTest {
        assertThat(spending(at(Calendar.MARCH, 3))).isNull()

        spend("9", at(Calendar.FEBRUARY, 2))
        val march = spending(at(Calendar.MARCH, 3))
        assertThat(march?.spent).isEqualTo(BigDecimal("0.00"))
        assertThat(march?.spentBefore).isEqualTo(BigDecimal("9.00"))
    }
}
