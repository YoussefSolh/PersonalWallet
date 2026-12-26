package com.youssefsolh.personalwallet.data.reminders

import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.testutil.FakeAlertStore
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.Reminder
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.AnswerBillUseCase
import com.youssefsolh.personalwallet.domain.usecase.WalletBalanceUpdater
import com.youssefsolh.personalwallet.presentation.viewmodel.ChoreSignal
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import com.youssefsolh.personalwallet.widget.BalanceWidgetUpdater
import io.mockk.clearMocks
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal

/** What the buttons in a bill's notification do. */
class ReminderAnswersTest {

    @get:Rule
    val time = FixedTime()

    private val store = InMemoryWalletStore()
    private val appLock = MutableStateFlow(false)
    private val planner: ReminderPlanner = mockk(relaxed = true)
    private val notifier: ReminderNotifier = mockk(relaxed = true)
    private val chores = ChoreSignal()
    private val alerts = FakeAlertStore()
    private val answers = ReminderAnswers(
        mockk<UserPreferences> { every { appLockEnabled } returns appLock },
        {
            AnswerBillUseCase(
                store.recurringRepository,
                store.walletRepository,
                AddTransactionUseCase(
                    store.transactionRepository, WalletBalanceUpdater(store.walletRepository, store.currencyRepository), store.runner, store.debitCards
                ),
                store.runner
            )
        },
        { store.recurringRepository },
        planner,
        notifier,
        chores,
        mockk<BalanceWidgetUpdater>(relaxed = true),
        alerts
    )
    private val now = time.at("2026-03-15T09:30")

    @Before
    fun setup() {
        store.addCurrency("USD", "1", isDefault = true)
        store.addWallet("bank", "1000")
        store.recurring["power"] = RecurringTransaction(
            id = "power", amount = BigDecimal("84.20"), type = TransactionType.EXPENSE, description = "Electricity",
            categoryId = "home", fromWalletId = "bank", toWalletId = null, frequency = RecurrenceFrequency.MONTHLY,
            startDate = time.at("2026-03-14T18:00"), asksFirst = true
        )
    }

    @Test
    fun `tapping Add twice adds the bill once`() = runTest {
        answers.answer(ReminderAction.ADD, "power", 0, now)
        answers.answer(ReminderAction.ADD, "power", 0, now)

        assertThat(store.transactions.values.single().timestamp).isEqualTo(time.at("2026-03-14T18:00"))
        assertThat(store.balanceOf("bank").compareTo(BigDecimal("915.80"))).isEqualTo(0)
        verify(atLeast = 1) { notifier.removeBill("power") }
        // The open app reads its numbers again
        assertThat(chores.finished.value).isEqualTo(1)
    }

    @Test
    fun `Later brings the bill back and takes the notification away`() = runTest {
        answers.answer(ReminderAction.LATER, "power", 0, now)
        coVerify(exactly = 1) { planner.remindLater("power", 0, now) }
        verify { notifier.removeBill("power") }
        assertThat(store.transactions).isEmpty()
    }

    @Test
    fun `the bill of a card can wait until tomorrow, and nothing is booked`() = runTest {
        answers.putOffCard("visa", 20_500, now)
        assertThat(alerts.marks.value.putOff).containsExactly("card/visa/20500", LocalDays.number(time.at("2026-03-16")))
        verify { notifier.removeCard("visa") }
        assertThat(store.transactions).isEmpty()
    }

    @Test
    fun `when it can not be added the notification says so, and nothing is changed`() = runTest {
        store.failNextWalletUpdate = true
        answers.answer(ReminderAction.ADD, "power", 0, now)
        assertThat(store.transactions).isEmpty()
        assertThat(store.recurring.getValue("power").nextIndex).isEqualTo(0)
        coVerify { notifier.showBillFailed(match { it.id == "power" }) }
        verify(exactly = 0) { notifier.removeBill(any()) }
    }

    @Test
    fun `a notification from before app lock was switched on changes nothing any more`() = runTest {
        appLock.value = true
        for (action in ReminderAction.entries) answers.answer(action, "power", 0, now)

        assertThat(store.transactions).isEmpty()
        assertThat(store.recurring.getValue("power").nextIndex).isEqualTo(0)
        coVerify(exactly = 0) { planner.remindLater(any(), any(), any()) }
        // Ones that open the app take its place, and that of all others
        verify { notifier.coverNames() }
        verify(exactly = 0) { notifier.removeAll() }
    }

    @Test
    fun `nor can the bill of a card be put off from one`() = runTest {
        appLock.value = true
        answers.putOffCard("visa", 20_500, now)
        assertThat(alerts.marks.value.putOff).isEmpty()
        verify { notifier.coverNames() }
        verify(exactly = 0) { notifier.removeCard(any()) }
    }

    @Test
    fun `a bill that can't be added on a locked phone gets a notification that leads to it, unless it was answered`() = runTest {
        answers.addInTheApp("power", 0)
        coVerify(exactly = 1) { notifier.showBillFailed(match { it.id == "power" }, wasLocked = true) }
        assertThat(store.transactions).isEmpty()

        answers.answer(ReminderAction.ADD, "power", 0, now)
        clearMocks(notifier)
        answers.addInTheApp("power", 0)
        answers.addInTheApp("gone", 0)
        coVerify(exactly = 0) { notifier.showBillFailed(any(), any()) }
        verify { notifier.removeBill("power") }
        verify { notifier.removeBill("gone") }

        appLock.value = true
        answers.addInTheApp("power", 1)
        verify { notifier.coverNames() }
        coVerify(exactly = 0) { notifier.showBillFailed(any(), any()) }
    }
}
