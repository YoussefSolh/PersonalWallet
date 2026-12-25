package com.youssefsolh.personalwallet.widget

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.HiddenAmountsStore
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.domain.left.Household
import com.youssefsolh.personalwallet.domain.left.PayDay
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.usecase.GetBudgetStatusUseCase
import com.youssefsolh.personalwallet.screenshot.PlanningSampleData
import com.youssefsolh.personalwallet.testutil.FakePayDaySettings
import com.youssefsolh.personalwallet.testutil.FixedTime
import dagger.Lazy
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal

/** What the widgets with what is left until pay day and with the budgets may read, and when. */
class WidgetLoadersTest {

    @get:Rule
    val time = FixedTime()

    private val userPreferences: UserPreferences = mockk { every { appLockEnabled } returns flowOf(false) }
    private val hiddenAmounts: HiddenAmountsStore = mockk { every { areHidden } returns flowOf(false) }
    private val currencies: CurrencyRepository = mockk {
        every { getAllCurrencies() } returns flowOf(listOf(Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true)))
    }
    private var databaseOpened = false

    private fun <T> noted(value: T) = Lazy { value.also { databaseOpened = true } }

    private val guard = WidgetGuard(userPreferences, hiddenAmounts, noted(currencies))
    private val household = Household(time)
    private val left = LeftWidgetLoader(guard, noted(household.observe))
    private val all = PlanningSampleData.budgets.overview!!
    private val getBudgetStatus: GetBudgetStatusUseCase = mockk()
    private val budgets = BudgetsWidgetLoader(guard, noted(getBudgetStatus))

    @Before
    fun setup() {
        coEvery { getBudgetStatus(any()) } returns Result.success(all)
    }

    private suspend fun both(): List<WidgetState<Any>> = listOf(left.load(), budgets.load())

    @Test
    fun `with app lock on, or with hidden amounts, nothing is even read`() = runTest {
        every { hiddenAmounts.areHidden } returns flowOf(true)
        assertThat(both().toSet()).containsExactly(WidgetState.Hidden)

        // Then the app lock is the reason to name
        every { userPreferences.appLockEnabled } returns flowOf(true)
        assertThat(both().toSet()).containsExactly(WidgetState.Locked)
        assertThat(databaseOpened).isFalse()
    }

    @Test
    fun `before the app is set up, and after all data was deleted, there is nothing to see`() = runTest {
        every { currencies.getAllCurrencies() } returns flowOf(emptyList())
        assertThat(both().toSet()).containsExactly(WidgetState.OpenApp)
    }

    @Test
    fun `when reading fails there is no amount`() = runTest {
        every { currencies.getAllCurrencies() } throws IllegalStateException("database is locked")
        assertThat(both().toSet()).containsExactly(WidgetState.OpenApp)

        every { userPreferences.appLockEnabled } throws IllegalStateException("unreadable")
        assertThat(both().toSet()).containsExactly(WidgetState.OpenApp)
    }

    @Test
    fun `a failure of the budgets shows no old number`() = runTest {
        coEvery { getBudgetStatus(any()) } returns Result.failure(IllegalStateException("no"))
        assertThat(budgets.load()).isEqualTo(WidgetState.OpenApp)
    }

    @Test
    fun `it is the number that Home shows, and none before the pay day is known`() = runTest {
        household.wallet("bank", "1000")
        household.budget("300")
        household.periodSettings.isMonthStartDayChosen.value = false
        assertThat((left.load() as WidgetState.Ready).content.left).isNull()

        household.payDaySettings.setPayDay(PayDay.DayOfMonth(1))
        val content = (left.load() as WidgetState.Ready).content
        assertThat(content.left!!.money).isEquivalentAccordingToCompareTo(BigDecimal("1000"))
        assertThat(content.left!!.amount).isLessThan(BigDecimal("1000"))
    }

    @Test
    fun `at most three budgets are kept, those that are used up most first`() = runTest {
        val content = (budgets.load() as WidgetState.Ready).content
        assertThat(content.budgets).isEqualTo(all.budgets.take(3))
        assertThat(content.budgets.first().isOver).isTrue()
    }
}
