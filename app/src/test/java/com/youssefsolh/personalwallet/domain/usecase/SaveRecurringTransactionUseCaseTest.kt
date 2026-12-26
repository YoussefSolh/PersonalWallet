package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.util.Recurrence
import com.youssefsolh.personalwallet.domain.util.requireWithinLimits
import com.youssefsolh.personalwallet.testutil.FakeDailyWork
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import java.math.BigDecimal
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

class SaveRecurringTransactionUseCaseTest {

    private val store = InMemoryWalletStore()
    private val updater = WalletBalanceUpdater(store.walletRepository, store.currencyRepository)
    private val addDue = AddDueTransactionsUseCase(
        store.recurringRepository,
        store.walletRepository,
        AddTransactionUseCase(store.transactionRepository, updater, store.runner, store.debitCards),
        store.runner,
        FakeDailyWork()
    )
    private val save = SaveRecurringTransactionUseCase(store.recurringRepository, store.runner, updater)

    private val start = 1_773_570_600_000L
    private val rule = RecurringTransaction(
        id = "r", amount = BigDecimal("10.00"), type = TransactionType.EXPENSE, description = "Bus", categoryId = "c",
        fromWalletId = "cash", toWalletId = null, frequency = RecurrenceFrequency.DAILY, startDate = start
    )

    private fun day(index: Int) = Recurrence.date(start, RecurrenceFrequency.DAILY, index)

    @Before
    fun setup() = runTest {
        store.addCurrency("USD", "1", isDefault = true)
        store.addWallet("cash", "100.00")
        save.create(rule).getOrThrow()
    }

    @Test
    fun `a transaction added while the form was open is not added again`() = runTest {
        val seenByTheForm = store.recurring.getValue("r")
        addDue(start).getOrThrow()

        save.update(seenByTheForm.copy(description = "Metro", startDate = seenByTheForm.nextDate), keepSchedule = true, now = start)
            .getOrThrow()
        addDue(start).getOrThrow()

        assertThat(store.transactions).hasSize(1)
        assertThat(store.balanceOf("cash")).isEquivalentAccordingToCompareTo(BigDecimal("90"))
        assertThat(store.recurring.getValue("r").description).isEqualTo("Metro")
    }

    @Test
    fun `another frequency goes on after what was added while the form was open`() = runTest {
        val seenByTheForm = store.recurring.getValue("r")
        addDue(day(2)).getOrThrow()
        assertThat(store.transactions).hasSize(3)

        val weekly = seenByTheForm.copy(frequency = RecurrenceFrequency.WEEKLY, startDate = seenByTheForm.nextDate)
        save.update(weekly, keepSchedule = false, now = day(2), isDateKept = true).getOrThrow()
        addDue(day(2)).getOrThrow()

        assertThat(store.transactions).hasSize(3)
        assertThat(store.recurring.getValue("r").nextDate).isEqualTo(day(7))
    }

    @Test
    fun `another date or frequency starts the schedule anew`() = runTest {
        addDue(start).getOrThrow()
        save.update(rule.copy(startDate = day(5), nextIndex = 7), keepSchedule = false, now = start).getOrThrow()
        assertThat(store.recurring.getValue("r").nextDate).isEqualTo(day(5))
    }

    @Test
    fun `dates that passed during a pause are not caught up on`() = runTest {
        store.recurring["r"] = rule.copy(isPaused = true)
        save.update(rule, keepSchedule = true, now = day(3)).getOrThrow()
        assertThat(store.recurring.getValue("r").nextDate).isEqualTo(day(4))
    }

    @Test
    fun `dates after the end of a rule are not caught up on when it goes on`() = runTest {
        store.recurring["r"] = rule.copy(nextIndex = 3, endDate = day(2))
        save.update(rule.copy(endDate = day(30)), keepSchedule = true, now = day(10)).getOrThrow()
        assertThat(store.recurring.getValue("r").nextDate).isEqualTo(day(11))
    }

    @Test
    fun `a bill with a first date long ago starts with the last one that has come`() = runTest {
        val bill = rule.copy(id = "bill", asksFirst = true)
        save.create(bill, now = day(40)).getOrThrow()
        assertThat(store.recurring.getValue("bill").nextDate).isEqualTo(day(40))

        save.update(bill.copy(startDate = day(3)), keepSchedule = false, now = day(20)).getOrThrow()
        assertThat(store.recurring.getValue("bill").nextDate).isEqualTo(day(20))
        // One that is still to come is not touched
        save.update(bill.copy(startDate = day(25)), keepSchedule = false, now = day(20)).getOrThrow()
        assertThat(store.recurring.getValue("bill").nextDate).isEqualTo(day(25))
    }

    @Test
    fun `a daily rule with many dates behind it can become a yearly one that ends`() = runTest {
        // Counted back in years its first date would be in 1826, and no backup has room for that
        store.recurring["r"] = rule.copy(nextIndex = 200)
        val last = Recurrence.date(day(200), RecurrenceFrequency.YEARLY, 9)
        val yearly = rule.copy(frequency = RecurrenceFrequency.YEARLY, startDate = day(200))
        save.update(yearly.copy(endDate = last), keepSchedule = false, now = day(150), isDateKept = true).getOrThrow()
        store.recurring.getValue("r").let {
            it.requireWithinLimits()
            assertThat(listOf(it.nextDate, it.nextIndex, it.times)).containsExactly(day(200), 0, 10).inOrder()
        }

        // The number of times has those in it that are over
        store.recurring["r"] = rule.copy(nextIndex = 200)
        save.update(yearly, keepSchedule = false, now = day(150), times = 210, isDateKept = true).getOrThrow()
        assertThat(store.recurring.getValue("r").run { listOf(nextDate, times, endDate) }).containsExactly(day(200), 10, last).inOrder()

        // As far as there is room it is still the fourth of twelve
        store.recurring["r"] = rule.copy(nextIndex = 3)
        save.update(yearly.copy(startDate = day(3)), keepSchedule = false, now = day(3), times = 12, isDateKept = true).getOrThrow()
        assertThat(store.recurring.getValue("r").run { listOf(nextDate, nextIndex, times) }).containsExactly(day(3), 3, 12).inOrder()
    }

    @Test
    fun `a rule that is gone is not brought back`() = runTest {
        store.recurring.clear()
        assertThat(save.update(rule, keepSchedule = true, now = start).isFailure).isTrue()
        assertThat(store.recurring).isEmpty()
    }

    @Test
    fun `a transfer between currencies needs a rate, because nobody is asked later what arrived`() = runTest {
        store.addCurrency("XYZ", "0")
        store.addWallet("xyz", "0.00", "XYZ")
        val transfer = rule.copy(id = "t", type = TransactionType.TRANSFER, toWalletId = "xyz")

        val error = save.create(transfer).exceptionOrNull() as DomainException
        assertThat(error.error).isEqualTo(DomainError.NO_RATE_FOR_TRANSFER)
        assertThat(save.update(rule.copy(type = TransactionType.TRANSFER, toWalletId = "xyz"), keepSchedule = true, now = start).isFailure)
            .isTrue()
        assertThat(store.recurring).containsExactly("r", rule)

        store.addCurrency("XYZ", "4")
        assertThat(save.create(transfer).isSuccess).isTrue()
    }
}
