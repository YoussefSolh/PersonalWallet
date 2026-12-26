package com.youssefsolh.personalwallet.presentation.subscriptions

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.subscriptions.ChangeSubscriptionUseCase
import com.youssefsolh.personalwallet.domain.subscriptions.ObserveSubscriptionsUseCase
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.testutil.FakeSubscriptionHints
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal

/** What the buttons of the page do, and that each can be taken back. */
@OptIn(ExperimentalCoroutinesApi::class)
class SubscriptionsViewModelTest {

    @get:Rule
    val time = FixedTime()

    private val dispatcher = UnconfinedTestDispatcher()
    private val store = InMemoryWalletStore()
    private val hints = FakeSubscriptionHints()
    private val savedEntries = SavedEntries()
    private val viewModel by lazy {
        SubscriptionsViewModel(
            ObserveSubscriptionsUseCase(
                store.recurringRepository, mockk { coEvery { getAllCategoriesIncludingDeleted() } returns flowOf(emptyList()) },
                store.walletRepository, store.currencyRepository, store.transactionRepository, hints
            ),
            ChangeSubscriptionUseCase(store.recurringRepository, store.runner), hints, store.recurringRepository, savedEntries, dispatcher
        ).apply { now = { time.at("2026-03-15T09:00") } }
    }

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
        store.addCurrency("USD", "1", isDefault = true)
        store.addWallet("bank", "1000")
        store.recurring["music"] = RecurringTransaction(
            id = "music", amount = BigDecimal("9.99"), type = TransactionType.EXPENSE, description = "Netflix", categoryId = "expense_other",
            fromWalletId = "bank", toWalletId = null, frequency = RecurrenceFrequency.MONTHLY, startDate = time.at("2026-04-01")
        )
    }

    @After
    fun reset() = Dispatchers.resetMain()

    private suspend fun shown() = viewModel.uiState.first { it.subscriptions != null }.subscriptions!!
    private val rule get() = store.recurring.getValue("music")
    private suspend fun undo() = checkNotNull(savedEntries.notice.value?.undo).act()

    @Test
    fun `yes marks it, and that can be taken back`() = runTest(dispatcher) {
        viewModel.accept(shown().suggested.single())
        assertThat(rule.isSubscription).isTrue()
        assertThat(savedEntries.notice.value?.text).isEqualTo(uiText(R.string.subs_marked, UiText.Plain("Netflix")))
        assertThat(undo()).isTrue()
        assertThat(rule.isSubscription).isFalse()
    }

    @Test
    fun `no is remembered, and that can be taken back`() = runTest(dispatcher) {
        viewModel.decline(shown().suggested.single())
        assertThat(rule.isSubscription).isFalse()
        assertThat(hints.declined.value).containsExactly("music")
        assertThat(undo()).isTrue()
        assertThat(hints.declined.value).isEmpty()
    }

    @Test
    fun `cancelled ends it, and that can be taken back`() = runTest(dispatcher) {
        store.recurring["music"] = rule.copy(isSubscription = true)
        viewModel.end(shown().active.single())
        assertThat(rule.hasEnded).isTrue()
        assertThat(undo()).isTrue()
        assertThat(rule.hasEnded).isFalse()
    }

    @Test
    fun `one that is gone by now is told as a failure`() = runTest(dispatcher) {
        val gone = shown().suggested.single()
        store.recurring.clear()
        viewModel.accept(gone)
        assertThat(savedEntries.notice.value?.undo).isNull()
    }
}
