package com.youssefsolh.personalwallet.domain.subscriptions

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.testutil.FakeDailyWork
import com.youssefsolh.personalwallet.domain.usecase.AddDueTransactionsUseCase
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.AnswerBillUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.SaveRecurringTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.UndoAddedBillUseCase
import com.youssefsolh.personalwallet.domain.usecase.UndoSavedEntryUseCase
import com.youssefsolh.personalwallet.domain.usecase.WalletBalanceUpdater
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.testutil.FakeAlertStore
import com.youssefsolh.personalwallet.testutil.FakeSubscriptionHints
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal

/** What subscriptions cost, how one is suggested, and what becomes of its price. */
class SubscriptionsTest {

    @get:Rule
    val time = FixedTime()

    private val store = InMemoryWalletStore()
    private val hints = FakeSubscriptionHints()
    private val updater = WalletBalanceUpdater(store.walletRepository, store.currencyRepository)
    private val add = AddTransactionUseCase(store.transactionRepository, updater, store.runner, store.debitCards)
    private val answer = AnswerBillUseCase(store.recurringRepository, store.walletRepository, add, store.runner)
    private val save = SaveRecurringTransactionUseCase(store.recurringRepository, store.runner, updater)
    private val change = ChangeSubscriptionUseCase(store.recurringRepository, store.runner)
    private val observe = ObserveSubscriptionsUseCase(
        store.recurringRepository,
        mockk { coEvery { getAllCategoriesIncludingDeleted() } returns flowOf(listOf(Category("mine", "Magazines", "📰", "#000000", TransactionType.EXPENSE, parentId = "expense_subscriptions"))) },
        store.walletRepository, store.currencyRepository, store.transactionRepository, hints
    )
    private val now = "2026-03-15T09:00"

    @Before
    fun setup() {
        store.addCurrency("USD", "1", isDefault = true)
        store.addCurrency("EUR", "0.5")
        store.addCurrency("XXX", "0")
        store.addWallet("bank", "1000")
        store.addWallet("euros", "1000", "EUR")
        store.addWallet("odd", "1000", "XXX")
    }

    private fun rule(
        id: String,
        amount: String = "9.99",
        every: RecurrenceFrequency = RecurrenceFrequency.MONTHLY,
        on: String = "2026-04-01",
        wallet: String = "bank",
        category: String = "expense_other",
        isSubscription: Boolean = true,
        change: RecurringTransaction.() -> RecurringTransaction = { this }
    ) {
        store.recurring[id] = RecurringTransaction(
            id = id, amount = BigDecimal(amount), type = TransactionType.EXPENSE, description = id, categoryId = category, fromWalletId = wallet,
            toWalletId = null, frequency = every, startDate = time.at(on), isSubscription = isSubscription
        ).change()
    }

    private fun stored(id: String) = store.recurring.getValue(id)
    private suspend fun list(at: String = now) = observe { time.at(at) }.first()
    private fun List<Subscription>.ids() = map { it.rule.id }

    private fun assertPrice(id: String, amount: String, before: String?, since: String?) = with(stored(id)) {
        assertThat(this.amount).isEquivalentAccordingToCompareTo(BigDecimal(amount))
        if (before == null) assertThat(previousAmount).isNull() else assertThat(previousAmount).isEquivalentAccordingToCompareTo(BigDecimal(before))
        assertThat(amountChangedOn).isEqualTo(since?.let { LocalDays.number(time.at(it)) })
    }

    // The cost

    @Test
    fun `every repetition costs what it adds up to in a year`() = runTest {
        mapOf(
            RecurrenceFrequency.DAILY to "365", RecurrenceFrequency.WEEKLY to "52", RecurrenceFrequency.EVERY_TWO_WEEKS to "26",
            RecurrenceFrequency.MONTHLY to "12", RecurrenceFrequency.YEARLY to "1"
        ).forEach { (every, year) ->
            assertThat(SubscriptionRules.yearly(BigDecimal.ONE, every)).isEquivalentAccordingToCompareTo(BigDecimal(year))
        }
        assertThat(RecurrenceFrequency.entries).hasSize(5)
    }

    @Test
    fun `the most expensive comes first, in the main currency, and what has no rate is in no sum`() = runTest {
        rule("music", "10")
        rule("storage", "100", RecurrenceFrequency.YEARLY)
        rule("news", "6", wallet = "euros")
        rule("odd", "500", wallet = "odd")
        with(list()) {
            assertThat(active.ids()).containsExactly("news", "music", "storage", "odd").inOrder()
            assertThat(perYear).isEquivalentAccordingToCompareTo(BigDecimal("364"))
            assertThat(perMonth).isEquivalentAccordingToCompareTo(BigDecimal("30.33"))
            assertThat(withoutRate).containsExactly("XXX")
            assertThat(isAbout).isTrue()
        }
    }

    @Test
    fun `what is paused or has ended costs nothing and stays`() = runTest {
        rule("paused") { copy(isPaused = true) }
        rule("ended", on = "2025-01-01") { copy(nextIndex = 3, endDate = time.at("2025-03-01")) }
        rule("ended later", on = "2025-01-01") { copy(nextIndex = 4, endDate = time.at("2025-04-01")) }
        with(list()) {
            assertThat(active).isEmpty()
            assertThat(paused.ids()).containsExactly("paused")
            assertThat(ended.ids()).containsExactly("ended later", "ended").inOrder()
            assertThat(perYear.signum()).isEqualTo(0)
        }
    }

    // Suggestions

    @Test
    fun `likely ones are suggested, and nothing is marked by itself`() = runTest {
        rule("Netflix", isSubscription = false)
        rule("Zeitung (Abo)", isSubscription = false)
        rule("Подписка на музыку", isSubscription = false)
        rule("اشتراك الجريدة", isSubscription = false)
        rule("যেকোনো সাবস্ক্রিপশন", isSubscription = false)
        rule("视频会员", isSubscription = false)
        rule("Whatever", category = "expense_subscriptions", isSubscription = false)
        rule("Weekly paper", category = "mine", isSubscription = false)
        val likely = store.recurring.keys.toList()
        rule("Rent", isSubscription = false)
        rule("About the house", isSubscription = false)
        rule("Premium", category = "expense_insurance", isSubscription = false)
        rule("Loan", category = "loan_repaid", isSubscription = false)
        rule("Netflix for ever", isSubscription = false) { copy(isPaused = true) }
        rule("Netflix gift card", isSubscription = false) { copy(type = TransactionType.INCOME, fromWalletId = null, toWalletId = "bank") }
        rule("TV on instalments, streaming", isSubscription = false) { copy(instalmentTotal = BigDecimal(100), endDate = time.at("2026-09-01")) }
        with(list()) {
            assertThat(suggested.ids()).containsExactlyElementsIn(likely)
            assertThat(active).isEmpty()
            assertThat(perYear.signum()).isEqualTo(0)
        }
        hints.decline("Netflix", store.recurring.keys)
        assertThat(list().suggested.ids()).doesNotContain("Netflix")
        change.mark("Whatever", time.at(now)).getOrThrow()
        assertThat(list().active.ids()).containsExactly("Whatever")
    }

    @Test
    fun `paying back a loan is never one, even when it is marked`() = runTest {
        rule("Loan", category = "loan_repaid")
        assertThat(list().isEmpty).isTrue()
    }

    // Prices

    @Test
    fun `a bill that costs something else has a new price, and undoing takes it back`() = runTest {
        rule("music", "9.99", on = "2026-02-01") { copy(asksFirst = true, nextIndex = 1) }
        val before = stored("music")
        val undo = UndoAddedBillUseCase(answer, UndoSavedEntryUseCase(store.transactionRepository, DeleteTransactionUseCase(store.transactionRepository, updater, store.runner), updater, store.runner), store.runner, store.recurringRepository)
        var added: Transaction? = null
        answer.add("music", 1, time.at("2026-03-02T09:00"), BigDecimal("11.99")) { added = it }.getOrThrow()
        assertPrice("music", "11.99", before = "9.99", since = "2026-03-01")
        assertThat(undo("music", 1, added!!, time.at("2026-03-02T09:01"), before).getOrThrow()).isTrue()
        assertThat(stored("music").nextIndex).isEqualTo(1)
        assertPrice("music", "9.99", before = null, since = null)
    }

    @Test
    fun `a bill that is no subscription costs something else every time`() = runTest {
        rule("power", "80", on = "2026-02-01", isSubscription = false) { copy(asksFirst = true, nextIndex = 1) }
        answer.add("power", 1, time.at("2026-03-02T09:00"), BigDecimal("91")).getOrThrow()
        assertPrice("power", "80", before = null, since = null)
    }

    @Test
    fun `an instance paid with the usual amount changes no price`() = runTest {
        rule("music", "9.99", on = "2026-02-01") { copy(asksFirst = true, nextIndex = 1, previousAmount = BigDecimal("7"), amountChangedOn = LocalDays.number(time.at("2026-02-01"))) }
        answer.add("music", 1, time.at("2026-03-02T09:00"), BigDecimal("9.990")).getOrThrow()
        assertPrice("music", "9.99", before = "7", since = "2026-02-01")
    }

    @Test
    fun `a new amount in the form holds from the next date on, and a slip is no price`() = runTest {
        rule("music", "9.99", on = "2026-02-01") { copy(nextIndex = 2) }
        suspend fun type(amount: String, isSameCurrency: Boolean = true) =
            save.update(stored("music").copy(amount = BigDecimal(amount), previousAmount = null, amountChangedOn = null), keepSchedule = true, now = time.at(now), isSameCurrency = isSameCurrency).getOrThrow()
        type("119.9")
        assertPrice("music", "119.9", before = "9.99", since = "2026-04-01")
        type("11.99")
        assertPrice("music", "11.99", before = "9.99", since = "2026-04-01")
        // Nothing else was changed, and the note stays
        type("11.99")
        assertPrice("music", "11.99", before = "9.99", since = "2026-04-01")
        type("9.99")
        assertPrice("music", "9.99", before = null, since = null)
        type("20", isSameCurrency = false)
        assertPrice("music", "20", before = null, since = null)
    }

    @Test
    fun `one that was never paid had no other price`() = runTest {
        rule("music", "9.99")
        assertThat(SubscriptionRules.withPrice(stored("music"), BigDecimal(5), 0).previousAmount).isNull()
    }

    @Test
    fun `an entry that the user has corrected offers its amount as the price`() = runTest {
        rule("music", "9.99", on = "2026-02-01")
        val addDue = AddDueTransactionsUseCase(
            store.recurringRepository, store.walletRepository, add, store.runner, FakeDailyWork()
        )
        addDue(time.at(now)).getOrThrow()
        assertThat(list().active.single().otherPrice).isNull()
        val last = store.transactions.values.last()
        store.transactions[last.id] = last.copy(amount = BigDecimal("11.99"))
        val other = list().active.single().otherPrice!!
        assertThat(other.amount).isEquivalentAccordingToCompareTo(BigDecimal("11.99"))
        val changed = change.usePrice("music", other, time.at(now)).getOrThrow()
        assertPrice("music", "11.99", before = "9.99", since = "2026-03-01")
        assertThat(list().active.single().otherPrice).isNull()
        assertThat(change.undo(changed).getOrThrow()).isTrue()
        assertPrice("music", "9.99", before = null, since = null)
    }

    // The end

    @Test
    fun `one that is cancelled comes no more, whenever that is said`() = runTest {
        rule("music", on = "2026-02-20") { copy(nextIndex = 1) }
        rule("waits", on = "2026-01-15") { copy(nextIndex = 2, asksFirst = true) }
        rule("late", on = "2026-01-15") { copy(nextIndex = 1, asksFirst = true) }
        rule("not begun", on = "2026-05-01")
        for (id in store.recurring.keys.toList()) {
            val before = stored(id)
            val changed = change.end(id, time.at(now)).getOrThrow()
            assertWithMessage(id).that(stored(id).hasEnded).isTrue()
            assertWithMessage(id).that(stored(id).openDates(until = time.at("2030-01-01"))).isEmpty()
            assertThat(list().ended.ids()).contains(id)
            assertThat(change.undo(changed).getOrThrow()).isTrue()
            assertThat(stored(id).endDate).isEqualTo(before.endDate)
        }
    }

    @Test
    fun `undoing keeps what was booked since, and does nothing after another change`() = runTest {
        rule("music")
        val changed = change.mark("music", time.at(now)).getOrThrow()
        store.recurring["music"] = stored("music").copy(nextIndex = 4)
        assertThat(change.undo(changed).getOrThrow()).isTrue()
        assertThat(stored("music").nextIndex).isEqualTo(4)
        val ended = change.end("music", time.at(now)).getOrThrow()
        store.recurring["music"] = stored("music").copy(amount = BigDecimal(3))
        assertThat(change.undo(ended).getOrThrow()).isFalse()
    }

    // Free trials

    @Test
    fun `the end of a free trial is told of once, some days before`() = runTest {
        val alerts = FakeAlertStore()
        val tellTrials = TellTrialsUseCase(store.recurringRepository, alerts)
        suspend fun tell(at: String, isOn: Boolean = true, isShown: Boolean = true): Int {
            var told = 0
            tellTrials(time.at(at), isOn) { if (isShown) told = it.size; isShown }
            return told
        }
        val last = LocalDays.number(time.at("2026-03-31"))
        rule("music") { copy(trialEndsOn = last) }
        rule("cancelled") { SubscriptionRules.ended(copy(trialEndsOn = last), time.at(now)) }
        rule("no more") { copy(trialEndsOn = last, isSubscription = false) }
        assertThat(list().active.single().trialEndsOn).isEqualTo(last)
        assertThat(tell("2026-03-27T09:00")).isEqualTo(0)
        assertThat(tell("2026-03-28T09:00", isOn = false)).isEqualTo(0)
        assertThat(tell("2026-03-28T09:00", isShown = false)).isEqualTo(0)
        assertThat(tell("2026-03-29T09:00")).isEqualTo(1)
        assertThat(tell("2026-03-30T09:00")).isEqualTo(0)
        assertThat(tell("2026-03-31T09:00")).isEqualTo(0)
        // Entered on its last day
        rule("late") { copy(trialEndsOn = last) }
        assertThat(tell("2026-03-31T10:00")).isEqualTo(1)
        assertThat(tell("2026-04-01T09:00")).isEqualTo(0)
        assertThat(alerts.marks.value.told).isEmpty()
        assertThat(list("2026-04-01T09:00").active.first().trialEndsOn).isNull()
    }
}
