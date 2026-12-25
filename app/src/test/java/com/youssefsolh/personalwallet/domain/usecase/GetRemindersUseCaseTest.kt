package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.Reminder
import com.youssefsolh.personalwallet.domain.model.ReminderSettings
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import io.mockk.mockk
import java.math.BigDecimal
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

/** What is mentioned on which day, and what is not. */
class GetRemindersUseCaseTest {

    @get:Rule
    val time = FixedTime("Europe/Berlin")

    private val store = InMemoryWalletStore()
    private val getReminders = GetRemindersUseCase(
        store.recurringRepository, store.personDebtRepository,
        ObserveCardUseCase(store.walletRepository, store.transactionRepository, store.recurringRepository, mockk())
    )
    private val wasAnythingEntered = WasAnythingEnteredUseCase(store.transactionRepository, store.recurringRepository)

    private fun bill(
        id: String,
        start: String,
        frequency: RecurrenceFrequency = RecurrenceFrequency.MONTHLY,
        change: RecurringTransaction.() -> RecurringTransaction = { this }
    ) {
        store.recurring[id] = RecurringTransaction(
            id = id, amount = BigDecimal.TEN, type = TransactionType.EXPENSE, description = id, categoryId = "c",
            fromWalletId = "bank", toWalletId = null, frequency = frequency, startDate = time.at(start), asksFirst = true
        ).change()
    }

    private fun debt(id: String, due: String?, paid: String? = null) {
        store.personDebts[id] = PersonDebt(
            id = id, person = id, direction = DebtDirection.LENT, amount = BigDecimal("50"), currency = "USD",
            date = time.at("2026-01-01"), dueDate = due?.let { time.at(it) }
        )
        if (paid != null) store.debtPayments[id] = DebtPayment(id, id, BigDecimal(paid), time.at("2026-02-01"))
    }

    private suspend fun reminders(
        now: String,
        lastRun: String?,
        settings: ReminderSettings = ReminderSettings()
    ): List<String> = getReminders(time.at(now), lastRun?.let { LocalDays.number(time.at(it)) }, settings).getOrThrow().map {
        when (it) {
            is Reminder.Bill -> "${it.rule.id} ${it.index} ${it.daysLeft}"
            is Reminder.Debt -> "${it.debt.debt.id} ${it.daysLeft}"
            is Reminder.CardBill -> "${it.card.id} ${it.amount.toPlainString()} ${it.daysLeft}"
        }
    }

    @Test
    fun `a bill is mentioned on its day, and not again the next day`() = runTest {
        bill("rent", "2026-03-15T18:00")
        assertThat(reminders("2026-03-14T09:00", lastRun = "2026-03-13")).isEmpty()
        assertThat(reminders("2026-03-15T09:00", lastRun = "2026-03-14")).containsExactly("rent 0 0")
        assertThat(reminders("2026-03-16T09:00", lastRun = "2026-03-15")).isEmpty()
        // It is still open when the next one comes: the old one has to be answered first
        assertThat(reminders("2026-04-15T09:00", lastRun = "2026-04-14")).containsExactly("rent 0 -31")
    }

    @Test
    fun `a bill can be announced some days before as well`() = runTest {
        val settings = ReminderSettings(daysBefore = 3)
        bill("rent", "2026-03-15T18:00")
        assertThat(reminders("2026-03-11T09:00", "2026-03-10", settings)).isEmpty()
        assertThat(reminders("2026-03-12T09:00", "2026-03-11", settings)).containsExactly("rent 0 3")
        assertThat(reminders("2026-03-13T09:00", "2026-03-12", settings)).isEmpty()
        assertThat(reminders("2026-03-15T09:00", "2026-03-14", settings)).containsExactly("rent 0 0")
    }

    @Test
    fun `days on which the phone was off are made up for, once`() = runTest {
        bill("rent", "2026-03-15T18:00")
        debt("Sam", "2026-03-16")
        assertThat(reminders("2026-03-20T09:00", lastRun = "2026-03-14")).containsExactly("rent 0 -5", "Sam -4").inOrder()
        assertThat(reminders("2026-03-20T15:00", lastRun = "2026-03-20")).isEmpty()
        // An announcement that is late is still true
        val settings = ReminderSettings(daysBefore = 7)
        bill("power", "2026-03-25T10:00")
        assertThat(reminders("2026-03-20T09:00", "2026-03-17", settings)).containsExactly("power 0 5")
    }

    @Test
    fun `the first time nothing old is dug out`() = runTest {
        bill("rent", "2026-03-01T18:00")
        bill("today", "2026-03-15T18:00")
        debt("Sam", "2025-12-01")
        assertThat(reminders("2026-03-15T09:00", lastRun = null)).containsExactly("today 0 0")
        // The same when the phone's clock had been in the future
        assertThat(reminders("2026-03-15T09:00", lastRun = "2031-01-01")).containsExactly("today 0 0")
    }

    @Test
    fun `entries that are added by themselves, paused bills and bills that ended are not mentioned`() = runTest {
        bill("salary", "2026-03-15T18:00") { copy(asksFirst = false) }
        bill("paused", "2026-03-15T18:00") { copy(isPaused = true) }
        bill("ended", "2026-02-15T18:00") { copy(nextIndex = 1, endDate = time.at("2026-03-14")) }
        bill("answered", "2026-03-15T18:00") { copy(nextIndex = 1) }
        assertThat(reminders("2026-03-15T09:00", lastRun = "2026-03-14")).isEmpty()
    }

    @Test
    fun `a debt is mentioned on its due date and once more when that has passed`() = runTest {
        debt("Sam", "2026-03-15T00:00")
        assertThat(reminders("2026-03-14T09:00", "2026-03-13")).isEmpty()
        assertThat(reminders("2026-03-15T09:00", "2026-03-14")).containsExactly("Sam 0")
        assertThat(reminders("2026-03-16T09:00", "2026-03-15")).containsExactly("Sam -1")
        assertThat(reminders("2026-03-17T09:00", "2026-03-16")).isEmpty()
        assertThat(reminders("2026-03-14T09:00", "2026-03-13", ReminderSettings(daysBefore = 1))).containsExactly("Sam 1")
    }

    @Test
    fun `a debt without a due date, or one that was paid back, is not mentioned`() = runTest {
        debt("no date", null)
        debt("paid", "2026-03-15", paid = "50")
        debt("half paid", "2026-03-15", paid = "20")
        assertThat(reminders("2026-03-15T09:00", "2026-03-14")).containsExactly("half paid 0")
    }

    @Test
    fun `each kind can be switched off`() = runTest {
        bill("rent", "2026-03-15T18:00")
        debt("Sam", "2026-03-15")
        assertThat(reminders("2026-03-15T09:00", "2026-03-14", ReminderSettings(bills = false))).containsExactly("Sam 0")
        assertThat(reminders("2026-03-15T09:00", "2026-03-14", ReminderSettings(debts = false))).containsExactly("rent 0 0")
    }

    @Test
    fun `the change of the clocks does not move a day`() = runTest {
        // The night to 29 March has 23 hours, the one to 25 October 25
        bill("spring", "2026-03-29T00:30")
        bill("autumn", "2026-10-25T23:30")
        assertThat(reminders("2026-03-28T09:00", "2026-03-27", ReminderSettings(daysBefore = 1))).containsExactly("spring 0 1")
        assertThat(reminders("2026-10-24T09:00", "2026-10-23", ReminderSettings(daysBefore = 1))).containsExactly("autumn 0 1")
        store.recurring.remove("spring")
        assertThat(reminders("2026-10-25T09:00", "2026-10-24")).containsExactly("autumn 0 0")
    }

    private fun entry(id: String, dated: String, typed: String = dated) {
        store.transactions[id] = Transaction(
            id = id, amount = BigDecimal.ONE, type = TransactionType.EXPENSE, description = "", categoryId = "c",
            fromWalletId = "bank", toWalletId = null, timestamp = time.at(dated), createdAt = time.at(typed)
        )
    }

    private fun card(statement: Int?, due: Int?, vararg entries: Pair<String, String>) {
        store.addWallet("card", "0")
        store.wallets["card"] = store.wallets.getValue("card").copy(kind = WalletKind.CARD, statementDay = statement, dueDay = due)
        entries.forEachIndexed { index, (date, amount) ->
            val isPayment = amount.startsWith("+")
            store.transactions["card$index"] = Transaction(
                id = "card$index", amount = BigDecimal(amount.removePrefix("+")), description = "", categoryId = "c",
                type = if (isPayment) TransactionType.TRANSFER else TransactionType.EXPENSE,
                fromWalletId = if (isPayment) "bank" else "card", toWalletId = "card".takeIf { isPayment }, timestamp = time.at(date)
            )
        }
    }

    @Test
    fun `the bill of a card is mentioned when it is due, and once more when it has passed`() = runTest {
        card(5, 20, "2026-03-01" to "80", "2026-03-10" to "30")
        assertThat(reminders("2026-03-19T09:00", "2026-03-18")).isEmpty()
        assertThat(reminders("2026-03-20T09:00", "2026-03-19")).containsExactly("card 80 0")
        assertThat(reminders("2026-03-21T09:00", "2026-03-20")).containsExactly("card 80 -1")
        assertThat(reminders("2026-03-22T09:00", "2026-03-21")).isEmpty()
        assertThat(reminders("2026-03-17T09:00", "2026-03-16", ReminderSettings(daysBefore = 3))).containsExactly("card 80 3")
        assertThat(reminders("2026-03-20T09:00", "2026-03-19", ReminderSettings(cards = false))).isEmpty()
        // What was open before is asked for as well
        assertThat(reminders("2026-04-20T09:00", "2026-04-19")).containsExactly("card 110 0")
    }

    @Test
    fun `a bill that is paid, or that is not made yet, is not mentioned`() = runTest {
        card(5, 20, "2026-03-01" to "80", "2026-03-06" to "30", "2026-03-12" to "+80")
        assertThat(reminders("2026-03-20T09:00", "2026-03-19")).isEmpty()
        assertThat(reminders("2026-04-04T09:00", "2026-04-03", ReminderSettings(daysBefore = 7))).isEmpty()
        card(5, null, "2026-03-01" to "80")
        assertThat(reminders("2026-03-20T09:00", "2026-03-19")).isEmpty()
        card(null, 20, "2026-03-01" to "80")
        assertThat(reminders("2026-03-20T09:00", "2026-03-19")).isEmpty()
    }

    @Test
    fun `a purchase in instalments was written down by the user`() = runTest {
        bill("tv", "2026-03-15T18:00") { copy(nextIndex = 1, asksFirst = false, instalmentTotal = BigDecimal("100")) }
        entry("tv", "2026-03-15T18:00", typed = "2026-03-15T18:00")
        assertThat(wasAnythingEntered(time.at("2026-03-15T20:00")).getOrThrow()).isTrue()
    }

    @Test
    fun `a day without an entry is recognised`() = runTest {
        val evening = time.at("2026-03-15T20:00")
        assertThat(wasAnythingEntered(evening).getOrThrow()).isFalse()
        entry("yesterday", "2026-03-14T23:59")
        entry("tomorrow", "2026-03-16T00:00", typed = "2026-03-14T10:00")
        assertThat(wasAnythingEntered(evening).getOrThrow()).isFalse()
        entry("today", "2026-03-15T00:00")
        assertThat(wasAnythingEntered(evening).getOrThrow()).isTrue()
    }

    @Test
    fun `writing down yesterday's dinner today counts, what the app added does not`() = runTest {
        val evening = time.at("2026-03-15T20:00")
        bill("rent", "2026-01-15T18:00") { copy(nextIndex = 3, asksFirst = false) }
        entry("rent", "2026-03-15T18:00", typed = "2026-03-15T09:00")
        entry("caught up", "2026-02-15T18:00", typed = "2026-03-15T09:00")
        assertThat(wasAnythingEntered(evening).getOrThrow()).isFalse()
        entry("dinner", "2026-03-14T19:00", typed = "2026-03-15T08:00")
        assertThat(wasAnythingEntered(evening).getOrThrow()).isTrue()
    }

    @Test
    fun `a bill that was answered today was written down by the user`() = runTest {
        bill("power", "2026-03-15T18:00") { copy(nextIndex = 1) }
        entry("power", "2026-03-15T18:00", typed = "2026-03-15T09:00")
        assertThat(wasAnythingEntered(time.at("2026-03-15T20:00")).getOrThrow()).isTrue()
    }
}
