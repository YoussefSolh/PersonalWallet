package com.youssefsolh.personalwallet.domain.shortfall

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.left.Household
import com.youssefsolh.personalwallet.domain.model.AccountType
import com.youssefsolh.personalwallet.domain.usecase.AddDueTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.AnswerBillUseCase
import com.youssefsolh.personalwallet.domain.usecase.WalletBalanceUpdater
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.testutil.FakeAlertStore
import com.youssefsolh.personalwallet.testutil.FixedTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import kotlin.math.abs
import kotlin.random.Random

/** Each event is told of once. The bank has 800 dollars, and the rent of 1000 is due on 1 April 2026. */
class TellShortfallsTest {

    @get:Rule
    val time = FixedTime()

    private val alerts = FakeAlertStore()
    private val home by lazy { household().apply { wallet("bank", "800"); rule("rent", "1000", on = "2026-04-01") } }

    private fun household() = Household(time)

    private suspend fun tell(at: String, isOn: Boolean = true, isShown: Boolean = true): List<String> {
        val told = mutableListOf<String>()
        TellShortfallsUseCase(home.observeShortfalls, alerts)(time.at(at), isOn) { news ->
            if (isShown) told += news.map { "${it.level} ${LocalDate.ofEpochDay(it.day)}" }
            isShown
        }
        return told
    }

    private fun balance(amount: Int) = home.change("bank") { it.copy(balance = BigDecimal(amount)) }

    @Test
    fun `it is told once, also when a little more is missing every day`() = runTest {
        assertThat(tell("2026-03-10T09:00")).containsExactly("ZERO 2026-04-01")
        for (day in 11..31) {
            balance(800 - 10 * day)
            assertThat(tell("2026-03-${day}T09:00")).isEmpty()
        }
    }

    @Test
    fun `what the phone does not show, or is switched off, stays news`() = runTest {
        assertThat(tell("2026-03-10T09:00", isOn = false)).isEmpty()
        assertThat(tell("2026-03-11T09:00", isShown = false)).isEmpty()
        assertThat(tell("2026-03-12T09:00")).hasSize(1)
    }

    @Test
    fun `whoever has cleared it in the app is not told`() = runTest {
        alerts.clear(home.shortfalls("2026-03-10T08:00").map { it.key })
        assertThat(tell("2026-03-10T09:00")).isEmpty()
    }

    @Test
    fun `what was cleared behind the bell stays away while its day moves a little`() = runTest {
        val source = ShortfallAlerts(home.observeShortfalls, alerts)
        suspend fun alert(at: String) = source.observe { time.at(at) }.first().single()
        val first = alert("2026-03-10T08:00")
        alerts.clear(listOf(first.key))
        home.rule("car", "850", on = "2026-03-27")
        assertThat(alert("2026-03-12T08:00").key).isEqualTo(first.key)
        home.rule("car", "850", on = "2026-03-20")
        assertThat(alert("2026-03-12T08:00").key).isNotEqualTo(first.key)
    }

    @Test
    fun `put right for a day it is no news, after a week it is`() = runTest {
        assertThat(tell("2026-03-05T09:00")).hasSize(1)
        balance(1200)
        assertThat(tell("2026-03-06T09:00")).isEmpty()
        balance(900)
        assertThat(tell("2026-03-07T09:00")).isEmpty()
        balance(1200)
        assertThat(tell("2026-03-13T09:00")).isEmpty()
        balance(900)
        assertThat(tell("2026-03-14T09:00")).hasSize(1)
    }

    @Test
    fun `much earlier than told, or the next month, is another event`() = runTest {
        assertThat(tell("2026-03-05T09:00")).containsExactly("ZERO 2026-04-01")
        home.rule("car", "900", on = "2026-03-20")
        assertThat(tell("2026-03-06T09:00")).containsExactly("ZERO 2026-03-20")
        home.store.recurring.remove("car")
        balance(1500)
        assertThat(tell("2026-03-30T09:00")).containsExactly("ZERO 2026-05-01")
    }

    @Test
    fun `an account that only gets low is told again when it falls below zero, not the other way round`() = runTest {
        balance(1100)
        home.change("bank") { it.copy(lowBalance = BigDecimal(200)) }
        assertThat(tell("2026-03-10T09:00")).containsExactly("LOW 2026-04-01")
        balance(900)
        assertThat(tell("2026-03-11T09:00")).containsExactly("ZERO 2026-04-01")
        balance(1100)
        assertThat(tell("2026-03-12T09:00")).isEmpty()
    }

    @Test
    fun `what is doubtful is not told on the phone`() = runTest {
        balance(4800)
        home.earn("2000", "2026-01-25")
        home.earn("2000", "2026-02-25")
        balance(800)
        assertThat(home.shortfalls("2026-03-10T09:00").single().isDoubtful).isTrue()
        assertThat(tell("2026-03-10T09:00")).isEmpty()
        assertThat(tell("2026-03-27T09:00")).hasSize(1)
    }

    /**
     * Half a year in the lives of made-up people with a salary, bills and something bought on most days. Whenever a plan takes an
     * account below zero, it was told before, for about this day. And it is not told more often than there is news.
     */
    @Test
    fun `nobody is surprised, and nobody hears the same twice`() = runTest {
        var falls = 0
        var calm = 0
        for (seed in 0 until 60) {
            val random = Random(seed)
            val home = household()
            home.wallet("bank", "${random.nextInt(300, 2500)}")
            home.wallet("cash", "100")
            home.change("cash") { it.copy(accountType = AccountType.CASH) }
            home.income("salary", "${random.nextInt(1500, 3000)}", on = "2026-01-${random.nextInt(10, 31)}", asksFirst = random.nextBoolean())
            repeat(random.nextInt(1, 6)) { home.rule("bill$it", "${random.nextInt(20, 900)}", on = "2026-01-${random.nextInt(10, 31)}", asksFirst = random.nextBoolean()) }
            val perDay = random.nextInt(1, 40)
            val store = home.store
            val add = AddTransactionUseCase(store.transactionRepository, WalletBalanceUpdater(store.walletRepository, store.currencyRepository), store.runner, store.debitCards)
            val addDue = AddDueTransactionsUseCase(store.recurringRepository, store.walletRepository, add, store.runner, home.dailyWork)
            val answer = AnswerBillUseCase(store.recurringRepository, store.walletRepository, add, store.runner)
            val alerts = FakeAlertStore()
            val tellShortfalls = TellShortfallsUseCase(home.observeShortfalls, alerts)

            val told = mutableListOf<Pair<Long, Long>>()
            val log = mutableListOf<String>()
            val first = home.day("2026-01-09")
            for (day in first..first + 180) {
                val morning = LocalDays.start(day) + 9 * 3_600_000L
                val before = store.balanceOf("bank")
                addDue(morning).getOrThrow()
                tellShortfalls(morning, isOn = true) { news -> told += news.map { day to it.day }; log += news.map { "$day ${it.key} -${it.missing}" }; true }
                for (rule in store.recurring.values.toList().filter { it.asksFirst }) {
                    rule.openDates(until = morning).forEach { answer.add(rule.id, it.index, morning).getOrThrow() }
                }
                if (before.signum() >= 0 && store.balanceOf("bank").signum() < 0) {
                    falls++
                    assertWithMessage("seed $seed, day $day, had $before, told $told, ${store.recurring.values}").that(told.any { (_, about) -> abs(about - day) <= ShortfallNews.SAME_DAYS }).isTrue()
                }
                if (random.nextInt(4) > 0) home.spend("${random.nextInt(1, 2 * perDay + 1)}", LocalDate.ofEpochDay(day).toString() + "T15:00")
            }
            told.zipWithNext { (day, about), (nextDay, nextAbout) ->
                assertWithMessage("seed $seed: ${log}").that(abs(about - nextAbout) > ShortfallNews.SAME_DAYS || nextDay - day >= ShortfallNews.REMEMBERED_DAYS).isTrue()
            }
            // Six months, and never more than one a week
            assertWithMessage("seed $seed").that(told.size).isAtMost(26)
            if (told.isEmpty()) calm++
        }
        assertThat(falls).isAtLeast(30)
        assertThat(calm).isAtLeast(5)
    }
}
