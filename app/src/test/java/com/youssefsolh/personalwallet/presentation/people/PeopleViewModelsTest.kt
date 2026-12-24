package com.youssefsolh.personalwallet.presentation.people

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.DebtDirection.BORROWED
import com.youssefsolh.personalwallet.domain.model.DebtDirection.LENT
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.PersonDebtRepository
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.usecase.PersonDebtUseCase
import com.youssefsolh.personalwallet.domain.util.PaymentPart
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.screenshot.SampleData
import com.youssefsolh.personalwallet.testutil.LocaleRule
import com.youssefsolh.personalwallet.testutil.afterProcessDeath
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.math.BigDecimal
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The page of a person, and the form for one payment that goes to several debts. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PeopleViewModelsTest {

    @get:Rule
    val locale = LocaleRule()

    private val dispatcher = StandardTestDispatcher()
    private val debts = MutableStateFlow<List<PersonDebtWithPayments>>(emptyList())
    private val repository: PersonDebtRepository = mockk { coEvery { getAll() } returns debts }
    private val currencies: CurrencyRepository = mockk {
        every { getAllCurrencies() } returns flowOf(listOf(SampleData.usd, SampleData.eur))
    }
    private val photos: AttachmentRepository = mockk { every { observeRecordsWithPhotos() } returns flowOf(setOf("tickets")) }
    private val getWallets: GetAllWalletsUseCase = mockk { coEvery { this@mockk() } returns flowOf(SampleData.wallets) }
    private val useCase: PersonDebtUseCase = mockk()
    private val recorded = RecordedPayments()

    private fun debt(
        id: String,
        amount: String,
        direction: DebtDirection = LENT,
        person: String = "Sam",
        currency: String = "USD",
        dueDate: Long? = null,
        paid: String? = null,
        transactionId: String? = "t"
    ) = PersonDebtWithPayments(
        PersonDebt(
            id, person, direction, BigDecimal(amount), currency, date = 1, dueDate = dueDate, transactionId = transactionId, createdAt = 1
        ),
        listOfNotNull(paid?.let { DebtPayment("p-$id", id, BigDecimal(it), date = 2) })
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        debts.value = listOf(
            debt("tickets", "60.00", dueDate = 5),
            debt("lunch", "20.00"),
            debt("taxi", "30.00", BORROWED),
            debt("books", "9.00", paid = "9.00"),
            debt("rent", "400.00", person = "Samuel")
        )
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    // The page

    private fun page(savedState: SavedStateHandle = SavedStateHandle()) =
        PersonViewModel(repository, currencies, photos, useCase, recorded, savedState).also { it.start("sam") }

    private val PersonViewModel.state get() = uiState.value

    @Test
    fun `the page has everything with one person, whatever way the name is typed`() = runTest(dispatcher) {
        val viewModel = page()
        advanceUntilIdle()

        assertThat(viewModel.state.name).isEqualTo("Sam")
        assertThat(viewModel.state.person?.open?.map { it.debt.id }).containsExactly("tickets", "lunch", "taxi").inOrder()
        assertThat(viewModel.state.person?.settled?.map { it.debt.id }).containsExactly("books")
        assertThat(viewModel.state.total.difference).isEqualTo(BigDecimal("50.00"))
        assertThat(viewModel.state.canSettleUp).isTrue()
        assertThat(viewModel.state.withPhotos).containsExactly("tickets")
        assertThat(viewModel.state.others).containsExactly("Samuel")
    }

    @Test
    fun `it follows every change`() = runTest(dispatcher) {
        val viewModel = page()
        advanceUntilIdle()
        debts.value = listOf(debt("tickets", "60.00", paid = "50.00"))
        advanceUntilIdle()
        assertThat(viewModel.state.total.owedToUser).isEqualTo(BigDecimal("10.00"))
        assertThat(viewModel.state.canSettleUp).isFalse()

        debts.value = emptyList()
        advanceUntilIdle()
        assertThat(viewModel.state.person).isNull()
        assertThat(viewModel.state.isLoading).isFalse()
        assertThat(viewModel.state.name).isEqualTo("sam")
    }

    @Test
    fun `what can't be loaded can be tried again`() = runTest(dispatcher) {
        coEvery { repository.getAll() } returns flow { throw IllegalStateException("closed") }
        val viewModel = page()
        advanceUntilIdle()
        assertThat(viewModel.state.loadError).isEqualTo(UiText.Resource(R.string.debts_load_failed))

        coEvery { repository.getAll() } returns debts
        viewModel.retry()
        advanceUntilIdle()
        assertThat(viewModel.state.loadError).isNull()
        assertThat(viewModel.state.person).isNotNull()
    }

    @Test
    fun `a corrected name goes to all debts, and the page stays with the person`() = runTest(dispatcher) {
        val savedState = SavedStateHandle()
        coEvery { useCase.rename("Sam", "Sami") } coAnswers {
            debts.value = debts.value.map { if (it.debt.person == "Sam") it.copy(debt = it.debt.copy(person = "Sami")) else it }
            Result.success(Unit)
        }
        val viewModel = page(savedState)
        advanceUntilIdle()
        viewModel.startRenaming()
        assertThat(viewModel.state.rename?.text).isEqualTo("Sam")
        viewModel.onNewNameChanged(" Sami ")
        viewModel.saveName()
        viewModel.saveName()
        advanceUntilIdle()

        coVerify(exactly = 1) { useCase.rename(any(), any()) }
        assertThat(viewModel.state.name).isEqualTo("Sami")
        assertThat(viewModel.state.person?.debts).hasSize(4)
        assertThat(viewModel.state.rename).isNull()
        assertThat(viewModel.state.message).isEqualTo(UiText.Resource(R.string.person_renamed))

        // Android closes the app and opens the page again, with the name it was opened with
        val again = page(savedState.afterProcessDeath())
        advanceUntilIdle()
        assertThat(again.state.name).isEqualTo("Sami")
    }

    @Test
    fun `a name that somebody else has is only taken after a question`() = runTest(dispatcher) {
        coEvery { useCase.rename(any(), any()) } returns Result.success(Unit)
        val viewModel = page()
        advanceUntilIdle()
        viewModel.startRenaming()
        viewModel.onNewNameChanged("samuel")
        viewModel.saveName()
        advanceUntilIdle()
        assertThat(viewModel.state.rename?.joinsWith).isEqualTo("Samuel")
        coVerify(exactly = 0) { useCase.rename(any(), any()) }

        viewModel.dontJoin()
        assertThat(viewModel.state.rename).isEqualTo(RenameForm("samuel"))

        viewModel.saveName()
        viewModel.join()
        advanceUntilIdle()
        // The way the other debts have it
        coVerify(exactly = 1) { useCase.rename("Sam", "Samuel") }
        assertThat(viewModel.state.person?.debts?.map { it.debt.id }).containsExactly("rent")
    }

    @Test
    fun `another way to write the same name needs no question, and the same name no change`() = runTest(dispatcher) {
        coEvery { useCase.rename(any(), any()) } returns Result.success(Unit)
        val viewModel = page()
        advanceUntilIdle()
        viewModel.startRenaming()
        viewModel.saveName()
        assertThat(viewModel.state.rename).isNull()
        coVerify(exactly = 0) { useCase.rename(any(), any()) }

        viewModel.startRenaming()
        viewModel.onNewNameChanged("SAM")
        viewModel.saveName()
        advanceUntilIdle()
        coVerify(exactly = 1) { useCase.rename("Sam", "SAM") }
    }

    @Test
    fun `a person can't be without a name`() = runTest(dispatcher) {
        val viewModel = page()
        advanceUntilIdle()
        viewModel.startRenaming()
        viewModel.onNewNameChanged("  ")
        viewModel.saveName()
        assertThat(viewModel.state.rename?.error).isEqualTo(UiText.Resource(R.string.error_person_required))
        viewModel.stopRenaming()
        assertThat(viewModel.state.rename).isNull()
    }

    @Test
    fun `a name that is half typed is there again after a break`() = runTest(dispatcher) {
        val savedState = SavedStateHandle()
        val viewModel = page(savedState)
        advanceUntilIdle()
        viewModel.startRenaming()
        viewModel.onNewNameChanged("Sami")

        val again = page(savedState.afterProcessDeath())
        advanceUntilIdle()
        assertThat(again.state.rename?.text).isEqualTo("Sami")
    }

    @Test
    fun `the last payment can be taken back from the page`() = runTest(dispatcher) {
        coEvery { useCase.undoPayments(any()) } returns Result.success(Unit)
        val parts = listOf(DebtPayment("a", "tickets", BigDecimal.TEN, date = 1), DebtPayment("b", "lunch", BigDecimal.ONE, date = 1))
        val viewModel = page()
        advanceUntilIdle()
        recorded.announce(RecordedPayment("Somebody else", parts, uiText(R.string.settle_up_done)))
        advanceUntilIdle()
        assertThat(viewModel.state.message).isNull()

        val payment = RecordedPayment("Sam", parts, uiText(R.string.debt_payment_saved))
        recorded.announce(payment)
        advanceUntilIdle()
        assertThat(viewModel.state.message).isEqualTo(UiText.Resource(R.string.debt_payment_saved))
        assertThat(viewModel.state.undoable).isEqualTo(payment)

        viewModel.undoPayment(payment)
        viewModel.onMessageShown()
        advanceUntilIdle()
        coVerify(exactly = 1) { useCase.undoPayments(parts) }
        assertThat(viewModel.state.message).isNull()
        assertThat(recorded.latest.value).isNull()
    }

    @Test
    fun `when the payment can't be taken back the page says so`() = runTest(dispatcher) {
        coEvery { useCase.undoPayments(any()) } returns Result.failure(IllegalStateException("closed"))
        val viewModel = page()
        advanceUntilIdle()
        viewModel.undoPayment(RecordedPayment("Sam", emptyList(), uiText(R.string.debt_payment_saved)))
        viewModel.onMessageShown()
        advanceUntilIdle()
        assertThat(viewModel.state.message).isEqualTo(UiText.Resource(R.string.person_payment_undo_failed))
        assertThat(viewModel.state.undoable).isNull()
        assertThat(viewModel.state.isBusy).isFalse()
    }

    // The payment

    private fun form(settlesUp: Boolean = false, savedState: SavedStateHandle = SavedStateHandle()) =
        PersonPaymentViewModel(repository, currencies, getWallets, useCase, recorded, savedState).also { it.start("Sam", settlesUp) }

    private val PersonPaymentViewModel.state get() = uiState.value

    private fun PersonPaymentUiState.parts() = plan?.parts?.map { Triple(it.debtId, it.amount.toPlainString(), it.isSetOff) }

    @Test
    fun `the form offers to pay everything on the side that is due first, into a wallet of its currency`() = runTest(dispatcher) {
        val viewModel = form()
        advanceUntilIdle()
        assertThat(viewModel.state.sides).containsExactly(PaymentSide("USD", LENT), PaymentSide("USD", BORROWED)).inOrder()
        assertThat(viewModel.state.side).isEqualTo(PaymentSide("USD", LENT))
        assertThat(viewModel.state.amount).isEqualTo("80.00")
        assertThat(viewModel.state.wallet?.id).isEqualTo("w1")
        assertThat(viewModel.state.walletsForPayment.map { it.id }).containsExactly("w1", "w2", "w4")
        assertThat(viewModel.state.parts()).containsExactly(
            Triple("tickets", "60.00", false), Triple("lunch", "20.00", false)
        ).inOrder()
    }

    @Test
    fun `the preview follows what is typed, and what was seen is what is recorded`() = runTest(dispatcher) {
        val saved = listOf(DebtPayment("a", "tickets", BigDecimal("60.00"), date = 1))
        coEvery { useCase.addPayments(any(), any(), any()) } returns Result.success(saved)
        val viewModel = form()
        advanceUntilIdle()
        viewModel.onAmountChanged("65")
        assertThat(viewModel.state.plan?.debts?.map { it.left.toPlainString() }).containsExactly("0.00", "15.00").inOrder()
        viewModel.onWalletSelected(SampleData.wallets[3])

        viewModel.save()
        viewModel.save()
        advanceUntilIdle()

        val parts = listOf(PaymentPart("tickets", BigDecimal("60.00")), PaymentPart("lunch", BigDecimal("5.00")))
        coVerify(exactly = 1) { useCase.addPayments(parts, any(), "w4") }
        assertThat(viewModel.state.isSaved).isTrue()
        assertThat(recorded.latest.value).isEqualTo(RecordedPayment("Sam", saved, uiText(R.string.debt_payment_saved)))
    }

    @Test
    fun `more than what is open is refused at once, with the amount that is open`() = runTest(dispatcher) {
        val viewModel = form()
        advanceUntilIdle()
        viewModel.onAmountChanged("80.01")
        val refusal = uiText(R.string.error_person_payment_too_large, UiText.Money(BigDecimal("80.00"), viewModel.state.unit))
        assertThat(viewModel.state.amountError).isEqualTo(refusal)
        assertThat(viewModel.state.plan).isNull()
        viewModel.save()
        advanceUntilIdle()
        assertThat(viewModel.state.amountError).isEqualTo(refusal)
        coVerify(exactly = 0) { useCase.addPayments(any(), any(), any()) }

        viewModel.onAmountChanged("80")
        assertThat(viewModel.state.amountError).isNull()
    }

    @Test
    fun `an amount that is none is pointed out when it is saved`() = runTest(dispatcher) {
        val viewModel = form()
        advanceUntilIdle()
        viewModel.onAmountChanged("")
        assertThat(viewModel.state.amountError).isNull()
        viewModel.save()
        assertThat(viewModel.state.amountError).isEqualTo(UiText.Resource(R.string.error_amount_required))
    }

    @Test
    fun `the user can pay back too, and in another currency`() = runTest(dispatcher) {
        debts.value += debt("hotel", "50.00", currency = "EUR", transactionId = null)
        val viewModel = form()
        advanceUntilIdle()
        viewModel.onSideSelected(PaymentSide("USD", BORROWED))
        assertThat(viewModel.state.amount).isEqualTo("30.00")
        assertThat(viewModel.state.parts()).containsExactly(Triple("taxi", "30.00", false))

        viewModel.onSideSelected(PaymentSide("EUR", LENT))
        assertThat(viewModel.state.amount).isEqualTo("50.00")
        assertThat(viewModel.state.walletsForPayment.map { it.id }).containsExactly("w3")
        // The hotel did not go through a wallet, so its payment probably does not either
        assertThat(viewModel.state.wallet).isNull()

        // A typed amount stays the same number
        viewModel.onAmountChanged("12")
        viewModel.onSideSelected(PaymentSide("USD", LENT))
        assertThat(viewModel.state.amount).isEqualTo("12")
    }

    @Test
    fun `no wallet is a choice that stays`() = runTest(dispatcher) {
        coEvery { useCase.addPayments(any(), any(), any()) } returns Result.success(emptyList())
        val viewModel = form()
        advanceUntilIdle()
        viewModel.onWalletSelected(null)
        viewModel.onAmountChanged("10")
        viewModel.save()
        advanceUntilIdle()
        coVerify { useCase.addPayments(any(), any(), null) }
    }

    @Test
    fun `settling up has no amount to type, only the difference`() = runTest(dispatcher) {
        coEvery { useCase.addPayments(any(), any(), any()) } returns Result.success(emptyList())
        val viewModel = form(settlesUp = true)
        advanceUntilIdle()
        assertThat(viewModel.state.sides).containsExactly(PaymentSide("USD", LENT))
        assertThat(viewModel.state.plan?.amount).isEqualTo(BigDecimal("50.00"))
        assertThat(viewModel.state.parts()).containsExactly(
            Triple("tickets", "30.00", true), Triple("tickets", "30.00", false),
            Triple("lunch", "20.00", false), Triple("taxi", "30.00", true)
        ).inOrder()

        viewModel.save()
        advanceUntilIdle()
        assertThat(recorded.latest.value?.text).isEqualTo(UiText.Resource(R.string.settle_up_done))
    }

    @Test
    fun `a payment that fails says why, and can be tried again with what is open by then`() = runTest(dispatcher) {
        coEvery { useCase.addPayments(any(), any(), any()) } coAnswers {
            debts.value = listOf(debt("tickets", "60.00", paid = "20.00"))
            Result.failure(DomainException(DomainError.WALLET_NOT_FOUND))
        } andThen Result.success(emptyList())
        val viewModel = form()
        advanceUntilIdle()
        viewModel.save()
        advanceUntilIdle()
        assertThat(viewModel.state.message).isEqualTo(UiText.Resource(R.string.error_wallet_not_found))
        assertThat(viewModel.state.isSaved).isFalse()
        assertThat(viewModel.state.amount).isEqualTo("40.00")
        viewModel.clearMessage()
        viewModel.save()
        advanceUntilIdle()
        assertThat(viewModel.state.isSaved).isTrue()
    }

    @Test
    fun `when everything was paid meanwhile the form says so, but not after its own payment`() = runTest(dispatcher) {
        val finished = CompletableDeferred<Unit>()
        coEvery { useCase.addPayments(any(), any(), any()) } coAnswers {
            debts.value = listOf(debt("tickets", "60.00", paid = "60.00"))
            finished.await()
            Result.success(emptyList())
        }
        val viewModel = form()
        advanceUntilIdle()
        viewModel.save()
        advanceUntilIdle()
        assertThat(viewModel.state.loadError).isNull()
        finished.complete(Unit)
        advanceUntilIdle()
        assertThat(viewModel.state.loadError).isNull()

        val tooLate = form()
        advanceUntilIdle()
        assertThat(tooLate.state.loadError).isEqualTo(UiText.Resource(R.string.error_debt_not_open))
    }

    @Test
    fun `the form does not change before the user's eyes while it is saved`() = runTest(dispatcher) {
        coEvery { useCase.addPayments(any(), any(), any()) } coAnswers {
            debts.value = listOf(debt("lunch", "20.00", paid = "15.00"))
            Result.success(emptyList())
        }
        val viewModel = form()
        advanceUntilIdle()
        viewModel.onAmountChanged("75")
        val before = viewModel.state
        viewModel.save()
        advanceUntilIdle()
        assertThat(viewModel.state).isEqualTo(before.copy(isSaved = true))
    }

    @Test
    fun `the form is there again after a break`() = runTest(dispatcher) {
        val savedState = SavedStateHandle()
        val viewModel = form(savedState = savedState)
        advanceUntilIdle()
        viewModel.onSideSelected(PaymentSide("USD", BORROWED))
        viewModel.onAmountChanged("7.5")
        viewModel.onWalletSelected(null)
        viewModel.onDatePicked(1_773_532_800_000L)
        val date = viewModel.state.date

        val again = form(savedState = savedState.afterProcessDeath())
        advanceUntilIdle()
        assertThat(again.state.side).isEqualTo(PaymentSide("USD", BORROWED))
        assertThat(again.state.amount).isEqualTo("7.5")
        assertThat(again.state.wallet).isNull()
        assertThat(again.state.date).isEqualTo(date)
    }

    @Test
    fun `what the form suggests by itself follows the debts, also after a break`() = runTest(dispatcher) {
        val savedState = SavedStateHandle()
        form(savedState = savedState)
        advanceUntilIdle()
        debts.value = listOf(debt("tickets", "60.00", paid = "10.00"))
        val again = form(savedState = savedState.afterProcessDeath())
        advanceUntilIdle()
        assertThat(again.state.amount).isEqualTo("50.00")
    }
}
