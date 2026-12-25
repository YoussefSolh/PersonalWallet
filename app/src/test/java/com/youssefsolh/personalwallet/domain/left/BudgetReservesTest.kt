package com.youssefsolh.personalwallet.domain.left

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.BudgetPeriod
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.TransactionPart
import com.youssefsolh.personalwallet.testutil.FixedTime
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal

/** What the budgets still have for the days until pay day. */
class BudgetReservesTest {

    @get:Rule
    val time = FixedTime()

    /** The month starts on the 25th, and that is pay day. */
    private val home = Household(time)

    @Before
    fun openAnAccount() = home.wallet("bank", "5000")

    private fun assertAmount(actual: BigDecimal, expected: String) =
        assertThat(actual.stripTrailingZeros()).isEqualTo(BigDecimal(expected).stripTrailingZeros())

    private suspend fun reserves(now: String = NOW): Map<String, String> =
        home.left(now).budgets.associate { it.status.budget.id to it.amount.toPlainString() }

    private suspend fun reserve(now: String = NOW, category: String = "food"): String = reserves(now).getValue(category)

    /** Budgets run with the calendar month, and pay day is still on the 25th. */
    private suspend fun payDayWithinTheMonth() {
        home.periodSettings.setMonthStartDay(1)
        home.payDaySettings.setPayDay(PayDay.DayOfMonth(25))
    }

    // One budget

    @Test
    fun `a budget whose month ends with pay day keeps all that is left of it`() = runTest {
        home.budget("400")
        home.spend("312.75", "2026-03-10")
        assertThat(reserve()).isEqualTo("87.25")
        with(home.left(NOW).budgets.single()) {
            assertThat(listOf(days, daysLeft)).containsExactly(10, 10)
            assertAmount(planned, "0")
            assertAmount(forLater, "0")
        }
        // Not less because time goes by
        assertThat(reserve("2026-03-24T23:00")).isEqualTo("87.25")
    }

    @Test
    fun `spending what a budget has left changes nothing, spending more does`() = runTest {
        home.budget("400")
        assertAmount(home.left(NOW).amount, "4600")
        home.spend("150", "2026-03-15T09:00")
        assertAmount(home.left(NOW).amount, "4600")
        home.spend("280", "2026-03-15T09:30")
        assertAmount(home.left(NOW).amount, "4570")
    }

    @Test
    fun `an overspent budget has nothing left, and gives nothing back`() = runTest {
        home.budget("100")
        home.spend("130", "2026-03-10")
        assertThat(reserve()).isEqualTo("0.00")
        assertAmount(home.left(NOW).amount, "4870")
    }

    @Test
    fun `a budget that runs longer than until pay day gives only the days before it`() = runTest {
        payDayWithinTheMonth()
        home.budget("400")
        home.spend("230", "2026-03-10")
        // 170 for the 17 days from the 15th to the 31st. Ten of them are before the 25th
        assertThat(reserve()).isEqualTo("100.00")
        with(home.left(NOW).budgets.single()) { assertThat(listOf(days, daysLeft)).containsExactly(10, 17).inOrder() }
        assertThat(reserve("2026-03-24T12:00")).isEqualTo("21.25")
    }

    @Test
    fun `when its period ends before pay day, the days of the next one count, too`() = runTest {
        payDayWithinTheMonth()
        home.budget("400")
        home.spend("390", "2026-03-10")
        // The last 10 of March, and 24 of the 30 days of April
        assertThat(reserve("2026-03-28T10:00")).isEqualTo("330.00")
        assertAmount(home.left("2026-03-28T10:00").budgets.single().forLater, "320")
    }

    @Test
    fun `a budget for a week counts for all the weeks until pay day`() = runTest {
        home.budget("70", period = BudgetPeriod.WEEK)
        home.spend("30", "2026-03-10")
        // On a Wednesday: 40 are left until Sunday, then a whole week, then Monday and Tuesday
        assertThat(reserve("2026-03-11T10:00")).isEqualTo("130.00")
    }

    @Test
    fun `and one for two weeks as well`() = runTest {
        home.budget("140", period = BudgetPeriod.TWO_WEEKS, countedFrom = "2026-03-06")
        home.spend("56", "2026-03-10")
        // 84 until the 19th, then 5 of 14 days
        assertThat(reserve()).isEqualTo("134.00")
    }

    @Test
    fun `parts of a budget are rounded up, to the decimals of the currency`() = runTest {
        payDayWithinTheMonth()
        home.budget("100")
        // 58.8235...
        assertThat(reserve()).isEqualTo("58.83")
        home.store.addCurrency("USD", "1", isDefault = true, decimals = 0)
        assertThat(reserve()).isEqualTo("59")
    }

    @Test
    fun `a leap day and the change of the clocks are days like any other`() = runTest {
        payDayWithinTheMonth()
        home.budget("290")
        assertThat(reserve("2028-02-01T10:00")).isEqualTo("240.00")

        time.moveTo("Europe/Berlin")
        home.payDaySettings.setPayDay(PayDay.DayOfMonth(31))
        home.budget("70", period = BudgetPeriod.WEEK)
        // From Friday to Sunday, and Monday. The clocks change on Sunday the 29th
        assertThat(reserve("2026-03-27T23:30")).isEqualTo("80.00")
    }

    // What is planned in a budget

    @Test
    fun `a planned payment is not counted a second time in the budget of its category`() = runTest {
        home.budget("400")
        home.spend("100", "2026-03-10")
        home.rule("market", "50", on = "2026-03-20", category = "food")
        with(home.left(NOW)) {
            assertAmount(plannedSum, "50")
            assertAmount(reserved, "250")
            assertAmount(budgets.single().planned, "50")
            assertAmount(amount, "4600")
        }
    }

    @Test
    fun `a planned payment that is larger than its budget counts in full`() = runTest {
        home.budget("40")
        home.rule("market", "50", on = "2026-03-20", category = "food")
        with(home.left(NOW)) {
            assertAmount(reserved, "0")
            assertAmount(amount, "4950")
        }
    }

    @Test
    fun `what is planned for after pay day is set aside first`() = runTest {
        payDayWithinTheMonth()
        home.budget("60")
        home.rule("market", "16", on = "2026-03-20", category = "food")
        home.rule("fair", "10", on = "2026-03-28", category = "food")
        // 34 of the 60 are free, for 17 days
        assertThat(reserve()).isEqualTo("20.00")
        assertAmount(home.left(NOW).plannedSum, "16")
    }

    @Test
    fun `so is what is planned in the next period`() = runTest {
        payDayWithinTheMonth()
        home.budget("60")
        home.spend("60", "2026-03-10")
        home.rule("market", "16", on = "2026-04-03", category = "food")
        home.rule("fair", "14", on = "2026-04-28", category = "food")
        // 30 of the 60 of April are free
        assertThat(reserve("2026-03-28T10:00")).isEqualTo("24.00")
    }

    @Test
    fun `a bill that waits since last month belongs to the budget of last month`() = runTest {
        home.budget("400")
        home.rule("power", "84.20", on = "2026-02-08", category = "food", asksFirst = true, until = "2026-03-01")
        with(home.left(NOW)) {
            assertAmount(plannedSum, "84.2")
            assertAmount(reserved, "400")
        }
    }

    @Test
    fun `one that waits since the beginning of this month belongs to this one`() = runTest {
        home.budget("400")
        home.rule("power", "84.20", on = "2026-03-08", category = "food", asksFirst = true)
        assertThat(reserve()).isEqualTo("315.80")
    }

    @Test
    fun `a bill that another wallet pays uses up the budget, but not the money here`() = runTest {
        home.wallet("shop", "500", isInTotal = false)
        home.budget("100")
        home.rule("market", "30", on = "2026-03-20", from = "shop", category = "food")
        with(home.left(NOW)) {
            assertAmount(plannedSum, "0")
            assertAmount(reserved, "70")
        }
    }

    @Test
    fun `what is written down for a later day has used up its budget already`() = runTest {
        payDayWithinTheMonth()
        home.budget("100")
        home.spend("49", on = "2026-03-20")
        home.spend("90", on = "2026-04-05")
        with(home.left(NOW)) {
            // 51 for 17 days
            assertAmount(reserved, "30")
            assertAmount(plannedSum, "49")
            assertAmount(amount, "4921")
        }
        // In April, 10 are left for 24 of 30 days
        assertAmount(home.left("2026-03-31T10:00").budgets.single().forLater, "8")
    }

    @Test
    fun `only a part of a split transaction uses up the budget of its category`() = runTest {
        payDayWithinTheMonth()
        home.budget("100")
        home.spend("95", on = "2026-04-05")
        val (id, split) = home.store.transactions.entries.last()
        home.store.transactions[id] = split.copy(
            parts = listOf(TransactionPart("food", BigDecimal("90")), TransactionPart("rent", BigDecimal("5")))
        )
        // As with 90 for food alone: 10 are left for 24 of 30 days
        assertAmount(home.left("2026-03-31T10:00").budgets.single().forLater, "8")
    }

    @Test
    fun `transfers and debts have nothing to do with budgets`() = runTest {
        home.goal("holiday", "0")
        home.budget("100", category = Budget.ALL_SPENDING)
        home.transfer("save", "60", "2026-03-20", from = "bank", to = "holiday")
        home.debt("Maya", "30", due = "2026-03-20")
        home.rule("odd", "5", on = "2026-03-20", category = SystemCategories.DEBT_REPAID_BY_ME)
        with(home.left(NOW)) {
            assertAmount(plannedSum, "95")
            assertAmount(reserved, "100")
        }
    }

    // Carrying over

    @Test
    fun `what was left over before is reserved as well`() = runTest {
        home.budget("100", carriesOver = true, since = "2026-01-26T12:00")
        home.spend("20", "2026-02-10")
        home.spend("10", "2026-03-10")
        // 80 from last month
        assertThat(reserve()).isEqualTo("170.00")
    }

    @Test
    fun `what was spent too much is missing in the next period, and in the one after if need be`() = runTest {
        home.budget("70", period = BudgetPeriod.WEEK, carriesOver = true, since = "2026-03-09T08:00")
        home.spend("100", "2026-03-10")
        // Nothing this week, 40 in the next one, then 2 of 7 days with 70
        assertThat(reserve("2026-03-11T10:00")).isEqualTo("60.00")
        home.spend("110", "2026-03-10")
        // 140 too much: nothing in the next week either, and nothing in the one after
        assertThat(reserve("2026-03-11T10:00")).isEqualTo("0.00")

        home.budget("70", period = BudgetPeriod.WEEK, since = "2026-03-09T08:00")
        assertThat(reserve("2026-03-11T10:00")).isEqualTo("90.00")
    }

    @Test
    fun `a bill that waits since last month will take from what is carried over`() = runTest {
        home.budget("400", carriesOver = true, since = "2026-01-26T12:00")
        home.rule("power", "84.20", on = "2026-02-08", category = "food", asksFirst = true, until = "2026-03-01")
        assertThat(reserve()).isEqualTo("715.80")
    }

    // Budgets inside each other

    @Test
    fun `a budget for a main category knows what is planned in its subcategories`() = runTest {
        home.budget("100")
        home.rule("apples", "4", on = "2026-03-16", every = RecurrenceFrequency.WEEKLY, category = "fruit")
        home.rule("petrol", "30", on = "2026-03-16", category = "fuel")
        // On the 16th and the 23rd
        assertThat(reserve()).isEqualTo("92.00")
    }

    @Test
    fun `a budget for a subcategory is a part of the one for its main category`() = runTest {
        home.budget("300")
        home.budget("80", category = "fruit")
        assertThat(reserves()).containsExactly("fruit", "80.00", "food", "220.00")
        with(home.left(NOW).budgets.single { it.status.budget.id == "food" }) {
            assertAmount(inside, "80")
            assertThat(insideBudgets.map { it.budget.id }).containsExactly("fruit")
        }

        // Of the main category only 50 are left
        home.spend("250", "2026-03-10")
        assertThat(reserves()).containsExactly("fruit", "80.00", "food", "0.00")
        // The subcategory has used up its own
        home.spend("90", "2026-03-10", category = "fruit")
        home.budget("400")
        assertThat(reserves()).containsExactly("fruit", "0.00", "food", "60.00")
    }

    @Test
    fun `every budget is a part of the one for all spending`() = runTest {
        home.budget("1000", category = Budget.ALL_SPENDING)
        home.budget("300")
        home.budget("80", category = "fruit")
        home.budget("50", category = "fuel")
        home.spend("600", "2026-03-10", category = "rent")
        with(home.left(NOW)) {
            assertAmount(reserved, "400")
            assertThat(budgets.associate { it.status.budget.id to it.amount.toInt() })
                .containsExactly("fruit", 80, "food", 220, "fuel", 50, Budget.ALL_SPENDING, 50)
            val all = budgets.single { it.status.budget.isForAllSpending }
            assertAmount(all.inside, "350")
            assertThat(all.insideBudgets.map { it.budget.id }).containsExactly("food", "fuel")
        }
        // Only 200 are left of everything, but 350 are meant for food and fuel
        home.spend("200", "2026-03-10", category = "rent")
        assertAmount(home.left(NOW).reserved, "350")
    }

    @Test
    fun `everything that is planned uses up the budget for all spending`() = runTest {
        home.budget("1000", category = Budget.ALL_SPENDING)
        home.budget("300")
        home.rule("rent", "600", on = "2026-03-20")
        home.rule("market", "50", on = "2026-03-20", category = "food")
        with(home.left(NOW)) {
            assertAmount(plannedSum, "650")
            // 250 of them for food
            assertAmount(reserved, "350")
        }
    }

    @Test
    fun `budgets of different periods can be inside each other`() = runTest {
        payDayWithinTheMonth()
        home.budget("170", category = Budget.ALL_SPENDING)
        home.budget("70", period = BudgetPeriod.WEEK)
        // Sunday, a whole week, and two days: 70, 70 and 20. All spending has 10 a day, which is less
        assertThat(reserves()).containsExactly("food", "160.00", Budget.ALL_SPENDING, "0.00")
    }

    // Currencies

    @Test
    fun `budgets and what is planned in them can be in other currencies`() = runTest {
        home.wallet("trip", "100", currency = "EUR")
        home.wallet("old", "100", currency = "XXX")
        // 200 dollars
        home.budget("100", currency = "EUR")
        home.rule("market", "25", on = "2026-03-20", from = "trip", category = "food")
        home.rule("unknown", "25", on = "2026-03-20", from = "old", category = "food")
        home.spend("7", "2026-03-10", from = "old")
        with(home.left(NOW)) {
            assertAmount(reserved, "150")
            assertAmount(plannedSum, "50")
            assertThat(withoutRate.inBudgets).containsExactly("XXX")
        }
    }

    private companion object {
        /** A Sunday, ten days before pay day. */
        const val NOW = "2026-03-15T10:30"
    }
}
