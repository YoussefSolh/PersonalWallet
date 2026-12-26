package com.youssefsolh.personalwallet.domain.left

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.testutil.FixedTime
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** What credit cards take from what is left until pay day, which is the 25th. */
class LeftWithCardsTest {

    @get:Rule
    val time = FixedTime()

    private val home = Household(time)

    @Before
    fun setup() = home.wallet("bank", "1000")

    /** Such as "card 2026-03-20 80". */
    private fun LeftUntilPayDay.plans() = planned.map { planned ->
        val name = when (val source = planned.source) {
            is PlannedMoney.Source.Card -> source.card.id
            is PlannedMoney.Source.Rule -> source.rule.id
            is PlannedMoney.Source.Entry -> "entry"
            is PlannedMoney.Source.Debt -> source.debt.person
            is PlannedMoney.Source.Item -> source.item.name
        }
        "$name ${java.time.LocalDate.ofEpochDay(planned.days.first())} ${planned.amount.stripTrailingZeros().toPlainString()}"
    }

    @Test
    fun `a bill that is due before pay day is planned, and what comes on a later one is not`() = runTest {
        home.card("card", statement = 5, due = 20)
        home.spend("80", on = "2026-03-01", from = "card")
        home.spend("30", on = "2026-03-10", from = "card")
        with(home.left("2026-03-15T10:00")) {
            assertThat(money.toInt()).isEqualTo(1000)
            assertThat(plans()).containsExactly("card 2026-03-20 80")
            assertThat(amount.toInt()).isEqualTo(920)
            assertThat(wallets.map { it.wallet.id }).containsExactly("bank")
            assertThat(dueLater.map { it.id }).containsExactly("card")
        }
        // Once it is paid it is gone from both
        home.move("80", on = "2026-03-15", from = "bank", to = "card")
        with(home.left("2026-03-15T10:00")) {
            assertThat(planned).isEmpty()
            assertThat(amount.toInt()).isEqualTo(920)
        }
    }

    @Test
    fun `a bill that is overdue is still planned`() = runTest {
        home.card("card", statement = 5, due = 20)
        home.spend("80", on = "2026-02-01", from = "card")
        assertThat(home.left("2026-03-15T10:00").plans()).containsExactly("card 2026-02-20 80")
    }

    @Test
    fun `a bill that is still running has what is planned until it is made`() = runTest {
        home.card("card", statement = 16, due = 22)
        home.spend("10", on = "2026-03-10", from = "card")
        home.rule("music", "7", on = "2026-03-16", from = "card")
        home.rule("phone", "20", on = "2026-03-17", from = "card")
        with(home.left("2026-03-15T10:00")) {
            assertThat(plans()).containsExactly("card 2026-03-22 17")
            assertThat(amount.toInt()).isEqualTo(983)
        }
    }

    @Test
    fun `a payment that is planned already is not counted a second time`() = runTest {
        home.card("card", statement = 5, due = 20)
        home.spend("80", on = "2026-03-01", from = "card")
        home.transfer("autopay", "50", on = "2026-03-18", from = "bank", to = "card")
        assertThat(home.left("2026-03-15T10:00").plans()).containsExactly("autopay 2026-03-18 50", "card 2026-03-20 30").inOrder()
        home.move("30", on = "2026-03-19", from = "bank", to = "card")
        with(home.left("2026-03-15T10:00")) {
            assertThat(plans()).containsExactly("autopay 2026-03-18 50", "entry 2026-03-19 30").inOrder()
            assertThat(amount.toInt()).isEqualTo(920)
        }
    }

    @Test
    fun `a payment written down for after pay day comes too late for the bill`() = runTest {
        home.card("card", statement = 5, due = 20)
        home.spend("80", on = "2026-03-01", from = "card")
        home.move("80", on = "2026-03-27", from = "bank", to = "card")
        with(home.left("2026-03-15T10:00")) {
            assertThat(plans()).containsExactly("card 2026-03-20 80")
            assertThat(amount.toInt()).isEqualTo(920)
        }
    }

    @Test
    fun `without the days all that is owed counts, because nobody knows better`() = runTest {
        home.card("card", statement = null, due = null)
        home.card("other", statement = 5, due = null)
        home.spend("80", on = "2026-03-01", from = "card")
        home.spend("5", on = "2026-03-14", from = "other")
        with(home.left("2026-03-15T10:00")) {
            assertThat(plans()).containsExactly("card 2026-03-15 80", "other 2026-03-15 5")
            assertThat(planned.map { (it.source as PlannedMoney.Source.Card).bill }.distinct()).containsExactly(null)
        }
    }

    @Test
    fun `a credit on a card is no money to spend`() = runTest {
        home.card("card", statement = 5, due = 20)
        home.move("80", on = "2026-03-01", from = "bank", to = "card")
        with(home.left("2026-03-15T10:00")) {
            assertThat(amount.toInt()).isEqualTo(920)
            assertThat(planned).isEmpty()
            assertThat(dueLater).isEmpty()
        }
    }

    @Test
    fun `a card that is left out of the total is somebody else's bill`() = runTest {
        home.card("work", statement = 5, due = 20)
        home.change("work") { it.copy(isInTotal = false) }
        home.spend("80", on = "2026-03-01", from = "work")
        assertThat(home.left("2026-03-15T10:00").amount.toInt()).isEqualTo(1000)
    }

    @Test
    fun `a card in another currency counts at the saved rate, and without one it is named`() = runTest {
        home.card("euros", statement = 5, due = 20, currency = "EUR")
        home.spend("40", on = "2026-03-01", from = "euros")
        // 20 dollars bring 10 euros
        home.transfer("autopay", "20", on = "2026-03-18", from = "bank", to = "euros")
        with(home.left("2026-03-15T10:00")) {
            assertThat(plans()).containsExactly("autopay 2026-03-18 20", "euros 2026-03-20 30").inOrder()
            assertThat(amount.toInt()).isEqualTo(920)
        }
        home.card("points", statement = 5, due = 20, currency = "XXX")
        home.spend("40", on = "2026-03-01", from = "points")
        with(home.left("2026-03-15T10:00")) {
            assertThat(amount.toInt()).isEqualTo(920)
            assertThat(withoutRate.currencies).containsExactly("XXX")
        }
    }

    @Test
    fun `what the budgets have for the card is not counted twice`() = runTest {
        home.card("card", statement = 5, due = 20)
        home.budget("200")
        home.spend("50", on = "2026-03-02", from = "card")
        // 150 are left in the budget, and the 50 are on the bill
        assertThat(home.left("2026-03-15T10:00").amount.toInt()).isEqualTo(800)
    }

    @Test
    fun `a refund that comes regularly is nobody's pay`() = runTest {
        home.card("card", statement = 5, due = 20)
        home.rule("bonus", "10", on = "2026-03-20", type = TransactionType.INCOME, from = null, to = "card", category = "salary")
        assertThat(home.overview("2026-03-15T10:00").incomes).isEmpty()
    }

    @Test
    fun `the last of several instalments costs what it costs`() = runTest {
        home.rule("tv", "33.33", on = "2026-01-20", until = "2026-03-20") { copy(instalmentTotal = java.math.BigDecimal("100"), nextIndex = 1) }
        // February is still waiting
        assertThat(home.left("2026-03-15T10:00").plans()).containsExactly("tv 2026-02-20 66.67")
    }
}
