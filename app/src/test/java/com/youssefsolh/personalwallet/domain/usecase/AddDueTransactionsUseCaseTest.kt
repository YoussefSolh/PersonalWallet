package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.DailyWorkTimes
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.Recurrence
import com.youssefsolh.personalwallet.testutil.FakeDailyWork
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal

class AddDueTransactionsUseCaseTest {

    @get:Rule
    val time = FixedTime()

    private val store = InMemoryWalletStore()
    private val updater = WalletBalanceUpdater(store.walletRepository, store.currencyRepository)
    private val dailyWork = FakeDailyWork()
    private val addDue = AddDueTransactionsUseCase(
        store.recurringRepository,
        store.walletRepository,
        AddTransactionUseCase(store.transactionRepository, updater, store.runner, store.debitCards),
        store.runner,
        dailyWork
    )

    private val start = 1_773_570_600_000L // 15 March 2026
    private val rent = RecurringTransaction(
        id = "rent",
        amount = BigDecimal("100.00"),
        type = TransactionType.EXPENSE,
        description = "Rent",
        categoryId = "expense_rent",
        fromWalletId = "bank",
        toWalletId = null,
        frequency = RecurrenceFrequency.MONTHLY,
        startDate = start
    )

    private fun month(index: Int) = Recurrence.date(start, RecurrenceFrequency.MONTHLY, index)

    @Before
    fun setup() {
        store.addCurrency("USD", "1", isDefault = true)
        store.addWallet("bank", "1000.00")
        store.recurring["rent"] = rent
    }

    @Test
    fun `nothing is added before the day`() = runTest {
        val midnight = LocalDays.start(LocalDays.number(start))
        assertThat(addDue(midnight - 1).getOrThrow()).isEqualTo(0)
        assertThat(store.transactions).isEmpty()
        // What is due today is there in the morning, whatever time of day the rule was made at
        assertThat(addDue(midnight).getOrThrow()).isEqualTo(1)
    }

    @Test
    fun `nothing is added after the last day of a rule`() = runTest {
        store.recurring["rent"] = rent.copy(endDate = month(1))
        assertThat(addDue(month(5)).getOrThrow()).isEqualTo(2)
        assertThat(addDue(month(9)).getOrThrow()).isEqualTo(0)
        assertThat(store.recurring.getValue("rent").hasEnded).isTrue()
    }

    @Test
    fun `whoever asks is told what was added`() = runTest {
        val told = mutableListOf<Transaction>()
        addDue(month(1)) { told += it }.getOrThrow()
        assertThat(told.map { it.id }).containsExactlyElementsIn(store.transactions.keys).inOrder()
        assertThat(told.map { it.timestamp }).containsExactly(month(0), month(1)).inOrder()
    }

    @Test
    fun `every date passed since the last time gets its own transaction`() = runTest {
        assertThat(addDue(month(2)).getOrThrow()).isEqualTo(3)

        assertThat(store.transactions.values.map { it.timestamp }).containsExactly(month(0), month(1), month(2)).inOrder()
        assertThat(store.balanceOf("bank")).isEquivalentAccordingToCompareTo(BigDecimal("700"))
        assertThat(store.recurring.getValue("rent").nextDate).isEqualTo(month(3))
    }

    @Test
    fun `running again adds nothing twice`() = runTest {
        addDue(month(1)).getOrThrow()
        assertThat(addDue(month(1)).getOrThrow()).isEqualTo(0)
        assertThat(store.transactions).hasSize(2)
    }

    @Test
    fun `a paused rule adds nothing`() = runTest {
        store.recurring["rent"] = rent.copy(isPaused = true)
        assertThat(addDue(month(2)).getOrThrow()).isEqualTo(0)
    }

    @Test
    fun `a rule whose wallet was deleted is paused, and other rules go on`() = runTest {
        store.addWallet("cash", "50.00")
        store.recurring["lost"] = rent.copy(id = "lost", fromWalletId = "gone")
        store.recurring["coffee"] = rent.copy(id = "coffee", fromWalletId = "cash", amount = BigDecimal("5.00"))

        assertThat(addDue(start).getOrThrow()).isEqualTo(2)

        assertThat(store.recurring.getValue("lost").isPaused).isTrue()
        assertThat(store.balanceOf("cash")).isEquivalentAccordingToCompareTo(BigDecimal("45"))
    }

    @Test
    fun `a transfer into a currency without a rate is paused, and other rules go on`() = runTest {
        store.addCurrency("XYZ", "0")
        store.addWallet("xyz", "0.00", "XYZ")
        store.recurring["trip"] = rent.copy(id = "trip", type = TransactionType.TRANSFER, toWalletId = "xyz")

        assertThat(addDue(start).getOrThrow()).isEqualTo(1)

        assertThat(store.recurring.getValue("trip").isPaused).isTrue()
        assertThat(store.balanceOf("xyz")).isEquivalentAccordingToCompareTo(BigDecimal("0"))
        assertThat(store.balanceOf("bank")).isEquivalentAccordingToCompareTo(BigDecimal("900"))
    }

    private val daily = rent.copy(id = "coffee", amount = BigDecimal("1.00"), frequency = RecurrenceFrequency.DAILY)
    private fun day(index: Int) = Recurrence.date(start, RecurrenceFrequency.DAILY, index)

    @Test
    fun `a rule with as much to catch up on as is allowed gets all of it`() = runTest {
        store.recurring.clear()
        store.recurring["coffee"] = daily

        assertThat(addDue(day(BacklogRule.MAX_DATES - 1)).getOrThrow()).isEqualTo(1_000)

        assertThat(store.recurring.getValue("coffee").isPaused).isFalse()
        assertThat(store.balanceOf("bank")).isEquivalentAccordingToCompareTo(BigDecimal("0"))
    }

    @Test
    fun `a rule that has fallen too far behind is paused, and floods nothing at this start or a later one`() = runTest {
        store.recurring["coffee"] = daily.copy(startDate = -2_208_988_800_000L) // 1900

        repeat(3) { round -> assertThat(addDue(start).getOrThrow()).isEqualTo(if (round == 0) 1 else 0) }

        assertThat(store.recurring.getValue("coffee").isPaused).isTrue()
        assertThat(store.transactions.values.map { it.description }).containsExactly("Rent")
    }

    @Test
    fun `a rule that has ended still brings its last dates, however long ago they were`() = runTest {
        store.recurring["coffee"] = daily.copy(endDate = day(2))
        store.recurring.remove("rent")
        assertThat(addDue(day(BacklogRule.MAX_DATES * 3)).getOrThrow()).isEqualTo(3)
        assertThat(store.recurring.getValue("coffee").isPaused).isFalse()
    }

    @Test
    fun `when the user lets a paused rule go on, the dates that passed are left out`() = runTest {
        store.recurring["coffee"] = daily.copy(startDate = -2_208_988_800_000L)
        addDue(start).getOrThrow()
        val paused = store.recurring.getValue("coffee")

        SaveRecurringTransactionUseCase(store.recurringRepository, store.runner, updater)
            .update(paused.copy(isPaused = false), keepSchedule = true, now = start).getOrThrow()
        addDue(start).getOrThrow()

        assertThat(store.recurring.getValue("coffee").nextDate).isGreaterThan(start)
        assertThat(store.transactions).hasSize(1)
    }

    @Test
    fun `however many rules there are, one start adds a limited number`() = runTest {
        repeat(5) { store.recurring["coffee$it"] = daily.copy(id = "coffee$it", amount = BigDecimal("0.01")) }

        val now = day(599)
        val added = List(4) { addDue(now).getOrThrow() }

        assertThat(added.max()).isEqualTo(1_000)
        // Nothing is lost: the rest came at the next starts
        assertThat(added.sum()).isEqualTo(5 * 600 + 20)
        assertThat(addDue(now).getOrThrow()).isEqualTo(0)
    }

    @Test
    fun `a transaction that fails is not counted on its rule`() = runTest {
        store.failNextWalletUpdate = true

        assertThat(addDue(start).isFailure).isTrue()

        assertThat(store.transactions).isEmpty()
        assertThat(store.recurring.getValue("rent").nextIndex).isEqualTo(0)
    }

    @Test
    fun `a rule that fails does not hold up the others`() = runTest {
        store.addWallet("cash", "50.00")
        store.recurring["coffee"] = rent.copy(id = "coffee", fromWalletId = "cash", amount = BigDecimal("5.00"))
        // The first update is the rent's
        store.failNextWalletUpdate = true

        assertThat(addDue(start).isFailure).isTrue()

        assertThat(store.balanceOf("bank")).isEquivalentAccordingToCompareTo(BigDecimal("1000"))
        assertThat(store.balanceOf("cash")).isEquivalentAccordingToCompareTo(BigDecimal("45"))
    }

    private val answerBacklog = AnswerBacklogUseCase(store.recurringRepository, addDue, store.runner, dailyWork)
    private val nextIndex get() = store.recurring.getValue("rent").nextIndex

    @Test
    fun `a transfer waits while there is too little in the savings goal`() = runTest {
        store.addWallet("goal", "250.00")
        store.wallets["goal"] = store.wallets.getValue("goal").copy(kind = WalletKind.SAVINGS)
        store.recurring["rent"] = rent.copy(type = TransactionType.TRANSFER, fromWalletId = "goal", toWalletId = "bank")

        assertThat(addDue(month(3)).getOrThrow()).isEqualTo(2)
        assertThat(store.balanceOf("goal")).isEquivalentAccordingToCompareTo(BigDecimal("50"))
        with(store.recurring.getValue("rent")) {
            assertThat(isPaused).isFalse()
            assertThat(isWaiting(month(3), store.wallets.getValue("goal"), dailyWork.times.value)).isTrue()
        }
        // It goes on by itself once there is enough
        store.wallets["goal"] = store.wallets.getValue("goal").copy(balance = BigDecimal("100.00"))
        assertThat(addDue(month(3)).getOrThrow()).isEqualTo(1)
        assertThat(store.balanceOf("goal").signum()).isEqualTo(0)
    }

    @Test
    fun `after a long time everything waits for one answer`() = runTest {
        addDue(month(0)).getOrThrow()
        val later = month(120)
        assertThat(addDue(later).getOrThrow()).isEqualTo(0)
        assertThat(addDue(later + 1).getOrThrow()).isEqualTo(0)
        assertThat(store.transactions).hasSize(1)
        assertThat(store.recurring.getValue("rent").isPaused).isFalse()

        assertThat(answerBacklog.addAll(later).getOrThrow()).isEqualTo(120)
        assertThat(nextIndex).isEqualTo(121)
        assertThat(addDue(month(121)).getOrThrow()).isEqualTo(1)
    }

    @Test
    fun `a clock that is put right leaves nothing behind`() = runTest {
        addDue(month(0)).getOrThrow()
        addDue(month(120)).getOrThrow()
        // As if nothing had happened
        assertThat(addDue(month(1)).getOrThrow()).isEqualTo(1)
        assertThat(nextIndex).isEqualTo(2)
    }

    @Test
    fun `all dates can be skipped together, and that can be taken back`() = runTest {
        store.recurring["bill"] = rent.copy(id = "bill", asksFirst = true)
        addDue(month(0)).getOrThrow()
        val later = month(5)
        addDue(later).getOrThrow()

        val skipped = answerBacklog.skipAll(later).getOrThrow()
        assertThat(nextIndex).isEqualTo(6)
        assertThat(store.recurring.getValue("bill").nextIndex).isEqualTo(0)
        assertThat(addDue(later).getOrThrow()).isEqualTo(0)
        assertThat(store.transactions).hasSize(1)

        answerBacklog.undoSkipAll(skipped, later).getOrThrow()
        assertThat(nextIndex).isEqualTo(1)
        // The question is there again, and nothing was added meanwhile
        assertThat(addDue(later).getOrThrow()).isEqualTo(0)
        assertThat(dailyWork.times.value.isLongAgo(later)).isTrue()
    }

    @Test
    fun `three months without the app are not long, and nothing is cleared away on the day of a long gap`() {
        val day = LocalDays.DAY_MILLIS
        val work = DailyWorkTimes(last = start)
        assertThat(work.isLongAgo(start + 92 * day)).isFalse()
        assertThat(work.isLongAgo(start - 400 * day)).isFalse()
        assertThat(DailyWorkTimes().isLongAgo(start)).isFalse()

        val now = start + 93 * day
        assertThat(work.isLongAgo(now)).isTrue()
        val seen = work.withGapSeen(now)
        assertThat(seen.withGapSeen(now + day / 2)).isEqualTo(seen)
        // Also after the user has answered
        val answered = seen.copy(last = now)
        assertThat(answered.mayClearAway(now + day - 1)).isFalse()
        assertThat(answered.mayClearAway(now + day)).isTrue()
        assertThat(answered.mayClearAway(start)).isTrue()
        // Another gap is a new one
        assertThat(answered.withGapSeen(now + 100 * day).gapSeenAt).isEqualTo(now + 100 * day)
    }
}
