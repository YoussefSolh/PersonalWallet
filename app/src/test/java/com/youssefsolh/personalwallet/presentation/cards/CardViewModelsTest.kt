package com.youssefsolh.personalwallet.presentation.cards

import com.youssefsolh.personalwallet.domain.repository.AlertMarks
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.reminders.ReminderNotifier
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.InstalmentsUseCase
import com.youssefsolh.personalwallet.domain.usecase.ObserveCardUseCase
import com.youssefsolh.personalwallet.domain.usecase.WalletBalanceUpdater
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.entry.savedEntryText
import com.youssefsolh.personalwallet.testutil.FakeAlertStore
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal
import java.time.LocalDate

/** The page of a card and the form that pays it, on the real rules with the data in memory. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class CardViewModelsTest {

    private val dispatcher = StandardTestDispatcher()
    private val store = InMemoryWalletStore()
    private val updater = WalletBalanceUpdater(store.walletRepository, store.currencyRepository)
    private val add = AddTransactionUseCase(store.transactionRepository, updater, store.runner, store.debitCards)
    private val delete = DeleteTransactionUseCase(store.transactionRepository, updater, store.runner)
    private val instalments = InstalmentsUseCase(store.recurringRepository, store.transactionRepository, add, delete, store.runner)
    private val observe = ObserveCardUseCase(
        store.walletRepository, store.transactionRepository, store.recurringRepository,
        mockk { coEvery { getAllCategoriesIncludingDeleted() } returns flowOf(emptyList()) }
    )
    private val savedEntries = SavedEntries()
    private val now = System.currentTimeMillis()

    private val alerts = FakeAlertStore()
    private val notifier: ReminderNotifier = mockk(relaxed = true)
    private val pay = PayCardViewModel(
        observe, store.walletRepository, store.transactionRepository, store.currencyRepository, add, savedEntries, alerts, notifier
    )
    private val state get() = pay.uiState.value

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
        store.addCurrency("USD", "1", isDefault = true)
        store.addCurrency("EUR", "0.5")
        store.addCurrency("XXX", "0")
        store.addWallet("euros", "500", "EUR")
        store.addWallet("bank", "500")
        store.addWallet("card", "0")
        // The last bill was made yesterday
        val statementDay = LocalDate.ofEpochDay(LocalDays.number(now) - 1).dayOfMonth
        store.wallets["card"] = store.wallets.getValue("card").copy(
            kind = WalletKind.CARD, statementDay = statementDay, dueDay = 15, creditLimit = BigDecimal("1000")
        )
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private suspend fun spend(amount: String, daysAgo: Int) = add(
        Transaction(
            id = "t$amount", amount = BigDecimal(amount), type = TransactionType.EXPENSE, description = amount, categoryId = "food",
            fromWalletId = "card", toWalletId = null, timestamp = now - daysAgo * LocalDays.DAY_MILLIS
        )
    ).getOrThrow()

    private fun balance(id: String) = store.balanceOf(id).stripTrailingZeros().toPlainString()

    @Test
    fun `the bill is filled in, and paying it is a transfer`() = runTest(dispatcher) {
        spend("80.00", daysAgo = 3)
        spend("30.00", daysAgo = 0)
        pay.start("card")
        advanceUntilIdle()
        assertThat(state.payments).containsExactly(CardPayment.BILL, CardPayment.EVERYTHING).inOrder()
        assertThat(state.payment).isEqualTo(CardPayment.BILL)
        // The one in the currency of the card, though it is not the first
        assertThat(state.transfer.fromWalletId).isEqualTo("bank")
        assertThat(state.wallets.map { it.id }).containsExactly("euros", "bank").inOrder()
        assertThat(state.transfer.amount).isEqualTo("80.00")

        pay.onPaymentChosen(CardPayment.EVERYTHING)
        assertThat(state.transfer.amount).isEqualTo("110.00")
        pay.onPaymentChosen(CardPayment.BILL)
        pay.save()
        pay.save()
        advanceUntilIdle()

        assertThat(state.isSaved).isTrue()
        assertThat(balance("bank")).isEqualTo("420")
        assertThat(balance("card")).isEqualTo("-30")
        val payment = store.transactions.getValue(savedEntries.notice.value!!.entry!!.transaction.id)
        assertThat(payment.type).isEqualTo(TransactionType.TRANSFER)
        assertThat(savedEntries.notice.value!!.text)
            .isEqualTo(savedEntryText(payment, null, store.wallets.getValue("bank"), store.wallets.getValue("card")))
        assertThat(observe("card").first()!!.standing.due.signum()).isEqualTo(0)
    }

    @Test
    fun `opened from a reminder, it notes which bill was answered with which transfer`() = runTest(dispatcher) {
        spend("80.00", daysAgo = 3)
        pay.start("card", closingDay = 20_500)
        advanceUntilIdle()
        assertThat(alerts.marks.value.answered).isEmpty()
        pay.onAmountChanged("50")
        pay.save()
        advanceUntilIdle()
        assertThat(alerts.marks.value.answered)
            .containsExactly("card/card/20500", savedEntries.notice.value!!.entry!!.transaction.id)
        // It names an amount that is not right any more
        verify { notifier.removeCard("card") }
    }

    @Test
    fun `whoever pays a part of a bill that is due already hears of the rest, also without a reminder`() = runTest(dispatcher) {
        spend("80.00", daysAgo = 40)
        for ((dueDay, isNoted) in listOf(LocalDate.ofEpochDay(LocalDays.number(now)).dayOfMonth to true, null to false)) {
            store.wallets["card"] = store.wallets.getValue("card").copy(dueDay = dueDay)
            val form = PayCardViewModel(
                observe, store.walletRepository, store.transactionRepository, store.currencyRepository, add, savedEntries, alerts, notifier
            )
            alerts.marks.value = AlertMarks()
            form.start("card")
            advanceUntilIdle()
            form.onAmountChanged("10")
            form.save()
            advanceUntilIdle()
            assertThat(form.uiState.value.isSaved).isTrue()
            assertThat(alerts.marks.value.answered.isNotEmpty()).isEqualTo(isNoted)
        }
    }

    @Test
    fun `from a wallet in another currency, just what is owed arrives`() = runTest(dispatcher) {
        spend("80.01", daysAgo = 3)
        pay.start("card")
        advanceUntilIdle()
        pay.onWalletSelected(store.wallets.getValue("euros"))
        assertThat(state.transfer.amount).isEqualTo("40.01")
        assertThat(state.transfer.received).isEqualTo("80.01")
        pay.save()
        advanceUntilIdle()
        assertThat(balance("card")).isEqualTo("0")
        assertThat(balance("euros")).isEqualTo("459.99")
    }

    @Test
    fun `without a rate the user says what leaves the wallet`() = runTest(dispatcher) {
        store.addWallet("points", "9000", "XXX")
        spend("80", daysAgo = 3)
        pay.start("card")
        advanceUntilIdle()
        pay.onWalletSelected(store.wallets.getValue("points"))
        assertThat(state.transfer.amount).isEmpty()
        assertThat(state.transfer.received).isEqualTo("80.00")
        pay.save()
        assertThat(state.transfer.amountError).isNotNull()
        pay.onAmountChanged("7000")
        // It is still there when the amount is typed first and the other one after it
        pay.onReceivedChanged("80")
        pay.save()
        advanceUntilIdle()
        assertThat(balance("card")).isEqualTo("0")
        assertThat(balance("points")).isEqualTo("2000")
    }

    @Test
    fun `an amount the user has typed stays when another wallet is chosen`() = runTest(dispatcher) {
        spend("80", daysAgo = 3)
        pay.start("card")
        advanceUntilIdle()
        pay.onAmountChanged("25")
        assertThat(state.payment).isEqualTo(CardPayment.OTHER)
        pay.onWalletSelected(store.wallets.getValue("euros"))
        assertThat(state.transfer.amount).isEqualTo("25")
        assertThat(state.transfer.received).isEqualTo("50.00")
    }

    @Test
    fun `a rate that was tapped stays when the amount is typed anew, and goes with another choice`() = runTest(dispatcher) {
        store.currencies["EUR"] = store.currencies.getValue("EUR").copy(secondRate = BigDecimal("0.25"))
        spend("80", daysAgo = 3)
        pay.start("card")
        advanceUntilIdle()
        pay.onWalletSelected(store.wallets.getValue("euros"))
        assertThat(state.transfer.amount).isEqualTo("40.00")
        pay.onReceivedChanged("160.00")
        pay.onAmountChanged("20")
        assertThat(state.transfer.received).isEqualTo("80.00")
        pay.onPaymentChosen(CardPayment.BILL)
        assertThat(state.transfer.amount).isEqualTo("40.00")
        assertThat(state.transfer.received).isEqualTo("80.00")
        pay.onAmountChanged("20")
        assertThat(state.transfer.received).isEqualTo("40.00")
    }

    @Test
    fun `the wallet of the last payment is chosen again`() = runTest(dispatcher) {
        spend("80", daysAgo = 40)
        add(
            Transaction(
                id = "before", amount = BigDecimal("10"), type = TransactionType.TRANSFER, description = "", categoryId = "transfer",
                fromWalletId = "euros", toWalletId = "card", timestamp = now - LocalDays.DAY_MILLIS
            )
        ).getOrThrow()
        pay.start("card")
        advanceUntilIdle()
        assertThat(state.transfer.fromWalletId).isEqualTo("euros")
        assertThat(state.transfer.received).isEqualTo("60.00")
    }

    @Test
    fun `without a bill all that is owed is filled in, and with nothing owed nothing`() = runTest(dispatcher) {
        pay.start("card")
        advanceUntilIdle()
        assertThat(state.payments).isEmpty()
        assertThat(state.transfer.amount).isEmpty()

        spend("30.00", daysAgo = 0)
        val other = PayCardViewModel(observe, store.walletRepository, store.transactionRepository, store.currencyRepository, add, savedEntries, alerts, notifier)
        other.start("card")
        advanceUntilIdle()
        assertThat(other.uiState.value.payments).containsExactly(CardPayment.EVERYTHING)
        assertThat(other.uiState.value.transfer.amount).isEqualTo("30.00")
    }

    @Test
    fun `a wallet that is no card can't be paid`() = runTest(dispatcher) {
        pay.start("bank")
        advanceUntilIdle()
        assertThat(state.transfer.loadError).isNotNull()
    }

    @Test
    fun `the page pays off what is left of a purchase, and the message can take it back`() = runTest(dispatcher) {
        val price = Transaction(
            id = "tv", amount = BigDecimal("100.00"), type = TransactionType.EXPENSE, description = "TV", categoryId = "home",
            fromWalletId = "card", toWalletId = null, timestamp = now
        )
        instalments.buy(price, months = 3, decimals = 2, now = now).getOrThrow()
        val page = CardViewModel(observe, instalments, savedEntries)
        page.onShown("card")
        advanceUntilIdle()
        val purchase = page.card.value!!.purchases.single()
        assertThat(purchase.toCome).isEqualTo(BigDecimal("66.67"))
        assertThat(page.card.value!!.available!!.toInt()).isEqualTo(900)

        page.payOff(purchase)
        page.payOff(purchase)
        advanceUntilIdle()
        assertThat(balance("card")).isEqualTo("-100")
        page.onShown("card")
        advanceUntilIdle()
        assertThat(page.card.value!!.purchases).isEmpty()

        assertThat(savedEntries.notice.value!!.undo!!.act()).isTrue()
        assertThat(balance("card")).isEqualTo("-33.33")
        assertThat(savedEntries.notice.value!!.undo!!.act()).isFalse()
        assertThat(savedEntries.notice.value!!.undo!!.failure).isEqualTo(R.string.undo_failed)
    }

    @Test
    fun `the page of an everyday wallet has nothing of a card`() = runTest(dispatcher) {
        val page = CardViewModel(observe, instalments, savedEntries)
        page.onShown("bank")
        advanceUntilIdle()
        assertThat(page.card.value).isNull()
    }
}
