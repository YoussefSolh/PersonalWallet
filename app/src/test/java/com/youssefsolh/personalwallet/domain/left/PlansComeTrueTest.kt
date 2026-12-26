package com.youssefsolh.personalwallet.domain.left

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.BudgetPeriod
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.usecase.AddDueTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.AnswerBillUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.PersonDebtUseCase
import com.youssefsolh.personalwallet.domain.usecase.UndoDeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.WalletBalanceUpdater
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.testutil.FakeDailyWork
import com.youssefsolh.personalwallet.testutil.FixedTime
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal
import kotlin.random.Random

/**
 * What the number promises: when something that was planned really happens, the number stays the same. So
 * nothing is counted twice, not as a payment and in a budget, and nothing is forgotten.
 */
class PlansComeTrueTest {

    @get:Rule
    val time = FixedTime()

    private class App(home: Household) {
        private val store = home.store
        private val updater = WalletBalanceUpdater(store.walletRepository, store.currencyRepository)
        private val add = AddTransactionUseCase(store.transactionRepository, updater, store.runner, store.debitCards)
        val addDue = AddDueTransactionsUseCase(store.recurringRepository, store.walletRepository, add, store.runner, FakeDailyWork())
        val answerBill = AnswerBillUseCase(store.recurringRepository, store.walletRepository, add, store.runner)
        val debts = PersonDebtUseCase(
            store.personDebtRepository, store.transactionRepository, store.walletRepository, add,
            DeleteTransactionUseCase(store.transactionRepository, updater, store.runner),
            UndoDeleteTransactionUseCase(store.transactionRepository, updater, store.runner), store.runner
        )

        /** Says yes to every bill that waits, date by date. */
        suspend fun answerEverything(store: Household, now: Long) {
            for (rule in store.store.recurring.values.filter { it.asksFirst }) {
                rule.openDates(until = now).forEach { answerBill.add(rule.id, it.index, now).getOrThrow() }
            }
        }
    }

    @Test
    fun `rent that is added, a bill that is answered and a debt that is paid back change nothing`() = runTest {
        val home = Household(time)
        val app = App(home)
        home.wallet("bank", "2000")
        home.goal("holiday", "0")
        home.budget("900", category = Budget.ALL_SPENDING)
        home.budget("300", carriesOver = true, since = "2026-01-26")
        home.rule("rent", "600", on = "2026-03-15")
        home.rule("market", "80", on = "2026-02-10", category = "food", asksFirst = true)
        home.transfer("save", "100", "2026-03-15", from = "bank", to = "holiday")
        home.debt("Maya", "70", due = "2026-03-20")
        val now = time.at("2026-03-15T12:00")
        val before = home.left("2026-03-15T12:00")
        assertThat(before.planned).hasSize(4)

        assertThat(app.addDue(now).getOrThrow()).isEqualTo(2)
        assertThat(home.left("2026-03-15T12:00").amount.compareTo(before.amount)).isEqualTo(0)
        // For February and for March
        app.answerEverything(home, now)
        assertThat(home.left("2026-03-15T12:00").amount.compareTo(before.amount)).isEqualTo(0)
        app.debts.addPayment("Maya", BigDecimal("70"), now, walletId = "bank").getOrThrow()

        with(home.left("2026-03-15T12:00")) {
            assertThat(planned).isEmpty()
            assertThat(amount.compareTo(before.amount)).isEqualTo(0)
        }
    }

    @Test
    fun `a night changes nothing either, when the month ends with pay day`() = runTest {
        val home = Household(time)
        home.wallet("bank", "2000")
        home.budget("300")
        home.rule("rent", "600", on = "2026-03-16")
        home.spend("20", on = "2026-03-16")
        val amounts = listOf("2026-03-15T23:59", "2026-03-16T00:00", "2026-03-24T23:59").map { home.left(it).amount.toInt() }
        assertThat(amounts.distinct()).containsExactly(1100)
    }

    @Test
    fun `it is so for any plans`() = runTest {
        repeat(400) { seed ->
            val random = Random(seed)
            val home = Household(time, monthStart = random.nextInt(1, 32))
            val app = App(home)
            val now = "2026-0${random.nextInt(1, 10)}-${random.nextInt(10, 29)}T12:00"
            fun aDay(range: IntRange) = LocalDays.start(home.day(now) + range.random(random))
            fun anAmount(max: Int) = BigDecimal(random.nextInt(1, max * 100)).movePointLeft(2)

            home.wallet("bank", anAmount(3000).toPlainString())
            home.wallet("shop", "0", isInTotal = false)
            home.goal("holiday", "0")
            // Some people have never said when their card has to be paid
            fun aCardDay() = if (random.nextInt(6) == 0) null else random.nextInt(1, 32)
            home.card("card", aCardDay(), aCardDay())
            home.spend(anAmount(200).toPlainString(), on = now.dropLast(8) + "01", from = "card")
            if (random.nextBoolean()) home.payDaySettings.setPayDay(PayDay.DayOfMonth(random.nextInt(1, 32)))
            if (random.nextInt(4) == 0) home.payDaySettings.setPayDay(PayDay.EveryWeeks(2, home.day(now) - random.nextInt(14)))
            for (category in listOf(Budget.ALL_SPENDING, "food", "fruit", "fuel", "rent").filter { random.nextInt(3) > 0 }) {
                home.budgets[category] = Budget(
                    id = category, categoryId = category, amount = anAmount(500), currency = "USD", updatedAt = aDay(-70..0),
                    period = BudgetPeriod.entries.random(random), startDate = aDay(-20..20), carriesOver = random.nextBoolean()
                )
            }
            repeat(random.nextInt(1, 7)) { number ->
                home.rule(
                    id = "r$number", amount = anAmount(200).toPlainString(), on = "2026-01-01",
                    from = listOf("shop", "card", "card", "bank", "bank", "bank").random(random),
                    every = RecurrenceFrequency.entries.random(random), asksFirst = random.nextBoolean(),
                    category = listOf("food", "fruit", "bread", "fuel", "rent", "salary").random(random)
                ) { copy(startDate = aDay(-50..30)) }
            }
            home.transfer("save", "12.34", "2026-01-10", from = "bank", to = "holiday")
            home.store.recurring["save"] = home.store.recurring.getValue("save").copy(startDate = aDay(-3..3))
            home.transfer("autopay", anAmount(150).toPlainString(), "2026-01-10", from = "bank", to = "card")
            home.store.recurring["autopay"] = home.store.recurring.getValue("autopay").copy(startDate = aDay(-3..12))
            repeat(random.nextInt(0, 10)) { home.spend(anAmount(100).toPlainString(), on = now.dropLast(8) + "10", category = "fruit") }

            val before = home.left(now)
            val due = home.store.recurring.values.sumOf { it.openDates(until = time.at(now)).size }
            app.addDue(time.at(now)).getOrThrow()
            app.answerEverything(home, time.at(now))
            val after = home.left(now)

            assertWithMessage("seed $seed, $due dates booked, $now").that(after.amount.compareTo(before.amount)).isEqualTo(0)
            assertThat(before.amount).isAtMost(before.money)
            assertThat(home.store.recurring.values.none { it.isDue(time.at(now)) }).isTrue()
        }
    }
}
