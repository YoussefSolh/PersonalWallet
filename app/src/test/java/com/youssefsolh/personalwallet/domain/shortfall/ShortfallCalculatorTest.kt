package com.youssefsolh.personalwallet.domain.shortfall

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.left.Household
import com.youssefsolh.personalwallet.domain.left.PlannedMoney
import com.youssefsolh.personalwallet.domain.model.AccountType
import com.youssefsolh.personalwallet.domain.model.DailyWorkTimes
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.planned.PlannedItem
import com.youssefsolh.personalwallet.domain.shortfall.Shortfall.Level
import com.youssefsolh.personalwallet.domain.usecase.AddDueTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.AnswerBillUseCase
import com.youssefsolh.personalwallet.domain.usecase.WalletBalanceUpdater
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.testutil.FakeDailyWork
import com.youssefsolh.personalwallet.testutil.FixedTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import kotlin.random.Random

/** Who is warned that money runs short, and who is not. It is 20 March 2026 unless a test says something else. */
class ShortfallCalculatorTest {

    @get:Rule
    val time = FixedTime()

    private val home by lazy { Household(time) }
    private val now = "2026-03-20T10:00"

    private suspend fun shortfalls(at: String = now) = home.shortfalls(at)

    /** Like "bank ZERO 2026-04-01 -200". */
    private fun Shortfall.told() = "${subject.id.substringAfter('/')} $level ${LocalDate.ofEpochDay(day)} -${missing.stripTrailingZeros().toPlainString()}"

    private suspend fun told(at: String = now) = shortfalls(at).map { it.told() }

    private fun account(id: String, balance: String, currency: String = "USD") {
        home.wallet(id, balance, currency)
        home.change(id) { it.copy(accountType = AccountType.BANK) }
    }

    private fun cash(id: String, balance: String, currency: String = "USD") {
        home.wallet(id, balance, currency)
        home.change(id) { it.copy(accountType = AccountType.CASH) }
    }

    private fun item(day: String, amount: String, isIncome: Boolean = false, wallet: String? = "bank", currency: String = "USD") =
        PlannedItem("circle/$day", home.day(day), BigDecimal(amount), isIncome, currency, wallet, "Friends", destination = "circle")

    // One account

    @Test
    fun `the rent is more than there is`() = runTest {
        account("bank", "800")
        home.rule("rent", "1000", on = "2026-04-01")
        home.rule("phone", "30", on = "2026-03-28")
        with(shortfalls().single()) {
            assertThat(told()).isEqualTo("bank ZERO 2026-04-01 -230")
            assertThat(balance).isEquivalentAccordingToCompareTo(BigDecimal(800))
            assertThat(steps.map { "${LocalDate.ofEpochDay(it.day)} ${it.change} ${it.balance}" })
                .containsExactly("2026-03-28 -30 770", "2026-04-01 -1000 -230").inOrder()
            assertThat((causes.single().planned.source as PlannedMoney.Source.Rule).rule.id).isEqualTo("rent")
            assertThat(isAbout).isFalse()
            assertThat(isDoubtful).isFalse()
            assertThat(worst).isNull()
        }
    }

    @Test
    fun `nobody is warned when the salary comes first, on the same day, or when it is just enough`() = runTest {
        account("bank", "100")
        home.rule("rent", "1000", on = "2026-04-01T00:01")
        home.income("salary", "900", on = "2026-04-01T23:00")
        assertThat(told()).isEmpty()
        home.income("salary", "2000", on = "2026-03-31")
        assertThat(told()).isEmpty()
        home.income("salary", "2000", on = "2026-04-02")
        assertThat(told()).containsExactly("bank ZERO 2026-04-01 -900")
    }

    @Test
    fun `without plans there is nothing to warn of, however little there is`() = runTest {
        account("bank", "3")
        home.spend("2", "2026-03-19")
        assertThat(told()).isEmpty()
    }

    @Test
    fun `it looks 35 days ahead and no further`() = runTest {
        account("bank", "10")
        home.rule("on the last day", "20", on = "2026-04-24")
        assertThat(told()).containsExactly("bank ZERO 2026-04-24 -10")
        assertThat(told("2026-03-19T10:00")).isEmpty()
    }

    @Test
    fun `more is missing some days later`() = runTest {
        account("bank", "100")
        home.rule("rent", "150", on = "2026-04-01")
        home.rule("insurance", "300", on = "2026-04-03")
        home.income("salary", "2000", on = "2026-04-10")
        home.rule("holiday", "1000", on = "2026-04-12", from = "bank")
        with(shortfalls().single()) {
            assertThat(told()).isEqualTo("bank ZERO 2026-04-01 -50")
            assertThat(worst).isEqualTo(Shortfall.Missing(home.day("2026-04-03"), BigDecimal(350)))
            assertThat(steps).hasSize(2)
        }
    }

    @Test
    fun `an account that is below zero already falls no further, but it can after the next salary`() = runTest {
        account("bank", "-50")
        home.rule("rent", "1000", on = "2026-04-01")
        assertThat(told()).isEmpty()
        home.income("salary", "1040", on = "2026-03-31")
        assertThat(told()).containsExactly("bank ZERO 2026-04-01 -10")
    }

    @Test
    fun `less than the user wants to have, and below zero is worse`() = runTest {
        account("bank", "500")
        home.change("bank") { it.copy(lowBalance = BigDecimal(200)) }
        home.rule("rent", "400", on = "2026-04-01")
        assertThat(told()).containsExactly("bank LOW 2026-04-01 -100")
        home.rule("insurance", "150", on = "2026-04-05")
        assertThat(told()).containsExactly("bank ZERO 2026-04-05 -50")
        home.change("bank") { it.copy(balance = BigDecimal(150)) }
        home.store.recurring.remove("insurance")
        // It is low already, and the phone has told that
        assertThat(told()).containsExactly("bank ZERO 2026-04-01 -250")
    }

    @Test
    fun `a wallet in which nobody has entered anything yet says nothing`() = runTest {
        account("bank", "0")
        home.rule("rent", "400", on = "2026-04-01")
        assertThat(told()).isEmpty()
        home.change("bank") { it.copy(openingBalance = BigDecimal(100)) }
        assertThat(told()).containsExactly("bank ZERO 2026-04-01 -400")
    }

    @Test
    fun `what is paused, has ended or can't be booked does not count`() = runTest {
        account("bank", "10")
        home.rule("paused", "20", on = "2026-03-25") { copy(isPaused = true) }
        home.rule("ended", "20", on = "2026-01-01", until = "2026-03-01") { copy(nextIndex = 3) }
        home.rule("lost", "20", on = "2026-03-25", type = TransactionType.TRANSFER, to = "gone")
        account("odd", "0", "XXX")
        home.transfer("no rate", "20", "2026-03-25", from = "bank", to = "odd")
        assertThat(told()).isEmpty()
    }

    @Test
    fun `the last instalment costs what is left of the price`() = runTest {
        account("bank", "66.67")
        home.rule("sofa", "33.33", on = "2026-01-25", until = "2026-03-25") { copy(nextIndex = 2, instalmentTotal = BigDecimal("133.33")) }
        assertThat(told()).isEmpty()
        home.change("bank") { it.copy(balance = BigDecimal("66.67")) }
        home.rule("sofa", "33.33", on = "2026-01-25", until = "2026-03-25") { copy(nextIndex = 2, instalmentTotal = BigDecimal("133.35")) }
        assertThat(told()).containsExactly("bank ZERO 2026-03-25 -0.02")
    }

    // What waits, was paid early, or cost something else

    @Test
    fun `a bill that waits counts for a week, and only its last date`() = runTest {
        account("bank", "100")
        home.rule("cleaner", "60", on = "2026-02-10", every = RecurrenceFrequency.WEEKLY, until = "2026-03-17", asksFirst = true)
        assertThat(told()).isEmpty()
        home.change("bank") { it.copy(balance = BigDecimal(50)) }
        assertThat(told()).containsExactly("bank ZERO 2026-03-20 -10")
        assertThat(told("2026-03-24T10:00")).containsExactly("bank ZERO 2026-03-24 -10")
        assertThat(told("2026-03-25T10:00")).isEmpty()
    }

    @Test
    fun `a salary that waits for its answer counts for a week as well`() = runTest {
        account("bank", "100")
        home.income("salary", "2000", on = "2026-03-15", asksFirst = true)
        home.rule("rent", "1000", on = "2026-04-01")
        assertThat(told()).isEmpty()
        assertThat(told("2026-03-22T10:00")).isEmpty()
        assertThat(told("2026-03-23T10:00")).containsExactly("bank ZERO 2026-04-01 -900")
    }

    @Test
    fun `a bill that is paid early, skipped or paid with another amount counts once`() = runTest {
        account("bank", "1000")
        home.rule("rent", "600", on = "2026-04-01", asksFirst = true)
        home.rule("car", "500", on = "2026-04-05", asksFirst = true)
        assertThat(told()).containsExactly("bank ZERO 2026-04-05 -100")
        val (_, answer) = booking()
        answer.add("rent", 0, time.at("2026-03-25T10:00")).getOrThrow()
        assertThat(told("2026-03-25T11:00")).containsExactly("bank ZERO 2026-04-05 -100")
        answer.add("car", 0, time.at("2026-03-26T10:00"), amount = BigDecimal(390)).getOrThrow()
        // The rent of May is not in sight yet
        assertThat(told("2026-03-26T11:00")).isEmpty()
        assertThat(told("2026-03-27T11:00")).containsExactly("bank ZERO 2026-05-01 -590")
    }

    @Test
    fun `an amount that was changed counts from the next date on`() = runTest {
        account("bank", "1000")
        home.rule("rent", "990", on = "2026-04-01")
        assertThat(told()).isEmpty()
        home.rule("rent", "1050", on = "2026-04-01")
        assertThat(told()).containsExactly("bank ZERO 2026-04-01 -50")
    }

    @Test
    fun `what is written down for a later day has not happened yet`() = runTest {
        account("bank", "500")
        home.spend("700", "2026-03-27")
        with(shortfalls().single()) {
            assertThat(told()).isEqualTo("bank ZERO 2026-03-27 -200")
            assertThat(balance).isEquivalentAccordingToCompareTo(BigDecimal(500))
        }
        home.earn("300", "2026-03-26")
        assertThat(told()).isEmpty()
    }

    @Test
    fun `what the app has added this morning is told of today`() = runTest {
        account("bank", "900")
        home.rule("rent", "1000", on = "2026-03-20")
        val (addDue) = booking()
        addDue(time.at("2026-03-20T07:00")).getOrThrow()
        assertThat(told()).containsExactly("bank ZERO 2026-03-20 -100")
        assertThat(told("2026-03-21T10:00")).isEmpty()
    }

    @Test
    fun `the rent of a day on which the phone was off is told of on the day it is added`() = runTest {
        account("bank", "900")
        home.rule("rent", "1000", on = "2026-03-17")
        booking().first(time.at("2026-03-20T07:00")).getOrThrow()
        assertThat(told()).containsExactly("bank ZERO 2026-03-20 -100")
    }

    @Test
    fun `after three months without the app nobody can say anything`() = runTest {
        account("bank", "10")
        home.rule("rent", "1000", on = "2026-03-21")
        home.dailyWork.save(DailyWorkTimes(last = time.at("2025-12-01")))
        assertThat(told()).isEmpty()
        home.dailyWork.save(DailyWorkTimes(last = time.at("2026-03-19")))
        assertThat(told()).hasSize(1)
    }

    @Test
    fun `nothing found is only good news when something could be said about every account`() = runTest {
        account("bank", "1000")
        assertThat(home.outlook(now).isAllClear).isTrue()
        account("overdrawn", "-5")
        cash("cash", "-1")
        account("new", "0")
        account("quiet", "0")
        home.rule("rent", "400", on = "2026-04-01", from = "new")
        with(home.outlook(now)) {
            assertThat(shortfalls).isEmpty()
            assertThat(belowZero.map { it.id }).containsExactly("overdrawn", "cash")
            assertThat(withoutBalance.map { it.id }).containsExactly("new")
            assertThat(isAllClear).isFalse()
        }
        home.dailyWork.save(DailyWorkTimes(last = time.at("2025-12-01")))
        assertThat(home.outlook(now)).isEqualTo(ShortfallOutlook(isUnknown = true))
        assertThat(home.outlook(now).isAllClear).isFalse()
    }

    @Test
    fun `a card and a debt that no balance is known for are no good news`() = runTest {
        account("bank", "0")
        account("joint", "0")
        visa("740")
        home.debt("ana", "60", due = "2026-03-30")
        with(home.outlook(now)) {
            assertThat(shortfalls).isEmpty()
            assertThat(withoutBalance.map { it.id }).containsExactly("bank", "joint")
            assertThat(isAllClear).isFalse()
        }
    }

    @Test
    fun `what does not count is named`() = runTest {
        account("bank", "1000")
        cash("cash", "20")
        home.rule("cleaner", "50", on = "2026-03-25", from = "cash")
        home.rule("power", "10", on = "2026-01-10", asksFirst = true)
        home.debt("late", "5", due = "2026-02-01")
        home.debt("abroad", "5", due = "2026-03-30", currency = "XXX")
        home.debt("some day", "5", due = null)
        home.card("undated", statement = null, due = null)
        home.change("undated") { it.copy(balance = BigDecimal(-5)) }
        with(home.outlook(now)) {
            assertThat(shortfalls).isEmpty()
            assertThat(notEnough.map { it.id }).containsExactly("cash")
            assertThat(notCounted.map { planned ->
                when (val source = planned.source) {
                    is PlannedMoney.Source.Rule -> source.rule.id
                    is PlannedMoney.Source.Debt -> source.debt.person
                    is PlannedMoney.Source.Card -> source.card.id
                    else -> "else"
                }
            }).containsExactly("power", "late", "abroad", "undated")
        }
    }

    @Test
    fun `an account that only a later entry takes below zero is not below zero already`() = runTest {
        account("bank", "10")
        home.spend("20", "2026-03-25")
        assertThat(home.outlook(now).belowZero).isEmpty()
        assertThat(told()).hasSize(1)
    }

    // Several accounts

    @Test
    fun `a transfer between two accounts fills the one and empties the other`() = runTest {
        account("bank", "1000")
        account("joint", "50")
        home.rule("rent", "700", on = "2026-04-01", from = "joint")
        assertThat(told()).containsExactly("joint ZERO 2026-04-01 -650")
        home.transfer("household", "700", "2026-03-30", from = "bank", to = "joint")
        assertThat(told()).isEmpty()
        home.transfer("saving", "400", "2026-03-31", from = "bank", to = "joint")
        assertThat(told()).containsExactly("bank ZERO 2026-03-31 -100")
    }

    @Test
    fun `a transfer to an account in another currency arrives at the saved rate`() = runTest {
        account("bank", "1000")
        account("euros", "10", "EUR")
        home.rule("rent", "300", on = "2026-04-01", from = "euros")
        home.transfer("move", "500", "2026-03-31", from = "bank", to = "euros")
        with(shortfalls().single()) {
            assertThat(told()).isEqualTo("euros ZERO 2026-04-01 -40")
            assertThat(isAbout).isTrue()
        }
    }

    @Test
    fun `cash is not looked at by itself, unless it is all there is`() = runTest {
        cash("cash", "20")
        home.rule("cleaner", "50", on = "2026-03-25", from = "cash")
        assertThat(told()).containsExactly("cash ZERO 2026-03-25 -30")
        account("bank", "1000")
        assertThat(told()).isEmpty()
    }

    @Test
    fun `money that is not for every day is looked at when the user wants to know when it is low`() = runTest {
        account("bank", "1000")
        account("savings", "300")
        home.change("savings") { it.copy(isEveryday = false) }
        home.rule("tax", "400", on = "2026-03-30", from = "savings")
        assertThat(told()).isEmpty()
        home.change("savings") { it.copy(lowBalance = BigDecimal(100)) }
        assertThat(told()).containsExactly("savings ZERO 2026-03-30 -100")
    }

    @Test
    fun `a savings goal gives no more than it has`() = runTest {
        account("bank", "100")
        home.goal("holiday", "300")
        home.rule("flight", "350", on = "2026-04-01")
        home.transfer("from the goal", "250", "2026-03-31", from = "holiday", to = "bank")
        assertThat(told()).isEmpty()
        home.transfer("from the goal", "400", "2026-03-31", from = "holiday", to = "bank")
        assertThat(told()).containsExactly("bank ZERO 2026-04-01 -250")
    }

    // Cards, debts and what no account is named for

    private fun visa(owed: String, currency: String = "USD") {
        home.card("visa", statement = 5, due = 25, currency = currency)
        home.change("visa") { it.copy(balance = BigDecimal(owed).negate(), openingBalance = BigDecimal(owed).negate(), createdAt = time.at("2026-02-20")) }
    }

    @Test
    fun `the bill of a card is paid from the only account there is`() = runTest {
        account("bank", "700")
        visa("800")
        with(shortfalls().single()) {
            assertThat(told()).isEqualTo("bank ZERO 2026-03-25 -100")
            assertThat(causes.single().planned.source).isInstanceOf(PlannedMoney.Source.Card::class.java)
        }
    }

    @Test
    fun `with several accounts a card and a debt count against all of them together`() = runTest {
        account("bank", "700")
        cash("cash", "50")
        visa("740")
        assertThat(told()).isEmpty()
        home.debt("ana", "60", due = "2026-03-30")
        with(shortfalls().single()) {
            assertThat(subject).isInstanceOf(Shortfall.Subject.Everyday::class.java)
            assertThat(told()).isEqualTo("USD ZERO 2026-03-30 -50")
        }
        // The bank alone is short of less, and earlier: both are true
        home.rule("rent", "710", on = "2026-03-22")
        assertThat(told()).containsExactly("bank ZERO 2026-03-22 -10", "USD ZERO 2026-03-25 -700").inOrder()
    }

    @Test
    fun `nothing is said twice when it is the account that is short`() = runTest {
        account("bank", "100")
        cash("cash", "0")
        home.rule("rent", "150", on = "2026-04-01")
        assertThat(told()).containsExactly("bank ZERO 2026-04-01 -50")
    }

    @Test
    fun `a second time for the same account is not told of as something else`() = runTest {
        account("bank", "300")
        cash("cash", "100")
        home.rule("car", "320", on = "2026-03-25", every = RecurrenceFrequency.YEARLY)
        home.income("salary", "500", on = "2026-03-28")
        home.rule("rent", "900", on = "2026-04-05")
        assertThat(told()).containsExactly("bank ZERO 2026-03-25 -20")
        // The bill of a card in the same weeks is something else
        home.card("visa", statement = 1, due = 10)
        home.rule("flight", "700", on = "2026-03-30", from = "visa")
        assertThat(told()).containsExactly("bank ZERO 2026-03-25 -20", "USD ZERO 2026-04-05 -320").inOrder()
        home.store.recurring.remove("flight")
        // An account that is below zero already has been told of, and a bill that no account was named for has not
        home.store.recurring.remove("car")
        home.store.recurring.remove("salary")
        home.change("bank") { it.copy(balance = BigDecimal(-50)) }
        assertThat(told()).isEmpty()
        home.debt("ana", "500", due = "2026-04-02")
        assertThat(told()).containsExactly("USD ZERO 2026-04-02 -450")
    }

    @Test
    fun `a card that is paid by a recurring transfer is paid once`() = runTest {
        account("bank", "1000")
        visa("800")
        fun pay(amount: String, on: String) =
            home.rule("pay the card", amount, on, TransactionType.TRANSFER, to = "visa", category = "transfer", until = "2026-03-31")
        pay("800", on = "2026-03-24")
        assertThat(told()).isEmpty()
        // Two days late, and still for the same bill
        pay("800", on = "2026-03-27")
        assertThat(told()).isEmpty()
        pay("300", on = "2026-03-24")
        home.change("bank") { it.copy(balance = BigDecimal(700)) }
        assertThat(told()).containsExactly("bank ZERO 2026-03-25 -100")
    }

    @Test
    fun `what is planned to be bought with the card is on its next bill`() = runTest {
        account("bank", "100")
        home.card("visa", statement = 25, due = 10)
        home.rule("gym", "120", on = "2026-03-22", from = "visa")
        assertThat(told()).containsExactly("bank ZERO 2026-04-10 -20")
        // Bought after the bill is made, it is due in May
        home.rule("gym", "120", on = "2026-03-26", from = "visa")
        assertThat(told()).isEmpty()
    }

    @Test
    fun `a card without a due day, or one that is somebody else's, can't be counted`() = runTest {
        account("bank", "100")
        visa("800")
        home.change("visa") { it.copy(dueDay = null) }
        assertThat(told()).isEmpty()
        home.change("visa") { it.copy(dueDay = 25, isInTotal = false) }
        assertThat(told()).isEmpty()
    }

    @Test
    fun `bills of cards that nobody has written down as paid are not told of for ever`() = runTest {
        account("bank", "100")
        visa("800")
        assertThat(told("2026-04-01T10:00")).containsExactly("bank ZERO 2026-04-01 -700")
        assertThat(told("2026-04-02T10:00")).isEmpty()
    }

    @Test
    fun `a card in a currency without everyday money is paid from the main one, about`() = runTest {
        account("bank", "1000")
        visa("600", currency = "EUR")
        with(shortfalls().single()) {
            assertThat(told()).isEqualTo("bank ZERO 2026-03-25 -200")
            assertThat(isAbout).isTrue()
        }
    }

    @Test
    fun `money in another currency pays no bill`() = runTest {
        account("bank", "10")
        account("euros", "9000", "EUR")
        home.debt("ana", "100", due = "2026-03-30")
        assertThat(told()).containsExactly("bank ZERO 2026-03-30 -90")
    }

    @Test
    fun `what others owe does not count and is named, and a debt without a day does not count`() = runTest {
        account("bank", "100")
        home.rule("rent", "150", on = "2026-04-01")
        home.debt("omar", "80", due = "2026-03-30", direction = DebtDirection.LENT)
        home.debt("late", "80", due = "2026-04-02", direction = DebtDirection.LENT)
        home.debt("ana", "80", due = null)
        home.debt("long ago", "80", due = "2026-02-01")
        with(shortfalls().single()) {
            assertThat(told()).isEqualTo("bank ZERO 2026-04-01 -50")
            assertThat(notCounted.map { (it.source as PlannedMoney.Source.Debt).debt.person }).containsExactly("omar")
        }
    }

    @Test
    fun `what another part of the app has planned counts like the rest`() = runTest {
        account("bank", "100")
        home.items = listOf(item("2026-03-28", "150"))
        assertThat(told()).containsExactly("bank ZERO 2026-03-28 -50")
        home.items += item("2026-03-27", "500", isIncome = true, wallet = null)
        assertThat(told()).isEmpty()
        // It counts in the two other places as well
        assertThat(home.forecast(now).months.first().balance).isEquivalentAccordingToCompareTo(BigDecimal(100))
        assertThat(home.forecast(now).months[1].planned).isEquivalentAccordingToCompareTo(BigDecimal(150))
        assertThat(home.left(now).plannedSum).isEquivalentAccordingToCompareTo(BigDecimal.ZERO)
        assertThat(home.left("2026-03-25T10:00").plannedSum).isEquivalentAccordingToCompareTo(BigDecimal(150))
        assertThat(home.left("2026-03-25T10:00").expected).hasSize(1)
    }

    // Income that is in no plan

    @Test
    fun `a salary that is entered by hand every month makes it doubtful`() = runTest {
        account("bank", "3000")
        home.earn("2000", "2026-01-26")
        home.earn("2000", "2026-02-25")
        home.change("bank") { it.copy(balance = BigDecimal(100)) }
        home.rule("rent", "1000", on = "2026-04-01")
        assertThat(shortfalls().single().isDoubtful).isTrue()
        // It would have come by now
        assertThat(shortfalls("2026-03-28T10:00").single().isDoubtful).isFalse()
        // Only one of the two was in time or large enough
        home.rule("rent", "2150", on = "2026-04-01")
        assertThat(shortfalls().single().isDoubtful).isFalse()
    }

    @Test
    fun `a salary that is planned comes only as planned`() = runTest {
        account("bank", "3000")
        home.income("t0", "2000", on = "2026-01-26") { copy(nextIndex = 3) }
        home.earn("2000", "2026-01-26")
        home.earn("2000", "2026-02-26")
        home.store.transactions.values.toList().forEach { home.store.transactions[it.id] = it.copy(description = "t0") }
        home.change("bank") { it.copy(balance = BigDecimal(100)) }
        home.rule("rent", "1000", on = "2026-04-01")
        assertThat(shortfalls().single().isDoubtful).isFalse()
    }

    // Calendars

    @Test
    fun `month ends, a leap year and a clock that is changed`() = runTest {
        time.moveTo("Europe/Berlin")
        account("bank", "100")
        home.rule("rent", "150", on = "2028-01-31") { copy(nextIndex = 1) }
        assertThat(told("2028-02-10T10:00")).containsExactly("bank ZERO 2028-02-29 -50")
        home.rule("rent", "150", on = "2026-01-29T02:30") { copy(nextIndex = 2) }
        assertThat(told("2026-03-20T10:00")).containsExactly("bank ZERO 2026-03-29 -50")
    }

    @Test
    fun `currencies without decimals and with three`() = runTest {
        home.store.addCurrency("JPY", "150", decimals = 0)
        home.store.addCurrency("KWD", "0.3", decimals = 3)
        account("yen", "1000", "JPY")
        account("dinar", "1.000", "KWD")
        home.rule("a", "1001", on = "2026-04-01", from = "yen")
        home.rule("b", "1.001", on = "2026-04-01", from = "dinar")
        assertThat(told()).containsExactly("dinar ZERO 2026-04-01 -0.001", "yen ZERO 2026-04-01 -1").inOrder()
    }

    // Many lives

    private fun booking(of: Household = home): Pair<AddDueTransactionsUseCase, AnswerBillUseCase> {
        val store = of.store
        val add = AddTransactionUseCase(store.transactionRepository, WalletBalanceUpdater(store.walletRepository, store.currencyRepository), store.runner, store.debitCards)
        return AddDueTransactionsUseCase(store.recurringRepository, store.walletRepository, add, store.runner, FakeDailyWork()) to
            AnswerBillUseCase(store.recurringRepository, store.walletRepository, add, store.runner)
    }

    /**
     * The plans of made-up people. First the app says what will happen. Then all of it happens, booked by the app itself day by
     * day, and each account falls below zero exactly on the day that was named, by the amount that was named, or not at all.
     */
    @Test
    fun `what was said comes true, and what was not said does not happen`() = runTest {
        var warned = 0
        var calm = 0
        for (seed in 0 until 400) {
            val random = Random(seed)
            val home = Household(time)
            val accounts = listOf("bank", "joint", "euros").take(random.nextInt(1, 4))
            accounts.forEach { home.wallet(it, "${random.nextInt(1, 1500)}.${random.nextInt(10, 99)}", if (it == "euros") "EUR" else "USD") }
            home.goal("goal", "0")
            val start = home.day(now) + random.nextInt(0, 400)
            fun moment(day: Long) = LocalDays.start(day) + 9 * 3_600_000L
            repeat(random.nextInt(1, 8)) { number ->
                val type = listOf(TransactionType.EXPENSE, TransactionType.EXPENSE, TransactionType.INCOME, TransactionType.TRANSFER).random(random)
                val from = accounts.random(random)
                home.rule(
                    "r$number", "${random.nextInt(1, 900)}.${random.nextInt(10, 99)}", on = "2026-01-01", type = type, from = from,
                    to = when (type) {
                        TransactionType.EXPENSE -> null
                        TransactionType.INCOME -> from
                        TransactionType.TRANSFER -> (accounts + "goal").filter { it != from }.random(random)
                    },
                    every = RecurrenceFrequency.entries.random(random), asksFirst = random.nextBoolean()
                ) { copy(startDate = moment(start + random.nextInt(-50, 40))) }
            }
            val said = home.observeShortfalls { moment(start) }.first().filter { it.subject is Shortfall.Subject.Account }
                .associate { it.subject.id.substringAfter('/') to (it.day to it.missing.stripTrailingZeros()) }

            val (addDue, answer) = booking(home)
            val happened = mutableMapOf<String, Pair<Long, BigDecimal>>()
            var before = accounts.associateWith { home.store.balanceOf(it) }
            for (day in start..start + ShortfallCalculator.DAYS_AHEAD) {
                addDue(moment(day)).getOrThrow()
                for (rule in home.store.recurring.values.toList().filter { it.asksFirst }) {
                    val open = rule.openDates(until = moment(day))
                    // Of what has passed, the last one is paid when it is not long ago. What is due today is paid as well
                    val passed = open.lastOrNull { LocalDays.number(it.value) < day }
                    open.forEach { date ->
                        val due = LocalDays.number(date.value)
                        val isCounted = due == day || date == passed && due >= day - ShortfallCalculator.WAITS
                        if (isCounted) answer.add(rule.id, date.index, moment(day)).getOrThrow() else answer.skip(rule.id, date.index, moment(day)).getOrThrow()
                    }
                }
                val after = accounts.associateWith { home.store.balanceOf(it) }
                accounts.filter { it !in happened && before.getValue(it).signum() >= 0 && after.getValue(it).signum() < 0 }
                    .forEach { happened[it] = day to after.getValue(it).negate().stripTrailingZeros() }
                before = after
            }
            assertWithMessage("seed $seed, from $start: ${home.store.recurring.values}").that(said).isEqualTo(happened)
            if (said.isEmpty()) calm++ else warned++
        }
        assertThat(warned).isAtLeast(50)
        assertThat(calm).isAtLeast(50)
    }

    /**
     * Good news is only given when a calculation of its own, as somebody would do it with a calendar and a pencil, finds nothing below zero and
     * nothing that can't be counted. It knows nothing of the rules by which the app warns.
     */
    @Test
    fun `an all-clear is only given when nothing is below zero and nothing is unknown`() = runTest {
        var clear = 0
        var notClear = 0
        val reasons = mutableMapOf<String, Int>()
        for (seed in 0 until 1500) {
            val random = Random(seed)
            val home = Household(time)
            val today = LocalDate.of(2026, 3, 20).plusDays(random.nextLong(400))
            val end = today.plusDays(ShortfallCalculator.DAYS_AHEAD)
            fun text(day: LocalDate) = "${day}T08:00"
            fun any(from: Int, to: Int) = today.plusDays(random.nextLong(from.toLong(), to + 1L))
            fun amount() = BigDecimal(random.nextInt(1, 400))
            val problems = mutableSetOf<String>()

            // The money. A payment without an account comes out of all that is for every day in its currency
            val start = mutableMapOf<String, BigDecimal>()
            val currencyOf = mutableMapOf<String, String>()
            val forEveryDay = mutableSetOf<String>()
            repeat(random.nextInt(1, 5)) { number ->
                val id = "w$number"
                val balance = listOf(0, 0, random.nextInt(1, 3000), random.nextInt(1, 6000), if (random.nextInt(12) == 0) -20 else 500).random(random)
                val currency = listOf("USD", "USD", "EUR", "XXX").random(random)
                home.wallet(id, "$balance", currency, isInTotal = random.nextInt(8) > 0)
                home.change(id) {
                    it.copy(
                        openingBalance = it.balance, isEveryday = random.nextInt(6) > 0, lowBalance = BigDecimal(10).takeIf { random.nextInt(8) == 0 },
                        accountType = listOf(AccountType.BANK, AccountType.CASH, AccountType.SAVINGS_ACCOUNT, null).random(random)
                    )
                }
                val wallet = home.store.wallets.getValue(id)
                start[id] = wallet.balance
                currencyOf[id] = currency
                if (wallet.isEveryday && wallet.isInTotal) forEveryDay += id
                if (balance < 0) problems += "below zero"
            }
            val ids = start.keys.toList()
            val changes = mutableListOf<Triple<LocalDate, String, BigDecimal>>()

            /** What is due and has no account. One dollar is half a euro, and nobody knows the worth of XXX. */
            fun payFromAny(due: LocalDate, amount: BigDecimal, currency: String) {
                if (due > end) return
                if (due < today.minusDays(ShortfallCalculator.WAITS)) { problems += "long overdue"; return }
                val pots = forEveryDay.map { currencyOf.getValue(it) }
                val pot = currency.takeIf { it in pots } ?: "USD".takeIf { it in pots }
                val inPot = when {
                    pot == currency -> amount
                    pot == null || currency == "XXX" -> { problems += "no money for it"; return }
                    else -> amount * BigDecimal(2)
                }
                changes += Triple(maxOf(due, today), "any $pot", inPot.negate())
            }

            repeat(random.nextInt(0, 4)) { number ->
                val wallet = ids.random(random)
                val (first, amount) = any(0, 40) to amount()
                val isLoan = random.nextInt(3) == 0
                val isIncome = !isLoan && random.nextInt(3) == 0
                val steps = listOf(RecurrenceFrequency.WEEKLY to 7L, RecurrenceFrequency.DAILY to 1L, RecurrenceFrequency.MONTHLY to 0L)
                val (every, days) = if (isLoan) steps.last() else steps.random(random)
                home.rule(
                    "r$number", "$amount", text(first), if (isIncome) TransactionType.INCOME else TransactionType.EXPENSE, from = wallet, to = wallet.takeIf { isIncome },
                    every = every, category = if (isLoan) "loan_repaid" else "rent", asksFirst = isLoan || random.nextBoolean()
                )
                generateSequence(0L) { it + 1 }.map { if (days == 0L) first.plusMonths(it) else first.plusDays(it * days) }.takeWhile { it <= end }
                    .forEach { changes += Triple(it, wallet, if (isIncome) amount else amount.negate()) }
            }
            repeat(random.nextInt(0, 3)) { number ->
                val (due, amount, currency) = Triple(any(-20, 45), amount(), listOf("USD", "USD", "EUR", "XXX").random(random))
                home.debt("d$number", "$amount", due = text(due), currency = currency)
                payFromAny(due, amount, currency)
            }
            // The groups of friends who save together
            repeat(random.nextInt(0, 2)) { number ->
                val (day, amount, wallet) = Triple(any(-20, 45), amount(), ids.random(random).takeIf { random.nextBoolean() })
                val currency = currencyOf[wallet] ?: "USD"
                home.items += PlannedItem("c$number", LocalDays.number(time.at(text(day))), amount, false, currency, wallet, "c$number", destination = "circle")
                if (wallet == null) payFromAny(day, amount, currency)
                else if (day < today.minusDays(ShortfallCalculator.WAITS)) problems += "long overdue"
                else if (day <= end) changes += Triple(maxOf(day, today), wallet, amount.negate())
            }
            if (random.nextInt(3) == 0) {
                val (owed, added) = amount() to today.minusDays(random.nextLong(0, 25))
                val (statement, dueDay) = random.nextInt(1, 29) to random.nextInt(1, 29)
                val currency = listOf("USD", "EUR").random(random)
                val isDated = random.nextInt(5) > 0
                home.card("visa", statement, dueDay.takeIf { isDated }, currency)
                home.change("visa") { it.copy(balance = owed.negate(), openingBalance = owed.negate(), createdAt = time.at(text(added))) }
                val closing = generateSequence(added) { it.plusDays(1) }.first { it.dayOfMonth == statement }
                val due = generateSequence(closing.plusDays(1)) { it.plusDays(1) }.first { it.dayOfMonth == dueDay }
                if (isDated) payFromAny(due, owed, currency) else problems += "a card without a day"
            }

            for (day in generateSequence(today) { it.plusDays(1) }.takeWhile { it <= end }) {
                fun changed(where: (String) -> Boolean) = changes.filter { it.first <= day && where(it.second) }.sumOf { it.third }
                if (ids.any { id -> (start.getValue(id) + changed { it == id }).signum() < 0 }) problems += "an account"
                forEveryDay.groupBy { currencyOf.getValue(it) }.forEach { (currency, together) ->
                    if ((together.sumOf { start.getValue(it) } + changed { it in together || it == "any $currency" }).signum() < 0) problems += "all together"
                }
            }
            val outlook = home.outlook(text(today).replace("T08", "T10"))
            if (outlook.isAllClear) clear++ else notClear++
            problems.forEach { reasons.merge(it, 1, Int::plus) }
            assertWithMessage("seed $seed, $today: an all-clear although $problems, with $start, $changes").that(outlook.isAllClear && problems.isNotEmpty()).isFalse()
            // Without a reason it is one, but for an account that only gets low
            if (problems.isEmpty() && outlook.shortfalls.none { it.level == Level.LOW }) assertWithMessage("seed $seed, $today: $outlook").that(outlook.isAllClear).isTrue()
        }
        assertThat(clear).isAtLeast(100)
        assertThat(notClear).isAtLeast(100)
        assertThat(reasons.keys).containsExactly("below zero", "long overdue", "no money for it", "a card without a day", "an account", "all together")
        assertThat(reasons.values.min()).isAtLeast(10)
    }
}
