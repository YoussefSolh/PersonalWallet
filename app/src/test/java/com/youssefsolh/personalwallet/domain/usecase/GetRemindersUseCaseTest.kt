package com.youssefsolh.personalwallet.domain.usecase

import kotlinx.coroutines.flow.first
import com.youssefsolh.personalwallet.domain.model.AlertKind
import com.youssefsolh.personalwallet.domain.model.CardReminderPlan
import com.youssefsolh.personalwallet.domain.model.NewBill
import com.youssefsolh.personalwallet.testutil.FakeAlertStore
import com.youssefsolh.personalwallet.testutil.FakeCircles
import com.youssefsolh.personalwallet.testutil.FakeReminderStore
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.Reminder
import com.youssefsolh.personalwallet.domain.model.ReminderSettings
import com.youssefsolh.personalwallet.domain.model.SavingsCircle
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
    private val settings = FakeReminderStore()
    private val alerts = FakeAlertStore()
    private val cardReminders = CardRemindersUseCase(
        ObserveCardUseCase(store.walletRepository, store.transactionRepository, store.recurringRepository, mockk()),
        store.transactionRepository, settings, alerts
    )
    private val circles = FakeCircles()
    private val getReminders = GetRemindersUseCase(
        store.recurringRepository, store.personDebtRepository,
        cardReminders, circles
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
    ): List<String> = this.settings.update { settings }.let { getReminders(time.at(now), lastRun?.let { LocalDays.number(time.at(it)) }, settings) }.getOrThrow().map {
        when (it) {
            is Reminder.Bill -> "${it.rule.id} ${it.index} ${it.daysLeft}"
            is Reminder.Debt -> "${it.debt.debt.id} ${it.daysLeft}"
            is Reminder.Circle -> "${it.news.kind} ${it.news.round} ${it.daysLeft}"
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
                fromWalletId = if (isPayment) "bank" else "card", toWalletId = "card".takeIf { isPayment }, timestamp = time.at(date), createdAt = time.at(date)
            )
        }
    }

    /** What the versions before the plans did with these settings. */
    private fun asBefore(daysBefore: Int = 0, cards: Boolean = true) =
        ReminderSettings(daysBefore = daysBefore, card = CardReminderPlan.asBefore(cards, daysBefore))

    @Test
    fun `whoever has chosen settings before is reminded of the bill of a card as before`() = runTest {
        card(5, 20, "2026-03-01" to "80", "2026-03-10" to "30")
        assertThat(reminders("2026-03-17T09:00", "2026-03-16", asBefore())).isEmpty()
        assertThat(reminders("2026-03-19T09:00", "2026-03-18", asBefore())).isEmpty()
        assertThat(reminders("2026-03-20T09:00", "2026-03-19", asBefore())).containsExactly("card 80 0")
        assertThat(reminders("2026-03-21T09:00", "2026-03-20", asBefore())).containsExactly("card 80 -1")
        assertThat(reminders("2026-03-22T09:00", "2026-03-21", asBefore())).isEmpty()
        assertThat(reminders("2026-03-17T09:00", "2026-03-16", asBefore(daysBefore = 3))).containsExactly("card 80 3")
        assertThat(reminders("2026-03-20T09:00", "2026-03-19", asBefore(cards = false))).isEmpty()
        // What was open before is asked for as well
        assertThat(reminders("2026-04-20T09:00", "2026-04-19")).containsExactly("card 110 0")
    }

    @Test
    fun `a bill that is paid, or that is not made yet, is not mentioned`() = runTest {
        card(5, 20, "2026-03-01" to "80", "2026-03-06" to "30", "2026-03-12" to "+80")
        assertThat(reminders("2026-03-20T09:00", "2026-03-19")).isEmpty()
        assertThat(reminders("2026-04-05T09:00", "2026-04-03", ReminderSettings(card = CardReminderPlan(newBill = NewBill.NOTIFY)))).isEmpty()
        card(5, null, "2026-03-01" to "80")
        assertThat(reminders("2026-03-20T09:00", "2026-03-19")).isEmpty()
        card(null, 20, "2026-03-01" to "80")
        assertThat(reminders("2026-03-20T09:00", "2026-03-19")).isEmpty()
    }

    @Test
    fun `whoever has changed nothing hears of it three days before as well`() = runTest {
        card(5, 20, "2026-03-01" to "80")
        assertThat(reminders("2026-03-06T09:00", "2026-03-05")).isEmpty()
        assertThat(reminders("2026-03-17T09:00", "2026-03-16")).containsExactly("card 80 3")
        assertThat(reminders("2026-03-18T09:00", "2026-03-17")).isEmpty()
        assertThat(reminders("2026-03-20T09:00", "2026-03-19")).containsExactly("card 80 0")
        // The phone was off for the first two
        assertThat(reminders("2026-03-22T09:00", "2026-03-16")).containsExactly("card 80 -2")
    }

    @Test
    fun `every day until it is paid, and then no more`() = runTest {
        card(5, 20, "2026-03-01" to "80")
        val daily = ReminderSettings(card = CardReminderPlan(untilPaid = true))
        assertThat(reminders("2026-03-25T09:00", "2026-03-24", daily)).containsExactly("card 80 -5")
        // Half of it is not all of it
        card(5, 20, "2026-03-01" to "80", "2026-03-25" to "+40")
        assertThat(reminders("2026-03-26T09:00", "2026-03-25", daily)).containsExactly("card 40 -6")
        card(5, 20, "2026-03-01" to "80", "2026-03-25" to "+40", "2026-03-26" to "+40")
        assertThat(reminders("2026-03-27T09:00", "2026-03-26", daily)).isEmpty()
    }

    private fun setPlan(text: String) {
        store.wallets["card"] = store.wallets.getValue("card").copy(cardReminders = text)
    }

    @Test
    fun `a card can have a plan of its own, and none for itself`() = runTest {
        card(5, 20, "2026-03-01" to "80")
        setPlan(CardReminderPlan(daysBefore = setOf(7)).toText())
        assertThat(reminders("2026-03-13T09:00", "2026-03-12")).containsExactly("card 80 7")
        assertThat(reminders("2026-03-20T09:00", "2026-03-19")).isEmpty()
        setPlan(CardReminderPlan(isOn = false).toText())
        assertThat(reminders("2026-03-21T09:00", "2026-03-20")).isEmpty()
        setPlan("not a plan")
        assertThat(reminders("2026-03-20T09:00", "2026-03-19")).containsExactly("card 80 0")
    }

    private fun answer(transactionId: String) = runTest {
        alerts.setAnswered(Reminder.CardBill.keyOf("card", LocalDays.number(time.at("2026-03-05"))), transactionId)
    }

    private suspend fun daysToldOf(from: Int, until: Int, settings: ReminderSettings) = (from..until).filter { day ->
        reminders("2026-03-${"%02d".format(day)}T09:00", "2026-03-${"%02d".format(day - 1)}", settings).isNotEmpty()
    }

    @Test
    fun `after less than the bill was paid, the rest is told of on the due day, and not before`() = runTest {
        card(5, 20, "2026-03-01" to "80", "2026-03-10" to "+30")
        val plan = ReminderSettings(card = CardReminderPlan(newBill = NewBill.NOTIFY, daysBefore = setOf(7, 3)))
        assertThat(daysToldOf(6, 31, plan)).containsExactly(6, 13, 17, 21).inOrder()
        answer("card1")
        assertThat(daysToldOf(6, 31, plan)).containsExactly(20)
        assertThat(reminders("2026-03-20T09:00", "2026-03-19", plan)).containsExactly("card 50 0")
        // The phone was off on that day
        assertThat(reminders("2026-03-22T09:00", "2026-03-19", plan)).containsExactly("card 50 -2")

        for (silent in listOf(CardReminderPlan(untilPaid = true, kind = AlertKind.IN_APP), CardReminderPlan(untilPaid = true, isOn = false))) {
            assertThat(daysToldOf(6, 31, ReminderSettings(card = silent))).isEmpty()
        }
    }

    @Test
    fun `every day until it is paid means the rest as well, from the due day on`() = runTest {
        card(5, 20, "2026-03-01" to "80", "2026-03-10" to "+30")
        answer("card1")
        val daily = ReminderSettings(card = CardReminderPlan(untilPaid = true))
        assertThat(daysToldOf(6, 31, daily)).containsExactlyElementsIn(20..31).inOrder()
        card(5, 20, "2026-03-01" to "80", "2026-03-10" to "+30", "2026-03-25" to "+50")
        assertThat(daysToldOf(26, 31, daily)).isEmpty()
    }

    @Test
    fun `a part that is paid on the due day or later is followed by one more reminder on the next day`() = runTest {
        for ((paidOn, told) in listOf(20 to listOf(20, 21), 24 to listOf(20, 25))) {
            card(5, 20, "2026-03-01" to "80", "2026-03-$paidOn" to "+30")
            answer("card1")
            assertThat(daysToldOf(18, 31, ReminderSettings())).containsExactlyElementsIn(told).inOrder()
        }
        // Written down late, with the day on which it was paid
        store.transactions["card1"] = store.transactions.getValue("card1").copy(timestamp = time.at("2026-03-18"), createdAt = time.at("2026-03-22"))
        assertThat(daysToldOf(21, 31, ReminderSettings())).containsExactly(23)
    }

    @Test
    fun `the rest is in the list although the bill was cleared there before`() = runTest {
        card(5, 20, "2026-03-01" to "80", "2026-03-17" to "+30")
        val now = { time.at("2026-03-17T18:00") }
        val before = cardReminders.observe(now).first().single()
        answer("card1")
        val rest = cardReminders.observe(now).first().single()
        assertThat(rest.day).isEqualTo(before.day)
        assertThat(rest.key).isNotEqualTo(before.key)
    }

    @Test
    fun `the rest stays in the list of the app until it is paid`() = runTest {
        card(5, 20, "2026-03-01" to "80", "2026-03-10" to "+30")
        answer("card1")
        suspend fun inApp(at: String) = cardReminders.observe { time.at(at) }.first().map { "${it.bill.amount.toPlainString()} ${it.bill.isRest}" }
        for (day in listOf("2026-03-11", "2026-03-20", "2026-03-29")) assertThat(inApp(day)).containsExactly("50 true")
        // The next payment makes it complete
        store.transactions["rest"] = store.transactions.getValue("card1").copy(id = "rest", amount = BigDecimal("50"), timestamp = time.at("2026-03-19"))
        assertThat(inApp("2026-03-20")).isEmpty()
        assertThat(reminders("2026-03-20T09:00", "2026-03-19")).isEmpty()
    }

    @Test
    fun `when the payment is deleted, everything is as before`() = runTest {
        card(5, 20, "2026-03-01" to "80", "2026-03-10" to "+30")
        answer("card1")
        store.transactions["card1"] = store.transactions.getValue("card1").copy(isDeleted = true)
        assertThat(reminders("2026-03-17T09:00", "2026-03-16")).containsExactly("card 80 3")
        assertThat(cardReminders.observe { time.at("2026-03-17") }.first().single().bill.isRest).isFalse()
    }

    @Test
    fun `the rest can be put off as well, but an answer ends what was put off before`() = runTest {
        card(5, 20, "2026-03-01" to "80", "2026-03-10" to "+30")
        val key = Reminder.CardBill.keyOf("card", LocalDays.number(time.at("2026-03-05")))
        alerts.putOff(listOf(key), LocalDays.number(time.at("2026-03-14")))
        answer("card1")
        assertThat(reminders("2026-03-14T09:00", "2026-03-13")).isEmpty()
        alerts.putOff(listOf(key), LocalDays.number(time.at("2026-03-15")))
        assertThat(reminders("2026-03-15T09:00", "2026-03-14")).containsExactly("card 50 5")
    }

    @Test
    fun `one that was put off comes back once, unless it was paid`() = runTest {
        card(5, 20, "2026-03-01" to "80")
        alerts.putOff(listOf(Reminder.CardBill.keyOf("card", LocalDays.number(time.at("2026-03-05")))), LocalDays.number(time.at("2026-03-18")))
        assertThat(reminders("2026-03-18T09:00", "2026-03-17")).containsExactly("card 80 2")
        assertThat(reminders("2026-03-19T09:00", "2026-03-18")).isEmpty()
        card(5, 20, "2026-03-01" to "80", "2026-03-17" to "+80")
        assertThat(reminders("2026-03-18T09:00", "2026-03-17")).isEmpty()
    }

    @Test
    fun `cleared in the app, it is not told again on the phone that day`() = runTest {
        card(5, 20, "2026-03-01" to "80")
        alerts.clear(listOf("card/card/${LocalDays.number(time.at("2026-03-05"))}/${LocalDays.number(time.at("2026-03-17"))}"))
        assertThat(reminders("2026-03-17T09:00", "2026-03-16")).isEmpty()
        assertThat(reminders("2026-03-20T09:00", "2026-03-19")).containsExactly("card 80 0")
    }

    @Test
    fun `the end of a short month, another time zone and the change of the clocks move no reminder`() = runTest {
        // The 31st is the last day of every month
        card(10, 31, "2026-02-01" to "80")
        val onTheDay = ReminderSettings(card = CardReminderPlan(daysBefore = setOf(1, 0)))
        assertThat(reminders("2026-02-27T09:00", "2026-02-26", onTheDay)).containsExactly("card 80 1")
        assertThat(reminders("2026-02-28T09:00", "2026-02-27", onTheDay)).containsExactly("card 80 0")
        assertThat(reminders("2026-03-01T09:00", "2026-02-28", onTheDay)).containsExactly("card 80 -1")
        // Told in Berlin in the morning. The same evening in New York is the same day
        time.moveTo("America/New_York")
        assertThat(reminders("2026-02-28T05:00", "2026-02-28", onTheDay)).isEmpty()
        time.moveTo("Europe/Berlin")
        // The clocks go forward in the night to 29 March
        store.transactions.clear()
        card(10, 29, "2026-03-01" to "80")
        assertThat(reminders("2026-03-28T00:30", "2026-03-27", onTheDay)).containsExactly("card 80 1")
        assertThat(reminders("2026-03-29T03:00", "2026-03-28", onTheDay)).containsExactly("card 80 0")
        assertThat(reminders("2026-03-29T23:30", "2026-03-29", onTheDay)).isEmpty()
    }

    @Test
    fun `nothing is said about a day that nobody has entered`() = runTest {
        card(5, null, "2026-03-01" to "80")
        val bill = getReminders(
            time.at("2026-03-06T09:00"), null,
            ReminderSettings(card = CardReminderPlan(newBill = NewBill.NOTIFY)).also { settings.update { _ -> it } }
        ).getOrThrow().single() as Reminder.CardBill
        assertThat(bill.date).isNull()
        assertThat(bill.daysLeft).isNull()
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

    @Test
    fun `savings circles go with the bills`() = runTest {
        val start = LocalDays.number(time.at("2026-03-10"))
        circles.insert(
            SavingsCircle("c", "Family", "USD", BigDecimal.TEN, RecurrenceFrequency.MONTHLY, start, rounds = 3),
            listOf(CircleMember("me", "c", "", isMe = true, place = 1))
        )
        assertThat(reminders("2026-03-09T09:00", "2026-03-08")).isEmpty()
        assertThat(reminders("2026-03-10T09:00", "2026-03-09")).containsExactly("PAY_IN 1 0", "GET_POT 1 0")
        assertThat(reminders("2026-03-10T09:00", "2026-03-09", ReminderSettings(bills = false))).isEmpty()
    }
}
