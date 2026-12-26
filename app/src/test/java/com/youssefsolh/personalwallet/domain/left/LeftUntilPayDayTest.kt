package com.youssefsolh.personalwallet.domain.left

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.testutil.FixedTime
import java.math.BigDecimal
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

/** How much can still be spent until pay day. What the budgets still have is in [BudgetReservesTest]. */
class LeftUntilPayDayTest {

    @get:Rule
    val time = FixedTime()

    /** Pay day is the 25th. */
    private val home = Household(time)

    private fun assertAmount(actual: BigDecimal, expected: String) =
        assertThat(actual.stripTrailingZeros()).isEqualTo(BigDecimal(expected).stripTrailingZeros())

    private val PlannedMoney.name: String
        get() = when (val it = source) {
            is PlannedMoney.Source.Rule -> it.rule.id
            is PlannedMoney.Source.Entry -> it.transaction.id
            is PlannedMoney.Source.Debt -> it.debt.person
            is PlannedMoney.Source.Card -> it.card.id
            is PlannedMoney.Source.Item -> it.item.name
        }

    /** The names of what is planned, in its order. */
    private val LeftUntilPayDay.plans get() = planned.map { it.name }

    // The sum

    @Test
    fun `it is what there is, less what is planned, less what the budgets still have`() = runTest {
        home.wallet("bank", "1000.00")
        home.wallet("cash", "50.00")
        home.rule("rent", "600.00", on = "2026-03-20")
        home.budget("200.00")
        home.spend("120.00", "2026-03-10")

        with(home.left("2026-03-15T10:30")) {
            assertAmount(money, "930")
            assertAmount(plannedSum, "600")
            assertAmount(reserved, "80")
            assertAmount(amount, "250")
            assertThat(lastDay).isEqualTo(home.day("2026-03-24"))
            // From the 15th to the 24th
            assertThat(days).isEqualTo(10)
            assertAmount(perDay!!, "25")
            assertThat(withoutRate.isEmpty).isTrue()
        }
    }

    @Test
    fun `savings goals and wallets that are not in the total do not count, and are named`() = runTest {
        home.wallet("bank", "1000")
        home.wallet("credit card", "-250")
        home.wallet("shop", "9000", isInTotal = false)
        home.goal("holiday", "700")
        home.goal("empty goal", "0")
        with(home.left("2026-03-15")) {
            assertAmount(amount, "750")
            assertThat(wallets.map { it.wallet.id }).containsExactly("bank", "credit card").inOrder()
            assertThat(notCounted.map { it.id }).containsExactly("shop", "holiday").inOrder()
        }
    }

    @Test
    fun `money that is not for every day does not count either, but what goes into it is planned`() = runTest {
        home.wallet("bank", "1000")
        home.wallet("savings", "5000")
        home.change("savings") { it.copy(isEveryday = false) }
        home.transfer("saving", "200", "2026-03-20", from = "bank", to = "savings")
        with(home.left("2026-03-15")) {
            assertAmount(money, "1000")
            assertAmount(plannedSum, "200")
            assertThat(notCounted.map { it.id }).containsExactly("savings")
        }
    }

    // What is planned

    @Test
    fun `what is due on pay day itself is paid from the new money`() = runTest {
        home.wallet("bank", "1000")
        home.rule("the day before", "100", on = "2026-03-24T23:30")
        home.rule("on pay day", "200", on = "2026-03-25T00:00")
        with(home.left("2026-03-15")) {
            assertThat(plans).containsExactly("the day before")
            assertAmount(amount, "900")
        }
        // Once pay day has come, it is about the next month
        home.store.recurring.remove("the day before")
        with(home.left("2026-03-25T09:00")) {
            assertThat(plans).containsExactly("on pay day")
            assertThat(days).isEqualTo(31)
        }
    }

    @Test
    fun `bills that are still waiting count with every date, those of last month too`() = runTest {
        home.wallet("bank", "1000")
        home.rule("power", "80", on = "2026-01-08", asksFirst = true)
        home.rule("rent", "400", on = "2026-03-15T18:00")
        with(home.left("2026-03-15T07:00")) {
            assertThat(plans).containsExactly("power", "rent").inOrder()
            assertThat(planned.first().days)
                .containsExactly(home.day("2026-01-08"), home.day("2026-02-08"), home.day("2026-03-08")).inOrder()
            assertAmount(planned.first().inDefault!!, "240")
            assertAmount(amount, "360")
        }
    }

    @Test
    fun `paused rules do not count, and those that end only up to their last day`() = runTest {
        home.wallet("bank", "1000")
        home.rule("paused", "10", on = "2026-03-20") { copy(isPaused = true) }
        home.rule("ended", "20", on = "2026-02-20", until = "2026-03-19") { copy(nextIndex = 1) }
        home.rule("last time", "40", on = "2026-02-20", until = "2026-03-20") { copy(nextIndex = 1) }
        home.rule("lessons", "80", on = "2026-03-16", every = RecurrenceFrequency.WEEKLY, until = "2026-03-22")
        with(home.left("2026-03-15")) {
            assertThat(plans).containsExactly("lessons", "last time").inOrder()
            assertAmount(plannedSum, "120")
        }
    }

    @Test
    fun `something weekly or daily counts as often as it comes`() = runTest {
        home.wallet("bank", "1000")
        home.rule("cleaning", "30", on = "2026-03-02", every = RecurrenceFrequency.WEEKLY) { copy(nextIndex = 2) }
        home.rule("lunch", "5", on = "2026-03-10", every = RecurrenceFrequency.DAILY) { copy(nextIndex = 6) }
        with(home.left("2026-03-15")) {
            // On the 16th and the 23rd, and on nine days from the 16th to the 24th
            assertThat(planned.associate { it.name to it.days.size }).containsExactly("cleaning", 2, "lunch", 9)
            assertAmount(plannedSum, "105")
        }
    }

    @Test
    fun `a transfer counts when it takes money out of what counts`() = runTest {
        home.wallet("bank", "1000")
        home.wallet("cash", "0")
        home.wallet("shop", "500", isInTotal = false)
        home.goal("holiday", "300")
        home.transfer("save", "100", "2026-03-20", from = "bank", to = "holiday")
        home.transfer("to the shop", "50", "2026-03-20", from = "bank", to = "shop")
        home.transfer("pocket money", "40", "2026-03-20", from = "bank", to = "cash")
        home.transfer("within the rest", "20", "2026-03-20", from = "shop", to = "holiday")
        home.transfer("from the shop", "70", "2026-03-20", from = "shop", to = "bank")
        with(home.left("2026-03-15")) {
            assertThat(plans).containsExactly("save", "to the shop")
            assertThat(expected.map { it.name }).containsExactly("from the shop")
            assertAmount(amount, "850")
        }
    }

    @Test
    fun `what another wallet pays does not count, and neither does a rule whose wallet is gone`() = runTest {
        home.wallet("bank", "1000")
        home.wallet("shop", "500", isInTotal = false)
        home.rule("shop rent", "300", on = "2026-03-20", from = "shop")
        home.rule("lost", "300", on = "2026-03-20", from = "deleted")
        home.transfer("lost saving", "300", "2026-03-20", from = "bank", to = "deleted")
        assertAmount(home.left("2026-03-15").amount, "1000")
    }

    @Test
    fun `debts count that the user has to pay back before pay day, with what is still open`() = runTest {
        home.wallet("bank", "1000")
        home.debt("Maya", "300", due = "2026-03-24")
        home.store.debtPayments["p"] = DebtPayment("p", "Maya", BigDecimal("120"), time.at("2026-03-01"))
        home.debt("Omar", "40", due = "2026-02-01")
        home.debt("on pay day", "500", due = "2026-03-25")
        home.debt("some day", "500", due = null)
        home.debt("paid back", "500", due = "2026-03-20")
        home.store.debtPayments["q"] = DebtPayment("q", "paid back", BigDecimal("500"), time.at("2026-03-01"))
        home.debt("Sam", "75", due = "2026-03-20", direction = DebtDirection.LENT)
        with(home.left("2026-03-15")) {
            assertThat(planned.associate { it.name to it.inDefault!!.toInt() }).containsExactly("Omar", 40, "Maya", 180)
            assertThat(expected.map { it.name }).containsExactly("Sam")
            assertAmount(amount, "780")
        }
    }

    @Test
    fun `money that should come in is named, and counts once it is there`() = runTest {
        home.wallet("bank", "100")
        home.rule("rent", "250", on = "2026-03-20")
        home.income("child benefit", "200", on = "2026-03-18")
        with(home.left("2026-03-15")) {
            assertThat(expected.map { it.name }).containsExactly("child benefit")
            assertAmount(amount, "-150")
            assertThat(perDay).isNull()
        }
        home.earn("200", "2026-03-18")
        home.store.recurring["child benefit"] = home.store.recurring.getValue("child benefit").copy(nextIndex = 1)
        with(home.left("2026-03-18T12:00")) {
            assertThat(expected).isEmpty()
            assertAmount(amount, "50")
        }
    }

    // What is written down for a later day

    @Test
    fun `what is written down for a later day has not happened yet`() = runTest {
        home.wallet("bank", "1000")
        home.wallet("cash", "20")
        home.goal("holiday", "0")
        home.earn("3200", on = "2026-03-25")
        home.earn("60", on = "2026-03-20")
        home.spend("90", on = "2026-03-20")
        home.spend("45", on = "2026-04-05")
        home.move("100", on = "2026-03-22", from = "bank", to = "holiday")
        home.move("30", on = "2026-03-22", from = "bank", to = "cash")
        with(home.left("2026-03-15T12:00")) {
            assertThat(wallets.map { it.amount.toInt() }).containsExactly(1000, 20).inOrder()
            assertThat(wallets.map { it.hasLaterEntries }).containsExactly(true, true)
            assertThat(planned.map { it.inDefault!!.toInt() }).containsExactly(90, 100).inOrder()
            assertThat(expected.map { it.inDefault!!.toInt() }).containsExactly(60)
            assertAmount(amount, "830")
        }
        // Today is not later, up to the last minute
        with(home.left("2026-03-22T00:00")) {
            assertThat(planned).isEmpty()
            assertAmount(amount, "890")
        }
    }

    // Two currencies

    @Test
    fun `other currencies count at the stored rate`() = runTest {
        home.wallet("bank", "1000")
        home.wallet("trip", "80", currency = "EUR")
        home.rule("train", "25", on = "2026-03-20", from = "trip")
        home.debt("Maya", "10", due = "2026-03-20", currency = "EUR")
        with(home.left("2026-03-15")) {
            assertAmount(money, "1160")
            assertThat(planned.associate { it.name to it.inDefault!!.toInt() }).containsExactly("train", 50, "Maya", 20)
            assertThat(planned.map { it.unit.symbol }.distinct()).containsExactly("EUR")
            assertAmount(amount, "1090")
        }
    }

    @Test
    fun `what has no rate is in no number, and is named`() = runTest {
        home.wallet("bank", "1000")
        home.wallet("old", "5000", currency = "XXX")
        home.rule("old rent", "700", on = "2026-03-20", from = "old")
        home.debt("Maya", "10", due = "2026-03-20", currency = "ZZZ")
        with(home.left("2026-03-15")) {
            assertAmount(amount, "1000")
            assertThat(planned).isEmpty()
            assertThat(withoutRate.wallets.map { it.id }).containsExactly("old")
            assertThat(withoutRate.planned.map { it.name }).containsExactly("old rent", "Maya")
            assertThat(withoutRate.currencies).containsExactly("XXX", "ZZZ").inOrder()
        }
        assertThat(home.overview("2026-03-15").hasPlans).isTrue()
    }

    // How long it has to last

    @Test
    fun `at the end of a month and in a leap year the days are those of the calendar`() = runTest {
        home.wallet("bank", "290")
        home.payDaySettings.setPayDay(PayDay.DayOfMonth(31))
        home.rule("on the last day", "10", on = "2028-01-31") { copy(nextIndex = 1) }
        with(home.left("2028-02-01T08:00")) {
            assertThat(lastDay).isEqualTo(home.day("2028-02-28"))
            assertThat(days).isEqualTo(28)
            // 31 January comes again on 29 February, and that is pay day
            assertThat(planned).isEmpty()
        }
        with(home.left("2027-12-31T08:00")) {
            assertThat(lastDay).isEqualTo(home.day("2028-01-30"))
            assertThat(days).isEqualTo(31)
        }
    }

    @Test
    fun `the change to summer time makes no difference`() = runTest {
        time.moveTo("Asia/Beirut")
        home.wallet("bank", "1000")
        home.payDaySettings.setPayDay(PayDay.DayOfMonth(30))
        // Midnight does not exist on the 29th
        home.rule("on the day of the change", "100", on = "2026-02-28T00:30") { copy(startDate = time.at("2026-03-29T01:00")) }
        home.rule("the day after", "200", on = "2026-03-30T00:00")
        with(home.left("2026-03-28T23:30")) {
            assertThat(days).isEqualTo(2)
            assertThat(plans).containsExactly("on the day of the change")
            assertAmount(perDay!!, "450")
        }
        assertThat(home.left("2026-03-29T01:00").days).isEqualTo(1)
    }

    @Test
    fun `on the day before pay day all of it is for today`() = runTest {
        home.wallet("bank", "70.50")
        with(home.left("2026-03-24T20:00")) {
            assertThat(days).isEqualTo(1)
            assertAmount(perDay!!, "70")
        }
    }

    @Test
    fun `while the pay is due and not there yet, nothing of the time after it counts`() = runTest {
        home.wallet("bank", "120")
        home.income("salary", "3200", on = "2026-03-25", asksFirst = true)
        home.payDaySettings.setPayDay(PayDay.Income("salary"))
        home.rule("phone", "20", on = "2026-03-24", asksFirst = true)
        home.rule("rent", "900", on = "2026-03-26")
        home.budget("300")
        with(home.left("2026-03-25T09:00")) {
            assertThat(isPayDue).isTrue()
            assertThat(payDay.income?.id).isEqualTo("salary")
            assertThat(plans).containsExactly("phone")
            assertAmount(reserved, "0")
            assertAmount(amount, "100")
            assertThat(perDay).isNull()
        }
        home.earn("3200", "2026-03-25")
        home.store.recurring["salary"] = home.store.recurring.getValue("salary").copy(nextIndex = 1)
        with(home.left("2026-03-25T09:05")) {
            assertThat(isPayDue).isFalse()
            assertThat(lastDay).isEqualTo(home.day("2026-04-24"))
            // 3320 are there. The phone comes twice, on the 24th of each month
            assertAmount(amount, "2080")
        }
    }

    // How much that is a day

    private suspend fun perDay(balance: String, change: () -> Unit = {}): String? {
        home.wallet("bank", balance)
        change()
        return home.left("2026-03-15").perDay?.toPlainString()
    }

    @Test
    fun `the amount for a day is rounded down to something that is easy to remember`() = runTest {
        // Over ten days
        assertThat(perDay("234.70")).isEqualTo("23")
        assertThat(perDay("1239.99")).isEqualTo("123")
        assertThat(perDay("98765.43")).isEqualTo("9870")
        assertThat(perDay("12503450")).isEqualTo("1250000")
        assertThat(perDay("100")).isEqualTo("10")
        assertThat(perDay("99.99")).isEqualTo("9.90")
        assertThat(perDay("7.86")).isEqualTo("0.78")
        assertThat(perDay("0.40")).isEqualTo("0.04")
    }

    @Test
    fun `there is none when it would be nothing`() = runTest {
        assertThat(perDay("0.09")).isNull()
        assertThat(perDay("0")).isNull()
        assertThat(perDay("-5")).isNull()
    }

    @Test
    fun `a currency without decimals has none for a day either`() = runTest {
        home.store.addCurrency("USD", "1", isDefault = true, decimals = 0)
        assertThat(perDay("78")).isEqualTo("7")
        assertThat(perDay("9")).isNull()
        assertThat(perDay("23456")).isEqualTo("2340")
    }

    // When Home has something to tell, and when it asks

    @Test
    fun `without plans and budgets there is nothing to tell`() = runTest {
        home.wallet("bank", "1000")
        home.rule("after pay day", "10", on = "2026-03-25")
        home.income("before it", "10", on = "2026-03-20")
        with(home.overview("2026-03-15")) {
            assertThat(isCardShown).isFalse()
            // The page can still show it
            assertAmount(left!!.amount, "1000")
        }
        home.rule("before pay day", "10", on = "2026-03-24")
        assertThat(home.overview("2026-03-15").isCardShown).isTrue()

        home.store.recurring.clear()
        home.budget("100")
        assertThat(home.overview("2026-03-15").isCardShown).isTrue()
        home.payDaySettings.setOnHome(false)
        assertThat(home.overview("2026-03-15").isCardShown).isFalse()
    }

    @Test
    fun `there is nothing to tell without a wallet that counts`() = runTest {
        home.budget("100")
        assertThat(home.overview("2026-03-15").isCardShown).isFalse()
        home.wallet("shop", "100", isInTotal = false)
        assertThat(home.overview("2026-03-15").isCardShown).isFalse()
        home.wallet("old", "100", currency = "XXX")
        assertThat(home.overview("2026-03-15").isCardShown).isFalse()
        home.wallet("bank", "100")
        assertThat(home.overview("2026-03-15").isCardShown).isTrue()
    }

    @Test
    fun `without a pay day nothing is guessed, and only somebody with plans is asked`() = runTest {
        home.periodSettings.monthStartDay.value = 1
        home.periodSettings.isMonthStartDayChosen.value = false
        home.wallet("bank", "1000")
        home.income("side job", "300", on = "2026-03-27", every = RecurrenceFrequency.WEEKLY)
        home.income("salary", "3200", on = "2026-03-25")
        home.income("interest", "3", on = "2026-03-20", every = RecurrenceFrequency.YEARLY)
        with(home.overview("2026-03-15")) {
            assertThat(left).isNull()
            assertThat(payDay).isNull()
            assertThat(isCardShown).isFalse()
        }
        // Within a month
        home.rule("rent", "600", on = "2026-04-14")
        with(home.overview("2026-03-15")) {
            assertThat(left).isNull()
            assertThat(isCardShown).isTrue()
            assertThat(incomes.map { it.rule.id }).containsExactly("salary", "side job").inOrder()
            assertThat(incomes.first().day).isEqualTo(home.day("2026-03-25"))
        }

        // Whoever has chosen when the month starts has answered already, also when it is the 1st
        home.periodSettings.setMonthStartDay(1)
        with(home.overview("2026-03-15")) {
            assertThat(payDay).isEqualTo(PayDay.MonthStart)
            assertThat(left!!.lastDay).isEqualTo(home.day("2026-03-31"))
        }
        home.payDaySettings.setPayDay(PayDay.Income("salary"))
        assertThat(home.left("2026-03-15").lastDay).isEqualTo(home.day("2026-03-24"))
    }

    @Test
    fun `when the pay is paused or deleted, the start of the month counts again, or it is asked`() = runTest {
        home.wallet("bank", "1000")
        home.budget("100")
        home.income("salary", "3200", on = "2026-03-20") { copy(isPaused = true) }
        home.payDaySettings.setPayDay(PayDay.Income("salary"))
        with(home.overview("2026-03-15")) {
            assertThat(payDay).isEqualTo(PayDay.MonthStart)
            assertThat(left!!.lastDay).isEqualTo(home.day("2026-03-24"))
        }
        home.periodSettings.isMonthStartDayChosen.value = false
        with(home.overview("2026-03-15")) {
            assertThat(left).isNull()
            assertThat(isCardShown).isTrue()
        }
        // It is still remembered, for when it goes on
        home.store.recurring["salary"] = home.store.recurring.getValue("salary").copy(isPaused = false)
        assertThat(home.left("2026-03-15").lastDay).isEqualTo(home.day("2026-03-19"))
    }

    @Test
    fun `what a business pays its owner can be the pay, too`() = runTest {
        home.wallet("bank", "1000")
        home.wallet("shop", "9000", isInTotal = false)
        home.transfer("my pay", "2000", "2026-03-20", from = "shop", to = "bank")
        home.transfer("to the shop", "10", "2026-03-20", from = "bank", to = "shop")
        with(home.overview("2026-03-15")) {
            assertThat(incomes.map { it.rule.id }).containsExactly("my pay")
        }
        home.payDaySettings.setPayDay(PayDay.Income("my pay"))
        assertThat(home.left("2026-03-15").lastDay).isEqualTo(home.day("2026-03-19"))
        // Something that goes out can't be the pay
        home.payDaySettings.setPayDay(PayDay.Income("to the shop"))
        assertThat(home.overview("2026-03-15").payDay).isEqualTo(PayDay.MonthStart)
    }
}
