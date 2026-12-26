package com.youssefsolh.personalwallet.presentation.accounts

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.AccountType
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.InterestPeriod
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.usecase.AnswerInterestUseCase
import com.youssefsolh.personalwallet.domain.usecase.DebitCardsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetPeriodsUseCase
import com.youssefsolh.personalwallet.domain.usecase.ObserveAccountCardsUseCase
import com.youssefsolh.personalwallet.domain.usecase.ObserveInterestUseCase
import com.youssefsolh.personalwallet.domain.usecase.ObserveLowBalancesUseCase
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.testutil.FakePeriodSettings
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import java.math.BigDecimal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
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

/** The page of an account and the form of a debit card, on the real rules with the data in memory. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class AccountViewModelsTest {

    private val dispatcher = StandardTestDispatcher()
    private val store = InMemoryWalletStore()
    private val cards = DebitCardsUseCase(store.debitCards, store.walletRepository, store.runner)
    private val ofAccount = ObserveAccountCardsUseCase(cards, store.transactionRepository, GetPeriodsUseCase(FakePeriodSettings()))
    private val savedEntries = SavedEntries()

    private val form get() = DebitCardViewModel(cards, store.walletRepository, ofAccount, savedEntries)

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
        store.addCurrency("USD", "1", isDefault = true)
        for ((id, type) in listOf("cash" to AccountType.CASH, "bank" to AccountType.BANK, "old card" to null)) {
            store.addWallet(id, "100")
            store.wallets[id] = store.wallets.getValue(id).copy(accountType = type)
        }
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `a card is added to the only bank account, without a number`() = runTest(dispatcher) {
        val viewModel = form
        viewModel.start()
        advanceUntilIdle()
        // Cash has no cards. What nobody has called anything may be an account, but is not the likely one
        assertThat(viewModel.uiState.value.accounts.map { it.id }).containsExactly("bank", "old card")
        assertThat(viewModel.uiState.value.accountId).isEqualTo("bank")
        viewModel.onExpiryChanged("13/28")
        viewModel.save()
        assertThat(viewModel.uiState.value.nameError).isEqualTo(uiText(R.string.error_debit_card_name))
        assertThat(viewModel.uiState.value.expiryError).isEqualTo(uiText(R.string.error_debit_card_expiry))
        viewModel.onNameChanged("Visa")
        viewModel.onExpiryChanged("11/28")
        viewModel.save()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.isSaved).isTrue()
        with(store.debitCards.all.value.single()) { assertThat(Triple(walletId, name, expiry)).isEqualTo(Triple("bank", "Visa", 202811)) }
    }

    @Test
    fun `a wallet that was a debit card gives it its name and stays as it is`() = runTest(dispatcher) {
        val before = store.wallets.toMap()
        val viewModel = form
        viewModel.start(insteadOf = "old card")
        advanceUntilIdle()
        with(viewModel.uiState.value) {
            assertThat(name).isEqualTo("old card")
            assertThat(accounts.map { it.id }).containsExactly("bank")
        }
        viewModel.save()
        advanceUntilIdle()
        assertThat(store.wallets.toMap()).isEqualTo(before)
        assertThat(store.debitCards.all.value.single().walletId).isEqualTo("bank")
    }

    @Test
    fun `somebody without an account adds one and goes on`() = runTest(dispatcher) {
        store.wallets.keys.removeAll(setOf("bank", "old card"))
        val viewModel = form
        viewModel.start()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.accounts).isEmpty()
        viewModel.onNameChanged("Visa")
        viewModel.save()
        assertThat(viewModel.uiState.value.accountError).isEqualTo(uiText(R.string.error_debit_card_account))
    }

    @Test
    fun `a card is changed, and deleting it can be undone`() = runTest(dispatcher) {
        store.debitCards.insert(DebitCard("v", "bank", "Visa", 202811))
        form.apply {
            start(cardId = "v")
            advanceUntilIdle()
            assertThat(uiState.value.run { name to expiry }).isEqualTo("Visa" to "11/28")
            assertThat(uiState.value.cashWalletId).isEqualTo("cash")
            onActiveChanged(false)
            save()
            advanceUntilIdle()
        }
        assertThat(store.debitCards.all.value.single().isActive).isFalse()
        form.apply {
            start(cardId = "v")
            advanceUntilIdle()
            delete()
            advanceUntilIdle()
            assertThat(uiState.value.isSaved).isTrue()
        }
        assertThat(store.debitCards.all.value.single().isDeleted).isTrue()
        assertThat(savedEntries.notice.value!!.undo!!.act()).isTrue()
        assertThat(store.debitCards.all.value.single().isDeleted).isFalse()
        form.apply {
            start(cardId = "gone")
            advanceUntilIdle()
            assertThat(uiState.value.loadError).isEqualTo(uiText(R.string.error_debit_card_not_found))
        }
    }

    @Test
    fun `the page of an account has its cards with this month, and its interest`() = runTest(dispatcher) {
        store.debitCards.insert(DebitCard("v", "bank", "Visa"))
        store.transactions["t"] = Transaction(
            id = "t", amount = BigDecimal("12.50"), type = TransactionType.EXPENSE, description = "", categoryId = "expense_food",
            fromWalletId = "bank", toWalletId = null, debitCardId = "v"
        )
        store.addWallet("savings", "1000")
        store.wallets["savings"] = store.wallets.getValue("savings").copy(
            accountType = AccountType.SAVINGS_ACCOUNT, interestRate = BigDecimal("3.65"), interestEvery = InterestPeriod.MONTH, interestDay = 31,
            openingBalance = BigDecimal("1000"), lowBalance = BigDecimal("1000.01"), createdAt = 0
        )
        val interest = ObserveInterestUseCase(store.walletRepository, store.transactionRepository)
        val page = AccountViewModel(interest, ofAccount, AnswerInterestUseCase(store.walletRepository, store.runner), savedEntries)
        page.onShown("bank")
        advanceUntilIdle()
        assertThat(page.details.value.cards.single().spent).isEqualTo(BigDecimal("12.50"))
        assertThat(page.details.value.interest).isNull()
        page.onShown("savings")
        advanceUntilIdle()
        assertThat(page.details.value.cards).isEmpty()
        assertThat(page.details.value.interest!!.outlook.toEnter).isNotNull()
        assertThat(interest.all().first().map { it.account.id }).containsExactly("savings")
        assertThat(ObserveLowBalancesUseCase(store.walletRepository)().first().map { it.id }).containsExactly("savings")
    }

    @Test
    fun `who says that the interest is there is not asked again, unless it is undone`() = runTest(dispatcher) {
        store.addWallet("savings", "1000")
        store.wallets["savings"] = store.wallets.getValue("savings").copy(
            accountType = AccountType.SAVINGS_ACCOUNT, interestRate = BigDecimal("3.65"), openingBalance = BigDecimal("1000"), createdAt = 0
        )
        val interest = ObserveInterestUseCase(store.walletRepository, store.transactionRepository)
        val page = AccountViewModel(interest, ofAccount, AnswerInterestUseCase(store.walletRepository, store.runner), savedEntries)
        page.onShown("savings")
        advanceUntilIdle()
        val shown = page.details.value.interest!!
        page.onInterestIsThere(shown, shown.outlook.toEnter!!)
        advanceUntilIdle()
        // Home and the notifications ask the same rule
        assertThat(interest.all().first().single().outlook.toEnter).isNull()
        assertThat(savedEntries.notice.value!!.undo!!.act()).isTrue()
        assertThat(interest.all().first().single().outlook.toEnter).isEqualTo(shown.outlook.toEnter)
    }
}
