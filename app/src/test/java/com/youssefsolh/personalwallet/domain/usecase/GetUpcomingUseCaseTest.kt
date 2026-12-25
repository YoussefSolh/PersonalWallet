package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.testutil.FakeDailyWork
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

class GetUpcomingUseCaseTest {

    @get:Rule
    val time = FixedTime()

    private val store = InMemoryWalletStore()
    private val categories: CategoryRepository = mockk()
    private val upcoming = GetUpcomingUseCase(store.recurringRepository, categories, store.walletRepository, FakeDailyWork())
    private val rent = Category(id = "rent", name = "Rent", icon = "🏠", color = "#000000", type = TransactionType.EXPENSE)

    @Before
    fun setup() {
        store.addWallet("bank", "1000.00")
        coEvery { categories.getAllCategoriesIncludingDeleted() } returns flowOf(listOf(rent))
    }

    private fun rule(id: String, date: String, change: RecurringTransaction.() -> RecurringTransaction = { this }) {
        store.recurring[id] = RecurringTransaction(
            id = id, amount = BigDecimal.TEN, type = TransactionType.EXPENSE, description = id, categoryId = "rent",
            fromWalletId = "bank", toWalletId = null, frequency = RecurrenceFrequency.MONTHLY, startDate = time.at(date)
        ).change()
    }

    private suspend fun observe(now: String, days: Int = 7) = upcoming.observe(days) { time.at(now) }.first()

    @Test
    fun `it has what comes up to the end of the last day, the waiting bills first`() = runTest {
        rule("seventh day", "2026-03-22T23:30")
        rule("eighth day", "2026-03-23T00:00")
        rule("tomorrow", "2026-03-16T08:00")
        rule("waiting", "2026-03-12T10:00") { copy(asksFirst = true) }
        rule("waiting longer", "2026-02-20T10:00") { copy(asksFirst = true) }
        rule("bill to come", "2026-03-18T10:00") { copy(asksFirst = true) }

        val entries = observe(now = "2026-03-15T22:00")

        assertThat(entries.map { it.rule.id })
            .containsExactly("waiting longer", "waiting", "tomorrow", "bill to come", "seventh day").inOrder()
        assertThat(entries.filter { it.isWaiting }.map { it.rule.id }).containsExactly("waiting longer", "waiting")
        assertThat(entries.first().date).isEqualTo(time.at("2026-02-20T10:00"))
        assertThat(entries.first().category).isEqualTo(rent)
        assertThat(entries.first().fromWallet?.id).isEqualTo("bank")
    }

    @Test
    fun `paused rules and rules that have ended are left out`() = runTest {
        rule("paused", "2026-03-16T08:00") { copy(isPaused = true) }
        rule("ended", "2026-02-16T08:00") { copy(nextIndex = 1, endDate = time.at("2026-03-15")) }
        rule("last time", "2026-02-16T08:00") { copy(nextIndex = 1, endDate = time.at("2026-03-16")) }
        assertThat(observe(now = "2026-03-15T12:00").map { it.rule.id }).containsExactly("last time")
    }

    @Test
    fun `it shows a deleted wallet as missing`() = runTest {
        rule("lost", "2026-03-16T08:00") { copy(fromWalletId = "gone", categoryId = "unknown") }
        with(observe(now = "2026-03-15T12:00").single()) {
            assertThat(fromWallet).isNull()
            assertThat(category).isNull()
        }
    }

    @Test
    fun `with no days ahead it has only today`() = runTest {
        rule("today", "2026-03-15T23:00")
        rule("tomorrow", "2026-03-16T00:00")
        assertThat(observe(now = "2026-03-15T01:00", days = 0).map { it.rule.id }).containsExactly("today")
    }
}
