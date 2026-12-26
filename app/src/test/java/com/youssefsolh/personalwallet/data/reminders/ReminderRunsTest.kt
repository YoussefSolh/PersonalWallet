package com.youssefsolh.personalwallet.data.reminders

import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.shortfall.ObserveShortfallsUseCase
import com.youssefsolh.personalwallet.domain.shortfall.Shortfall
import com.youssefsolh.personalwallet.domain.shortfall.TellShortfallsUseCase
import com.youssefsolh.personalwallet.domain.subscriptions.TellTrialsUseCase
import com.youssefsolh.personalwallet.domain.usecase.TellLowBalancesUseCase
import com.youssefsolh.personalwallet.domain.usecase.ObserveLowBalancesUseCase
import com.youssefsolh.personalwallet.domain.usecase.LowBalanceAlerts
import com.youssefsolh.personalwallet.domain.usecase.CardBillAlerts
import com.youssefsolh.personalwallet.domain.usecase.CardRemindersUseCase
import com.youssefsolh.personalwallet.domain.usecase.ObserveAlertsUseCase
import com.youssefsolh.personalwallet.testutil.FakeAlertStore
import com.youssefsolh.personalwallet.testutil.FakeCircles
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.Reminder
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.usecase.AddDueTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetRemindersUseCase
import com.youssefsolh.personalwallet.domain.usecase.ObserveCardUseCase
import com.youssefsolh.personalwallet.domain.usecase.SetUpUseCase
import com.youssefsolh.personalwallet.domain.usecase.WalletBalanceUpdater
import com.youssefsolh.personalwallet.domain.usecase.WasAnythingEnteredUseCase
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.viewmodel.ChoreSignal
import com.youssefsolh.personalwallet.testutil.FakeDailyWork
import com.youssefsolh.personalwallet.testutil.FakeReminderStore
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import com.youssefsolh.personalwallet.widget.BalanceWidgetUpdater
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.math.BigDecimal
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** What happens at the planned times, and that nothing happens twice. */
class ReminderRunsTest {

    @get:Rule
    val time = FixedTime("Europe/Berlin")

    private val store = InMemoryWalletStore()
    private val settings = FakeReminderStore()
    private val setUp: SetUpUseCase = mockk { coEvery { isNeeded() } returns false }
    private val chores = ChoreSignal()

    private var isLowLetThrough = true

    /** What was shown, in order. */
    private val shown = mutableListOf<String>()
    private var isAllowed = true
    private val notifier: ReminderNotifier = mockk {
        every { isAllowed() } answers { this@ReminderRunsTest.isAllowed }
        coEvery { show(any(), any()) } answers {
            firstArg<List<Reminder>>().mapTo(shown) { describe(it) + if (it in secondArg<Set<Reminder>>()) ", silent" else "" }
        }
        coEvery { showAdded(any()) } answers { shown += "added " + firstArg<List<Transaction>>().joinToString { it.description } }
        coEvery { showLowBalances(any()) } answers {
            if (isLowLetThrough) firstArg<List<Wallet>>().mapTo(shown) { "low ${it.id}" }
            isLowLetThrough
        }
        coEvery { showRunsShort(any()) } answers {
            firstArg<List<Shortfall>>().mapTo(shown) { "short ${it.subject.id}" }
            true
        }
        coEvery { showTrials(any()) } answers {
            firstArg<List<RecurringTransaction>>().mapTo(shown) { "trial ${it.id}" }
            true
        }
        every { showEvening() } answers { shown += "evening" }
    }

    private fun describe(reminder: Reminder): String = when (reminder) {
        is Reminder.Bill -> "${reminder.rule.id} ${reminder.daysLeft}"
        is Reminder.Debt -> "${reminder.debt.debt.id} ${reminder.daysLeft}"
        is Reminder.CardBill -> "${reminder.card.id} ${reminder.daysLeft}"
        is Reminder.Circle -> "${reminder.book.circle.id} ${reminder.daysLeft}"
    }

    private val alerts = FakeAlertStore()
    private val cardReminders = CardRemindersUseCase(
        ObserveCardUseCase(store.walletRepository, store.transactionRepository, store.recurringRepository, mockk()),
        store.transactionRepository, settings, alerts
    )
    private val widgets: BalanceWidgetUpdater = mockk(relaxed = true)
    private val runs = ReminderRuns(
        setUp,
        settings,
        store.recurringRepository,
        AddDueTransactionsUseCase(
            store.recurringRepository,
            store.walletRepository,
            AddTransactionUseCase(
                store.transactionRepository, WalletBalanceUpdater(store.walletRepository, store.currencyRepository), store.runner, store.debitCards
            ),
            store.runner,
            FakeDailyWork()
        ),
        GetRemindersUseCase(store.recurringRepository, store.personDebtRepository, cardReminders, FakeCircles()),
        WasAnythingEnteredUseCase(store.transactionRepository, store.recurringRepository),
        ObserveAlertsUseCase(setOf(CardBillAlerts(cardReminders)), alerts),
        TellLowBalancesUseCase(ObserveLowBalancesUseCase(store.walletRepository), alerts),
        TellShortfallsUseCase(
            ObserveShortfallsUseCase(
                store.walletRepository, store.currencyRepository, mockk { coEvery { getAllCategoriesIncludingDeleted() } returns flowOf(emptyList()) },
                store.recurringRepository, store.personDebtRepository, store.transactionRepository, FakeDailyWork()
            ),
            alerts
        ),
        TellTrialsUseCase(store.recurringRepository, alerts),
        notifier,
        chores,
        widgets
    ).apply { isAppInFront = { false } }

    @Before
    fun setup() {
        store.addCurrency("USD", "1", isDefault = true)
        store.addWallet("bank", "1000")
    }

    private fun rule(id: String, start: String, asksFirst: Boolean) {
        store.recurring[id] = RecurringTransaction(
            id = id, amount = BigDecimal.TEN, type = TransactionType.EXPENSE, description = id, categoryId = "home",
            fromWalletId = "bank", toWalletId = null, frequency = RecurrenceFrequency.MONTHLY, startDate = time.at(start),
            asksFirst = asksFirst
        )
    }

    private fun spend(at: String, typedInAt: String = at) {
        val id = "t${store.transactions.size}"
        store.transactions[id] = Transaction(
            id = id, amount = BigDecimal.ONE, type = TransactionType.EXPENSE, description = "", categoryId = "home",
            fromWalletId = "bank", toWalletId = null, timestamp = time.at(at), createdAt = time.at(typedInAt)
        )
    }

    @Test
    fun `money that runs short and a free trial that ends are told of once, each with its own switch`() = runTest {
        rule("rent", "2026-04-01", asksFirst = false)
        store.recurring["rent"] = store.recurring.getValue("rent").copy(
            amount = BigDecimal(1200), isSubscription = true, trialEndsOn = LocalDays.number(time.at("2026-03-18"))
        )
        settings.update { it.copy(runsShort = false, bills = false) }
        runs.daily(time.at("2026-03-15T09:00"))
        assertThat(shown).isEmpty()
        settings.update { it.copy(runsShort = true, bills = true) }
        runs.daily(time.at("2026-03-16T09:00"))
        runs.daily(time.at("2026-03-17T09:00"))
        assertThat(shown).containsExactly("short account/bank", "trial rent")
    }

    @Test
    fun `the daily run adds what is due and mentions bills and debts`() = runTest {
        rule("rent", "2026-03-15T18:00", asksFirst = false)
        rule("power", "2026-03-15", asksFirst = true)
        store.personDebts["ana"] = PersonDebt(
            id = "ana", person = "Ana", direction = DebtDirection.LENT, amount = BigDecimal.TEN, currency = "USD",
            date = time.at("2026-01-01"), dueDate = time.at("2026-03-15")
        )
        runs.daily(time.at("2026-03-15T09:00"))

        assertThat(shown).containsExactly("added rent", "power 0", "ana 0").inOrder()
        assertThat(store.transactions.values.single().description).isEqualTo("rent")
        assertThat(chores.finished.value).isEqualTo(1)
    }

    @Test
    fun `the bill of a card is mentioned once a day, and marks of what is over are forgotten`() = runTest {
        store.addWallet("visa", "0")
        store.wallets["visa"] = store.wallets.getValue("visa").copy(
            kind = WalletKind.CARD, statementDay = 5, dueDay = 20, openingBalance = BigDecimal(-80), createdAt = time.at("2026-03-01")
        )
        val today = LocalDays.number(time.at("2026-03-20"))
        val now = "card/visa/${LocalDays.number(time.at("2026-03-05"))}/$today"
        alerts.clear(listOf("card/visa/1/2"))
        alerts.markSeen(listOf("debt/paid/5", now))
        runs.daily(time.at("2026-03-20T09:00"))
        runs.daily(time.at("2026-03-20T18:00"))
        assertThat(shown).containsExactly("visa 0")
        assertThat(alerts.marks.value.cleared).isEmpty()
        assertThat(alerts.marks.value.seen).containsExactly(now)
    }

    @Test
    fun `what could not be shown is made up for when the phone allows it, and nothing twice`() = runTest {
        rule("power", "2026-03-15", asksFirst = true)
        runs.daily(time.at("2026-03-14T09:00"))
        isAllowed = false
        runs.daily(time.at("2026-03-15T09:00"))
        runs.daily(time.at("2026-03-15T12:00"))
        assertThat(shown).isEmpty()
        assertThat(settings.dailyRun).isEqualTo(LocalDays.number(time.at("2026-03-15")))
        isAllowed = true
        runs.daily(time.at("2026-03-15T18:00"))
        runs.daily(time.at("2026-03-15T18:01"))
        assertThat(shown).containsExactly("power 0")
    }

    @Test
    fun `after an update from a version that did not note it, what was told on that day is not told again`() = runTest {
        rule("power", "2026-03-15", asksFirst = true)
        settings.dailyRun = LocalDays.number(time.at("2026-03-15"))
        runs.daily(time.at("2026-03-15T12:00"))
        assertThat(shown).isEmpty()
        // It was allowed then and is not now. The days from here on count
        isAllowed = false
        rule("water", "2026-03-16", asksFirst = true)
        runs.daily(time.at("2026-03-16T09:00"))
        isAllowed = true
        runs.daily(time.at("2026-03-17T09:00"))
        assertThat(shown).containsExactly("water -1")
    }

    private fun holdAtLeast100(balance: String) {
        store.wallets["bank"] = store.wallets.getValue("bank").copy(balance = BigDecimal(balance), lowBalance = BigDecimal("100"))
    }

    @Test
    fun `a low balance is told of once, and again only after there was enough`() = runTest {
        holdAtLeast100("100")
        runs.daily(time.at("2026-03-10T09:00"))
        assertThat(shown).isEmpty()
        holdAtLeast100("99.99")
        runs.daily(time.at("2026-03-10T18:00"))
        assertThat(shown).isEmpty()
        runs.daily(time.at("2026-03-11T09:00"))
        holdAtLeast100("20")
        runs.daily(time.at("2026-03-12T09:00"))
        assertThat(shown).containsExactly("low bank")
        holdAtLeast100("500")
        runs.daily(time.at("2026-03-13T09:00"))
        holdAtLeast100("50")
        runs.daily(time.at("2026-03-14T09:00"))
        assertThat(shown).containsExactly("low bank", "low bank")
    }

    @Test
    fun `a low balance stays news while it is switched off or silenced, unless it was cleared in the app`() = runTest {
        holdAtLeast100("50")
        settings.update { it.copy(lowBalance = false) }
        runs.daily(time.at("2026-03-10T09:00"))
        settings.update { it.copy(lowBalance = true) }
        isLowLetThrough = false
        runs.daily(time.at("2026-03-11T09:00"))
        assertThat(shown).isEmpty()
        isLowLetThrough = true
        runs.daily(time.at("2026-03-12T09:00"))
        assertThat(shown).containsExactly("low bank")

        alerts.setToldLow(emptySet())
        alerts.clear(listOf(LowBalanceAlerts.keyOf("bank")))
        runs.daily(time.at("2026-03-13T09:00"))
        assertThat(shown).hasSize(1)
    }

    @Test
    fun `running it again on the same day does nothing`() = runTest {
        rule("rent", "2026-03-15T18:00", asksFirst = false)
        rule("power", "2026-03-15", asksFirst = true)
        runs.daily(time.at("2026-03-15T09:00"))
        shown.clear()
        runs.daily(time.at("2026-03-15T09:01"))
        runs.daily(time.at("2026-03-15T23:59"))
        assertThat(shown).isEmpty()
        assertThat(store.transactions).hasSize(1)
        assertThat(chores.finished.value).isEqualTo(1)
    }

    @Test
    fun `days on which the phone was off are made up for once`() = runTest {
        rule("power", "2026-03-12", asksFirst = true)
        settings.dailyRun = LocalDays.number(time.at("2026-03-11"))
        runs.daily(time.at("2026-03-15T14:20"))
        assertThat(shown).containsExactly("power -3")
        runs.daily(time.at("2026-03-16T09:00"))
        assertThat(shown).hasSize(1)
    }

    @Test
    fun `who has the app open is not told what was added`() = runTest {
        rule("rent", "2026-03-15", asksFirst = false)
        runs.isAppInFront = { true }
        runs.daily(time.at("2026-03-15T09:00"))
        assertThat(shown).isEmpty()
        assertThat(store.transactions).hasSize(1)
    }

    @Test
    fun `what was added is only told when that is switched on, but it is added all the same`() = runTest {
        settings.update { it.copy(added = false, bills = false, debts = false) }
        rule("rent", "2026-03-15", asksFirst = false)
        rule("power", "2026-03-15", asksFirst = true)
        runs.daily(time.at("2026-03-15T09:00"))
        assertThat(shown).isEmpty()
        assertThat(store.transactions).hasSize(1)
    }

    @Test
    fun `a rule that can not be added does not keep the reminders away`() = runTest {
        rule("rent", "2026-03-15", asksFirst = false)
        rule("power", "2026-03-15", asksFirst = true)
        store.failNextWalletUpdate = true
        val failed = runCatching { runs.daily(time.at("2026-03-15T09:00")) }
        assertThat(failed.isFailure).isTrue()
        assertThat(shown).containsExactly("power 0")

        // The system tries again: now it is added, and nothing is mentioned twice
        runs.daily(time.at("2026-03-15T09:10"))
        assertThat(shown).containsExactly("power 0", "added rent").inOrder()
    }

    @Test
    fun `nothing happens before the app has been set up`() = runTest {
        coEvery { setUp.isNeeded() } returns true
        settings.update { it.copy(evening = true) }
        rule("rent", "2026-03-15", asksFirst = false)
        runs.daily(time.at("2026-03-15T09:00"))
        runs.evening(time.at("2026-03-15T20:00"))
        runs.later("rent", 0, time.at("2026-03-15T20:00"))
        assertThat(shown).isEmpty()
        assertThat(store.transactions).isEmpty()
        assertThat(settings.dailyRun).isNull()
    }

    @Test
    fun `the evening asks when nothing was written down that day`() = runTest {
        settings.update { it.copy(evening = true) }
        spend("2026-03-14T12:00")
        runs.evening(time.at("2026-03-15T20:05"))
        assertThat(shown).containsExactly("evening")
        // Once an evening
        runs.evening(time.at("2026-03-15T20:30"))
        assertThat(shown).hasSize(1)
    }

    @Test
    fun `the evening does not ask when something was written down`() = runTest {
        settings.update { it.copy(evening = true) }
        spend("2026-03-15T12:00")
        runs.evening(time.at("2026-03-15T20:05"))
        // Typed in today for the day before
        spend("2026-03-15T12:00", typedInAt = "2026-03-16T08:00")
        runs.evening(time.at("2026-03-16T20:05"))
        assertThat(shown).isEmpty()
    }

    @Test
    fun `what the app added by itself is not something the user has written down`() = runTest {
        settings.update { it.copy(evening = true, added = false) }
        rule("rent", "2026-03-15T18:00", asksFirst = false)
        runs.daily(time.at("2026-03-15T09:00"))
        runs.evening(time.at("2026-03-15T20:00"))
        assertThat(shown).containsExactly("evening")
    }

    @Test
    fun `the evening keeps quiet when it is switched off, late at night and while the app is open`() = runTest {
        runs.evening(time.at("2026-03-15T20:00"))
        settings.update { it.copy(evening = true) }
        // The phone was off in the evening
        runs.evening(time.at("2026-03-15T23:30"))
        runs.evening(time.at("2026-03-16T07:00"))
        runs.isAppInFront = { true }
        runs.evening(time.at("2026-03-16T20:00"))
        assertThat(shown).isEmpty()
    }

    @Test
    fun `a bill that was put off comes back unless it was answered`() = runTest {
        rule("power", "2026-03-15", asksFirst = true)
        runs.later("power", 0, time.at("2026-03-16T12:00"))
        assertThat(shown).containsExactly("power -1")

        store.recurring["power"] = store.recurring.getValue("power").copy(nextIndex = 1)
        runs.later("power", 0, time.at("2026-03-16T12:00"))
        store.recurring["power"] = store.recurring.getValue("power").copy(isPaused = true)
        runs.later("power", 1, time.at("2026-04-15T12:00"))
        runs.later("deleted", 0, time.at("2026-04-15T12:00"))
        assertThat(shown).hasSize(1)
    }

    /** What a restore does: the same things have other ids, and the planner has the day begin once more. */
    private fun startOver(at: String) {
        settings.dailyRun = LocalDays.number(time.at(at)) - 1
        settings.told = settings.dailyRun
    }

    @Test
    fun `after a restore on the same day only what is new makes a sound`() = runTest {
        store.addWallet("visa", "0")
        store.wallets["visa"] = store.wallets.getValue("visa").copy(
            kind = WalletKind.CARD, statementDay = 5, dueDay = 15, openingBalance = BigDecimal(-80), createdAt = time.at("2026-03-01")
        )
        rule("power", "2026-03-15", asksFirst = true)
        runs.daily(time.at("2026-03-15T09:00"))
        assertThat(shown).containsExactly("power 0", "visa 0")

        shown.clear()
        store.recurring["restored"] = store.recurring.remove("power")!!.copy(id = "restored")
        store.wallets["restored visa"] = store.wallets.remove("visa")!!.copy(id = "restored visa")
        rule("water", "2026-03-15", asksFirst = true)
        startOver("2026-03-15")
        runs.daily(time.at("2026-03-15T14:00"))
        assertThat(shown).containsExactly("restored 0, silent", "restored visa 0, silent", "water 0")

        // The next day everything is news again
        shown.clear()
        startOver("2026-03-16")
        runs.daily(time.at("2026-03-16T09:00"))
        assertThat(shown).containsExactly("restored visa -1")
    }

    @Test
    fun `what was due is told of once also when it can't be noted down what was said`() = runTest {
        settings.isNoteBroken = true
        rule("power", "2026-03-15", asksFirst = true)
        runs.daily(time.at("2026-03-15T09:00"))
        runs.daily(time.at("2026-03-15T09:10"))
        assertThat(shown).containsExactly("power 0")
        assertThat(settings.dailyRun).isEqualTo(LocalDays.number(time.at("2026-03-15")))
    }

    @Test
    fun `bills are told of also when it can't be told what was added`() = runTest {
        coEvery { notifier.showAdded(any()) } throws IllegalStateException("busy")
        coEvery { widgets.update() } throws IllegalStateException("busy")
        rule("rent", "2026-03-15", asksFirst = false)
        rule("power", "2026-03-15", asksFirst = true)
        runs.daily(time.at("2026-03-15T09:00"))
        assertThat(shown).containsExactly("power 0")
        coVerify(exactly = 1) { notifier.showAdded(any()) }
    }
}
