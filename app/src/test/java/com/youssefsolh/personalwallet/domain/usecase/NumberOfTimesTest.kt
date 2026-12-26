package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.util.BackupFormat
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.RuleSchedule
import com.youssefsolh.personalwallet.domain.util.requireWithinLimits
import com.youssefsolh.personalwallet.testutil.FakeDailyWork
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal

/** A recurring transaction that runs a number of times runs exactly so often, whatever happens to it in between. */
class NumberOfTimesTest {

    @get:Rule
    val time = FixedTime("Europe/Berlin")

    private val store = InMemoryWalletStore()
    private val updater = WalletBalanceUpdater(store.walletRepository, store.currencyRepository)
    private val add = AddTransactionUseCase(store.transactionRepository, updater, store.runner, store.debitCards)
    private val dailyWork = FakeDailyWork()
    private val addDue = AddDueTransactionsUseCase(store.recurringRepository, store.walletRepository, add, store.runner, dailyWork)
    private val answer = AnswerBillUseCase(store.recurringRepository, store.walletRepository, add, store.runner)
    private val save = SaveRecurringTransactionUseCase(store.recurringRepository, store.runner, updater)

    @Before
    fun setUp() {
        store.addCurrency("USD", "1", isDefault = true)
        store.addWallet("cash", "5000.00")
    }

    private fun rule(start: String, frequency: RecurrenceFrequency = RecurrenceFrequency.MONTHLY, asksFirst: Boolean = false) =
        RecurringTransaction(
            id = "r", amount = BigDecimal("100.00"), type = TransactionType.EXPENSE, description = "Sofa", categoryId = "home",
            fromWalletId = "cash", toWalletId = null, frequency = frequency, startDate = time.at(start), asksFirst = asksFirst
        )

    private suspend fun create(rule: RecurringTransaction, times: Int, now: String) =
        save.create(rule, time.at(now), times).getOrThrow()

    /** As the form does it: with the date that comes next in the place of the first. */
    private suspend fun change(
        times: Int?,
        now: String,
        keepSchedule: Boolean = true,
        change: (RecurringTransaction) -> RecurringTransaction = { it }
    ) = save.update(change(stored.copy(startDate = stored.nextDate, endDate = null)), keepSchedule, time.at(now), times).getOrThrow()

    private val stored get() = store.recurring.getValue("r")

    /** The app has done its daily work in the weeks before, too. Otherwise it would ask first. */
    private suspend fun open(now: String): Int {
        val moment = time.at(now)
        val before = generateSequence((dailyWork.times.value.last ?: moment) + 30 * LocalDays.DAY_MILLIS) { it + 30 * LocalDays.DAY_MILLIS }
        return before.takeWhile { it < moment }.toList().plus(moment).sumOf { addDue(it).getOrThrow() }
    }

    private fun days() = store.transactions.values.map { LocalDays.number(it.timestamp) }

    private fun progress() = stored.nextIndex to stored.times

    @Test
    fun `every rule runs as often as it was told to`() = runBlocking {
        for (start in listOf("2027-12-28", "2027-12-29", "2027-12-30", "2027-12-31", "2028-01-31", "2028-02-29", "2026-03-28", "2026-10-24")) {
            for (frequency in RecurrenceFrequency.entries) {
                for (times in listOf(1, 2, 3, 12, 13)) {
                    store.transactions.clear()
                    create(rule("${start}T23:45", frequency), times, now = start)
                    val name = "$times times $frequency from $start"
                    assertWithMessage(name).that(progress()).isEqualTo(0 to times)
                    assertWithMessage(name).that(stored.runsNumberOfTimes).isTrue()
                    assertWithMessage(name).that(stored.amountToCome).isEqualTo(BigDecimal("100.00") * times.toBigDecimal())

                    open("2060-01-01")
                    assertWithMessage(name).that(days().distinct()).hasSize(times)
                    assertWithMessage(name).that(stored.hasEnded).isTrue()
                    assertWithMessage(name).that(stored.amountToCome!!.signum()).isEqualTo(0)
                }
            }
        }
    }

    @Test
    fun `at the ends of months the last one is where it belongs`() = runBlocking {
        create(rule("2026-10-31T09:00"), times = 5, now = "2026-10-01")
        assertThat(stored.endDate).isEqualTo(time.at("2027-02-28T09:00"))
        open("2026-12-01")
        assertThat(progress()).isEqualTo(2 to 5)
        // Looked at from February it would seem to be a rule for the 28th
        open("2027-02-28")
        assertThat(stored.hasEnded).isTrue()
        assertThat(store.balanceOf("cash")).isEqualTo(BigDecimal("4500.00"))
    }

    @Test
    fun `one that is skipped was one of them`() = runBlocking {
        create(rule("2026-01-10T09:00", asksFirst = true), times = 3, now = "2026-01-01")
        answer.add("r", 0, time.at("2026-01-10T12:00")).getOrThrow()
        answer.skip("r", 1, time.at("2026-02-10T12:00")).getOrThrow()
        assertThat(progress()).isEqualTo(2 to 3)
        assertThat(stored.amountToCome).isEqualTo(BigDecimal("100.00"))

        answer.undoSkip("r", 1, time.at("2026-02-10T12:01")).getOrThrow()
        assertThat(progress()).isEqualTo(1 to 3)
        answer.skip("r", 1, time.at("2026-02-10T12:02")).getOrThrow()
        answer.add("r", 2, time.at("2026-03-10T12:00")).getOrThrow()
        assertThat(stored.hasEnded).isTrue()
        assertThat(store.transactions).hasSize(2)
    }

    @Test
    fun `with another date it goes on counting`() = runBlocking {
        create(rule("2026-01-01T09:00"), times = 12, now = "2026-01-01")
        open("2026-03-01")
        assertThat(progress()).isEqualTo(3 to 12)

        // From April on it is the 5th
        change(times = 12, now = "2026-03-02", keepSchedule = false) { it.copy(startDate = time.at("2026-04-05T09:00")) }
        assertThat(progress()).isEqualTo(3 to 12)
        assertThat(stored.nextDate).isEqualTo(time.at("2026-04-05T09:00"))
        assertThat(stored.endDate).isEqualTo(time.at("2026-12-05T09:00"))

        // And then every week
        change(times = 12, now = "2026-03-02", keepSchedule = false) { it.copy(frequency = RecurrenceFrequency.WEEKLY) }
        assertThat(progress()).isEqualTo(3 to 12)
        assertThat(stored.nextDate).isEqualTo(time.at("2026-04-05T09:00"))
        open("2027-01-01")
        assertThat(store.transactions).hasSize(12)
    }

    @Test
    fun `where nobody can count back, what is left stays right`() = runBlocking {
        create(rule("2026-02-28T09:00"), times = 6, now = "2026-02-28")
        open("2026-02-28")
        // There is no day in February that comes before the 31st of March
        change(times = 6, now = "2026-03-01", keepSchedule = false) { it.copy(startDate = time.at("2026-03-31T09:00")) }
        assertThat(progress()).isEqualTo(0 to 5)
        assertThat(stored.nextDate).isEqualTo(time.at("2026-03-31T09:00"))
        open("2027-01-01")
        assertThat(store.transactions).hasSize(6)
        assertThat(days().last()).isEqualTo(LocalDays.number(time.at("2026-07-31")))
    }

    @Test
    fun `a pause does not use any of them up`() = runBlocking {
        create(rule("2026-01-01T09:00"), times = 12, now = "2026-01-01")
        open("2026-03-01")
        change(times = 12, now = "2026-03-02") { it.copy(isPaused = true) }
        assertThat(stored.endDate).isEqualTo(time.at("2026-12-01T09:00"))
        open("2026-08-20")
        assertThat(store.transactions).hasSize(3)

        change(times = 12, now = "2026-08-20") { it.copy(isPaused = false) }
        assertThat(progress()).isEqualTo(3 to 12)
        assertThat(stored.nextDate).isEqualTo(time.at("2026-09-01T09:00"))
        assertThat(stored.endDate).isEqualTo(time.at("2027-05-01T09:00"))
        open("2028-01-01")
        assertThat(store.transactions).hasSize(12)
    }

    @Test
    fun `until a last day the dates of a pause are left out`() = runBlocking {
        save.create(rule("2026-01-01T09:00").copy(endDate = time.at("2026-12-01T20:00")), time.at("2026-01-01")).getOrThrow()
        open("2026-03-01")
        assertThat(progress()).isEqualTo(3 to 12)
        val end = stored.endDate
        save.update(stored.copy(isPaused = true), keepSchedule = true, now = time.at("2026-03-02")).getOrThrow()
        save.update(stored.copy(isPaused = false), keepSchedule = true, now = time.at("2026-08-20")).getOrThrow()
        assertThat(stored.endDate).isEqualTo(end)
        open("2028-01-01")
        assertThat(store.transactions).hasSize(3 + 4)
    }

    @Test
    fun `one that is over goes on when there are to be more`() = runBlocking {
        create(rule("2026-01-01T09:00"), times = 2, now = "2026-01-01")
        open("2026-06-15")
        assertThat(stored.hasEnded).isTrue()

        // Only another name: it stays over, and ended when it ended
        change(times = 2, now = "2026-06-15") { it.copy(description = "Old sofa") }
        assertThat(stored.hasEnded).isTrue()
        assertThat(stored.endDate).isEqualTo(time.at("2026-02-01T09:00"))

        change(times = 4, now = "2026-06-15")
        assertThat(progress()).isEqualTo(2 to 4)
        assertThat(stored.nextDate).isEqualTo(time.at("2026-07-01T09:00"))
        open("2027-01-01")
        assertThat(store.transactions).hasSize(4)
    }

    @Test
    fun `a bill that began earlier has had its first ones`() = runBlocking {
        create(rule("2026-01-10T09:00", asksFirst = true), times = 12, now = "2026-04-20")
        assertThat(progress()).isEqualTo(3 to 12)
        assertThat(stored.nextDate).isEqualTo(time.at("2026-04-10T09:00"))
    }

    @Test
    fun `a day that was picked stays a day, even if it is one of the dates`() = runBlocking {
        val lastDay = time.at("2026-12-01T09:00")
        save.create(rule("2026-01-01T09:00").copy(endDate = lastDay), time.at("2026-01-01")).getOrThrow()
        assertThat(stored.runsNumberOfTimes).isFalse()
        assertThat(LocalDays.number(stored.endDate!!)).isEqualTo(LocalDays.number(lastDay))
        assertThat(stored.times).isEqualTo(12)
    }

    @Test
    fun `the last of as many as possible still fits into a backup`() = runBlocking {
        for (frequency in RecurrenceFrequency.entries) {
            // The last day that the calendar in the form offers
            create(rule("2100-12-31T23:59", frequency), times = RuleSchedule.mostTimes(frequency), now = "2026-01-01")
            BackupData(wallets = emptyList(), transactions = emptyList(), categories = emptyList(), recurring = listOf(stored)).requireWithinLimits()
        }
    }

    @Test
    fun `it survives a backup and another time zone`() = runBlocking {
        create(rule("2026-01-31T22:30"), times = 12, now = "2026-01-31")
        open("2026-03-01")
        val backup = BackupFormat.encode(BackupData(wallets = emptyList(), transactions = emptyList(), categories = emptyList(), recurring = listOf(stored)))
        val restored = BackupFormat.decode(backup).recurring.single()
        assertThat(restored).isEqualTo(stored)
        assertThat(restored.nextIndex to restored.times).isEqualTo(2 to 12)
        assertThat(restored.runsNumberOfTimes).isTrue()

        for (zone in listOf("America/New_York", "Asia/Tokyo", "Africa/Cairo", "Pacific/Auckland")) {
            time.moveTo(zone)
            assertWithMessage(zone).that(restored.times).isEqualTo(12)
        }
    }
}
