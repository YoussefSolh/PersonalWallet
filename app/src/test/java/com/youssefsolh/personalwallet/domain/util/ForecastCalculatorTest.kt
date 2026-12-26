package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.left.Household
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.Forecast
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.usecase.AddDueTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.AnswerBillUseCase
import com.youssefsolh.personalwallet.domain.usecase.WalletBalanceUpdater
import com.youssefsolh.personalwallet.testutil.FakeDailyWork
import com.youssefsolh.personalwallet.testutil.FixedTime
import java.math.BigDecimal
import kotlin.random.Random
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

/** The next twelve months of somebody. It is Sunday, 15 March 2026, and months start on the 1st, unless a test says something else. */
class ForecastCalculatorTest {

    @get:Rule
    val time = FixedTime()

    private val home by lazy { Household(time, monthStart = 1).apply { wallet("bank", "1000") } }
    private val now = "2026-03-15T12:00"

    private suspend fun forecast() = home.forecast(now)

    private fun Forecast.balances() = months.map { it.balance.toPlainString().toBigDecimal().stripTrailingZeros().toPlainString() }

    @Test
    fun `without plans everything stays as it is, for the rest of this month and twelve more`() = runTest {
        with(forecast()) {
            assertThat(months).hasSize(13)
            assertThat(months.first().end).isEqualTo(time.at("2026-04-01") - 1)
            assertThat(months.last().end).isEqualTo(time.at("2027-04-01") - 1)
            assertThat(balances().distinct()).containsExactly("1000")
            assertThat(hasIncome).isFalse()
            // The first one of several
            assertThat(lowest).isEqualTo(months.first())
        }
    }

    @Test
    fun `months end where those of the user end`() = runTest {
        home.periodSettings.monthStartDay.value = 31
        with(forecast()) {
            assertThat(months.first().start).isEqualTo(time.at("2026-02-28"))
            assertThat(months.first().end).isEqualTo(time.at("2026-03-31") - 1)
            assertThat(months[1].end).isEqualTo(time.at("2026-04-30") - 1)
        }
    }

    @Test
    fun `a salary and the rent count in the months of their dates, waiting ones today`() = runTest {
        home.income("salary", "2000", on = "2026-01-25") { copy(nextIndex = 2) }
        home.rule("rent", "1500", on = "2026-01-01") { copy(nextIndex = 3) }
        // Two are waiting: for February and for March
        home.rule("power", "100", on = "2026-01-10", asksFirst = true) { copy(nextIndex = 1) }
        with(forecast()) {
            assertThat(balance).isEquivalentAccordingToCompareTo(BigDecimal(1000))
            assertThat(months[0].income).isEquivalentAccordingToCompareTo(BigDecimal(2000))
            assertThat(months[0].planned).isEquivalentAccordingToCompareTo(BigDecimal(200))
            assertThat(balances().take(3)).containsExactly("2800", "3200", "3600").inOrder()
            assertThat(balances().last()).isEqualTo("7600")
            assertThat(hasIncome).isTrue()
        }
    }

    @Test
    fun `what is paused, has ended or has lost its wallet does not count`() = runTest {
        home.rule("paused", "10", on = "2026-03-20") { copy(isPaused = true) }
        home.rule("ended", "20", on = "2026-01-01", until = "2026-03-01") { copy(nextIndex = 3) }
        home.rule("lost", "40", on = "2026-03-20", from = "gone")
        home.rule("until June", "80", on = "2026-04-01", until = "2026-06-30")
        assertThat(forecast().balances().take(6)).containsExactly("1000", "920", "840", "760", "760", "760").inOrder()
    }

    @Test
    fun `instalments end, and the last one takes what rounding has left over`() = runTest {
        home.wallet("card", "-33.33")
        home.change("card") { it.copy(kind = WalletKind.CARD) }
        // The first of three is in the balance of the card
        home.rule("phone", "33.33", on = "2026-03-10", from = "card", until = "2026-05-10") {
            copy(nextIndex = 1, instalmentTotal = BigDecimal("100.00"))
        }
        // The bill is paid out of the bank, which changes nothing about the sum
        home.transfer("bill", "33.33", on = "2026-04-05", from = "bank", to = "card")
        with(forecast()) {
            assertThat(balance).isEquivalentAccordingToCompareTo(BigDecimal("966.67"))
            assertThat(balances().take(4)).containsExactly("966.67", "933.34", "900", "900").inOrder()
            assertThat(balances().last()).isEqualTo("900")
        }
    }

    @Test
    fun `the bill of a card is what is owed on it, and does not count twice, before it is paid and after`() = runTest {
        home.card("card", statement = 5, due = 20)
        home.spend("80", on = "2026-03-01", from = "card")
        home.spend("30", on = "2026-03-10", from = "card")
        val before = forecast()
        assertThat(before.balances().distinct()).containsExactly("890")
        home.move("80", on = "2026-03-15", from = "bank", to = "card")
        assertThat(forecast().balances()).isEqualTo(before.balances())
        // Written down for the due day of the next one
        home.move("30", on = "2026-04-20", from = "bank", to = "card")
        assertThat(forecast().balances()).isEqualTo(before.balances())
    }

    @Test
    fun `a transfer counts only when it leaves the wallets in the total, and saving is none of those`() = runTest {
        home.goal("holiday", "500")
        home.wallet("shop", "9999", isInTotal = false)
        home.transfer("save", "100", on = "2026-03-20", from = "bank", to = "holiday")
        home.transfer("to the shop", "10", on = "2026-03-20", from = "bank", to = "shop")
        home.transfer("my pay", "30", on = "2026-04-20", from = "shop", to = "bank")
        home.rule("shop rent", "700", on = "2026-03-20", from = "shop")
        with(forecast()) {
            assertThat(balance).isEquivalentAccordingToCompareTo(BigDecimal(1500))
            assertThat(balances().take(3)).containsExactly("1490", "1510", "1530").inOrder()
            assertThat(notCounted.map { it.id }).containsExactly("shop")
            assertThat(hasIncome).isTrue()
        }
    }

    @Test
    fun `what is written down for later counts in its month and not today`() = runTest {
        home.wallet("euros", "50", currency = "EUR")
        home.spend("300", on = "2026-05-02")
        home.earn("40", on = "2026-03-15T23:00")
        home.move("20", on = "2026-04-10", from = "bank", to = "euros", arrived = "10")
        // After all twelve months
        home.spend("5", on = "2027-06-01")
        with(forecast()) {
            // One dollar is half a euro
            assertThat(balance).isEquivalentAccordingToCompareTo(BigDecimal("1140"))
            assertThat(balances().take(3)).containsExactly("1140", "1140", "840").inOrder()
            assertThat(balances().last()).isEqualTo("840")
        }
    }

    @Test
    fun `debts count on their due date, except what should have come back by now`() = runTest {
        home.debt("Maya", "70", due = "2026-03-01")
        home.debt("Sam", "20", due = "2026-05-20")
        home.debt("Lea", "10", due = null)
        home.debt("Tom", "300", due = "2026-04-02", direction = DebtDirection.LENT)
        home.debt("Eva", "5000", due = "2026-03-14", direction = DebtDirection.LENT)
        assertThat(forecast().balances().take(3)).containsExactly("930", "1230", "1210").inOrder()
    }

    @Test
    fun `currencies are converted, and one without a rate is named`() = runTest {
        home.wallet("euros", "50", currency = "EUR")
        home.wallet("points", "7", currency = "XXX")
        home.rule("rent", "10", on = "2026-03-20", from = "euros")
        home.rule("points rent", "10", on = "2026-03-20", from = "points")
        with(forecast()) {
            assertThat(balance).isEquivalentAccordingToCompareTo(BigDecimal(1100))
            assertThat(balances().first()).isEqualTo("1080")
            assertThat(withoutRate).containsExactly("XXX")
        }
    }

    // Everyday spending

    /** 90, 150 and 60 in the last three full months, and other amounts around them. */
    private fun spendAlways() {
        home.spend("999", on = "2025-11-30T23:59")
        home.spend("90", on = "2025-12-01")
        home.spend("100", on = "2026-01-10")
        home.spend("50", on = "2026-01-31T23:59")
        home.spend("60", on = "2026-02-28T23:59")
        home.spend("777", on = "2026-03-01")
        home.change("bank") { it.copy(balance = BigDecimal("1000")) }
    }

    @Test
    fun `everyday spending is the average of three full months, and of this month only the days to come`() = runTest {
        spendAlways()
        with(forecast()) {
            assertThat(estimate!!.perMonth).isEqualTo(BigDecimal("100.00"))
            assertThat(estimate!!.start).isEqualTo(time.at("2025-12-01"))
            assertThat(estimate!!.end).isEqualTo(time.at("2026-03-01") - 1)
            // 16 of 31 days
            assertThat(months[0].estimated).isEqualTo(BigDecimal("51.61"))
            assertThat(balances().take(3)).containsExactly("948.39", "848.39", "748.39").inOrder()
            assertThat(lowest).isEqualTo(months.last())
        }
    }

    @Test
    fun `it can be turned off and is still told`() = runTest {
        spendAlways()
        home.forecastSettings.setEstimateCounted(false)
        with(forecast()) {
            assertThat(estimate!!.perMonth).isEqualTo(BigDecimal("100.00"))
            assertThat(isEstimateCounted).isFalse()
            assertThat(balances().distinct()).containsExactly("1000")
        }
    }

    @Test
    fun `whoever has just begun gets an average of their full months, or none`() = runTest {
        home.spend("500", on = "2026-01-20")
        assertThat(home.forecast("2026-02-15T12:00").estimate).isNull()
        home.spend("80", on = "2026-02-10")
        // January was not a whole one
        with(forecast().estimate!!) {
            assertThat(perMonth).isEqualTo(BigDecimal("80.00"))
            assertThat(start).isEqualTo(time.at("2026-02-01"))
        }
        // With a history, months in which nothing was spent count as well
        home.earn("1", on = "2025-06-01")
        assertThat(forecast().estimate!!.perMonth).isEqualTo(BigDecimal("193.33"))
    }

    @Test
    fun `what recurring transactions have booked is not in the average, whatever has become of them`() = runTest {
        spendAlways()
        val before = forecast().estimate!!.perMonth
        home.rule("rent", "600", on = "2025-06-01") { copy(nextIndex = 12, isPaused = true) }
        home.rule("water", "30", on = "2025-06-05T08:00", asksFirst = true) { copy(description = "", nextIndex = 11, isPaused = true) }
        fun booked(id: String, amount: String, on: String, description: String) {
            home.spend(amount, on, category = "rent")
            val spent = home.store.transactions.values.last()
            home.store.transactions[spent.id] = spent.copy(description = description)
            assertThat(spent.id).isNotEqualTo(id)
        }
        // By its name, with an amount of its own, by its amount, and by its date alone
        booked("a", "600", "2026-01-01", "rent")
        booked("b", "580", "2026-02-03", "Rent ")
        booked("c", "30", "2026-01-07", "")
        booked("d", "44.10", "2026-02-05T08:00", "")
        assertThat(forecast().estimate!!.perMonth).isEqualTo(before)
        // Something else in the same category
        booked("e", "300", "2026-02-06", "Paint")
        assertThat(forecast().estimate!!.perMonth).isEqualTo(before + BigDecimal("100.00"))
    }

    @Test
    fun `the rest of a purchase in instalments that was paid at once is not in the average either`() = runTest {
        spendAlways()
        val before = forecast().estimate!!.perMonth
        home.rule("phone", "100", on = "2025-12-10T10:00", until = "2026-11-10") {
            copy(description = "", nextIndex = 12, instalmentTotal = BigDecimal("1200.05"))
        }
        // The second instalment, and then all of the rest on some other day
        for ((amount, day) in listOf("100" to "2026-01-10T10:00", "1000.05" to "2026-02-17")) {
            home.spend(amount, on = day, category = "rent")
            val spent = home.store.transactions.values.last()
            home.store.transactions[spent.id] = spent.copy(description = "")
        }
        assertThat(forecast().estimate!!.perMonth).isEqualTo(before)
    }

    @Test
    fun `spending from wallets outside the total is not in the average`() = runTest {
        home.earn("1", on = "2025-06-01")
        home.wallet("shop", "9999", isInTotal = false)
        home.spend("3000", on = "2026-02-02", from = "shop")
        home.spend("30", on = "2026-02-02")
        assertThat(forecast().estimate!!.perMonth).isEqualTo(BigDecimal("10.00"))
    }

    // Nothing twice, nothing forgotten

    @Test
    fun `booking what is due changes nothing about the months to come`() = runTest {
        repeat(200) { seed ->
            val random = Random(seed)
            val home = Household(time, monthStart = random.nextInt(1, 32)).apply { forecastSettings.setEstimateCounted(false) }
            val store = home.store
            val add = AddTransactionUseCase(store.transactionRepository, WalletBalanceUpdater(store.walletRepository, store.currencyRepository), store.runner, store.debitCards)
            val addDue = AddDueTransactionsUseCase(store.recurringRepository, store.walletRepository, add, store.runner, FakeDailyWork())
            val answer = AnswerBillUseCase(store.recurringRepository, store.walletRepository, add, store.runner)
            home.wallet("bank", "1000")
            home.wallet("shop", "1000", isInTotal = false)
            home.goal("holiday", "0")
            repeat(random.nextInt(1, 6)) { number ->
                val type = TransactionType.entries.random(random)
                home.rule(
                    "r$number", amount = "${random.nextInt(1, 90)}.${random.nextInt(10, 99)}", on = "2026-01-01", type = type,
                    from = listOf("bank", "shop").random(random),
                    to = if (type == TransactionType.EXPENSE) null else "holiday".takeIf { type == TransactionType.TRANSFER } ?: "bank",
                    every = RecurrenceFrequency.entries.random(random), asksFirst = random.nextBoolean()
                ) { copy(startDate = time.at(now) + random.nextLong(-60, 30) * LocalDays.DAY_MILLIS) }
            }
            val before = home.forecast(now)
            addDue(time.at(now)).getOrThrow()
            for (rule in store.recurring.values.filter { it.asksFirst }) {
                rule.openDates(until = time.at(now)).forEach { answer.add(rule.id, it.index, time.at(now)).getOrThrow() }
            }
            assertWithMessage("seed $seed").that(home.forecast(now).balances()).isEqualTo(before.balances())
        }
    }

    @Test
    fun `without a wallet in the total there is nothing to say`() = runTest {
        home.change("bank") { it.copy(isInTotal = false) }
        assertThat(forecast().hasWallets).isFalse()
    }
}
