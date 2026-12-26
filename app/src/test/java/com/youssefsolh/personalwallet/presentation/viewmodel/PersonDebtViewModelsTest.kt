package com.youssefsolh.personalwallet.presentation.viewmodel

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.PersonDebtRepository
import com.youssefsolh.personalwallet.domain.usecase.AddCurrencyUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeletedPayment
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.usecase.PersonDebtUseCase
import com.youssefsolh.personalwallet.domain.util.CurrencyCatalog
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.testutil.LocaleRule
import com.youssefsolh.personalwallet.testutil.noSharing
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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
import java.math.BigDecimal
import java.util.Locale

/** The list of debts with people, one debt, and its form. */
@OptIn(ExperimentalCoroutinesApi::class)
class PersonDebtViewModelsTest {

    @get:Rule
    val locale = LocaleRule()

    private val testDispatcher = StandardTestDispatcher()
    private val repository: PersonDebtRepository = mockk()
    private val currencyRepository: CurrencyRepository = mockk()
    private val getWallets: GetAllWalletsUseCase = mockk()
    private val useCase: PersonDebtUseCase = mockk()

    private val usd = Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true)
    private val eur = Currency(code = "EUR", name = "Euro", symbol = "€", exchangeRateToDefault = BigDecimal("0.5"))
    private val cash = Wallet(id = "cash", name = "Cash", balance = BigDecimal("100"))
    private val trip = Wallet(id = "trip", name = "Trip", balance = BigDecimal("100"), currency = "EUR", currencySymbol = "€")

    private fun debt(
        id: String,
        amount: String = "60.00",
        paid: String? = null,
        direction: DebtDirection = DebtDirection.LENT,
        currency: String = "USD",
        dueDate: Long? = null
    ) = PersonDebtWithPayments(
        debt = PersonDebt(
            id = id, person = id, direction = direction, amount = BigDecimal(amount), currency = currency,
            date = 1_000L, dueDate = dueDate, transactionId = "t"
        ),
        payments = listOfNotNull(paid?.let { DebtPayment(id = "p", debtId = id, amount = BigDecimal(it), date = 2_000L) })
    )

    private val debts = MutableStateFlow(listOf(debt("sam")))

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        coEvery { repository.getAll() } returns debts
        every { currencyRepository.getAllCurrencies() } returns flowOf(listOf(usd, eur))
        coEvery { getWallets() } returns flowOf(listOf(cash, trip))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `open debts are added up per direction in the default currency, what is overdue comes first`() = runTest(testDispatcher) {
        debts.value = listOf(
            debt("sam", "60.00", paid = "10.00"),
            debt("eva", "20.00", currency = "EUR", dueDate = 5L),
            debt("bank", "70.00", direction = DebtDirection.BORROWED),
            debt("done", "30.00", paid = "30.00")
        )
        val viewModel = PersonDebtsViewModel(repository, currencyRepository)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.total.owedToUser).isEqualTo(BigDecimal("90.00"))
        assertThat(state.total.owedByUser).isEqualTo(BigDecimal("70.00"))
        assertThat(state.total.convertedTo).isEqualTo("USD")
        assertThat(state.open.first().person.name).isEqualTo("eva")
        assertThat(state.open.first().isOverdue).isTrue()
        assertThat(state.settled.map { it.person.name }).containsExactly("done")
    }

    @Test
    fun `whoever has several debts is there once, with the difference`() = runTest(testDispatcher) {
        fun with(person: String, item: PersonDebtWithPayments) = item.copy(debt = item.debt.copy(person = person))
        debts.value = listOf(
            with("Sam", debt("a", "60.00")),
            with("sam ", debt("b", "20.00", direction = DebtDirection.BORROWED)),
            with("SAM", debt("c", "5.00", paid = "5.00")),
            with("Samira", debt("d", "1.00", paid = "1.00"))
        )
        val viewModel = PersonDebtsViewModel(repository, currencyRepository)
        advanceUntilIdle()

        val sam = viewModel.uiState.value.open.single()
        assertThat(sam.person.debts).hasSize(3)
        assertThat(sam.total.difference).isEqualTo(BigDecimal("40.00"))
        // Somebody is settled only when nothing is open with them
        assertThat(viewModel.uiState.value.settled.map { it.person.name }).containsExactly("Samira")
    }

    private val savedEntries = SavedEntries()
    private fun payingViewModel() = PersonDebtViewModel(repository, currencyRepository, getWallets, useCase, savedEntries, noSharing())

    private val payment = DebtPayment(id = "new", debtId = "sam", amount = BigDecimal("60.00"), date = 3_000L)

    @Test
    fun `a payment starts out as everything that is left, into a wallet of the same currency`() = runTest(testDispatcher) {
        debts.value = listOf(debt("sam", paid = "10.00"))
        val viewModel = payingViewModel()
        viewModel.start("sam")
        advanceUntilIdle()
        viewModel.startPayment()

        val state = viewModel.uiState.value
        assertThat(state.wallets).containsExactly(cash)
        assertThat(state.payment?.amount).isEqualTo("50.00")
        assertThat(state.payment?.walletId).isEqualTo("cash")
    }

    @Test
    fun `a second tap does not record a second payment`() = runTest(testDispatcher) {
        coEvery { useCase.addPayment(any(), any(), any(), any()) } returns Result.success(payment)
        val viewModel = payingViewModel()
        viewModel.start("sam")
        advanceUntilIdle()
        viewModel.startPayment()
        viewModel.savePayment()
        viewModel.savePayment()
        advanceUntilIdle()

        coVerify(exactly = 1) { useCase.addPayment("sam", match { it.toInt() == 60 }, any(), "cash") }
        assertThat(viewModel.uiState.value.payment).isNull()
        val notice = savedEntries.notice.value!!
        assertThat(notice.text).isEqualTo(UiText.Resource(R.string.debt_payment_saved))

        coEvery { useCase.undoPayments(any()) } returns Result.success(Unit)
        assertThat(notice.undo!!.act()).isTrue()
        coVerify(exactly = 1) { useCase.undoPayments(listOf(payment)) }
    }

    @Test
    fun `more than what is left is refused in the form`() = runTest(testDispatcher) {
        val viewModel = payingViewModel()
        viewModel.start("sam")
        advanceUntilIdle()
        viewModel.startPayment()
        viewModel.onPaymentAmountChanged("60.01")
        viewModel.savePayment()
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.payment?.amountError)
            .isEqualTo(UiText.Resource(R.string.error_payment_too_large))
        coVerify(exactly = 0) { useCase.addPayment(any(), any(), any(), any()) }
    }

    @Test
    fun `deleting the debt closes the screen without an error`() = runTest(testDispatcher) {
        coEvery { useCase.delete("sam") } coAnswers {
            debts.value = emptyList()
            Result.success(Unit)
        }
        val viewModel = payingViewModel()
        viewModel.start("sam")
        advanceUntilIdle()
        viewModel.delete()
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.isDeleted).isTrue()
        assertThat(viewModel.uiState.value.loadError).isNull()
        val notice = savedEntries.notice.value!!
        assertThat(notice.text).isEqualTo(uiText(R.string.deleted_notice, "sam"))
        assertThat(notice.undo).isNull()
    }

    private val addCurrency: AddCurrencyUseCase = mockk()
    private fun formViewModel() = EditPersonDebtViewModel(repository, currencyRepository, getWallets, useCase, addCurrency, mockk())

    @Test
    fun `a new debt takes the currency of its wallet, or the chosen one without a wallet`() = runTest(testDispatcher) {
        coEvery { useCase.add(any(), any()) } returns Result.success(Unit)
        val withWallet = formViewModel()
        withWallet.start(null)
        advanceUntilIdle()
        withWallet.onPersonChanged(" Sam ")
        withWallet.onAmountChanged("20")
        withWallet.onWalletSelected(trip)
        withWallet.save()
        withWallet.save()
        advanceUntilIdle()
        coVerify(exactly = 1) { useCase.add(match { it.person == "Sam" && it.currency == "EUR" }, "trip") }

        val without = formViewModel()
        without.start(null)
        advanceUntilIdle()
        without.onPersonChanged("Sam")
        without.onAmountChanged("20")
        without.onWalletSelected(null)
        without.save()
        advanceUntilIdle()
        coVerify(exactly = 1) { useCase.add(match { it.currency == "USD" }, null) }
    }

    @Test
    fun `the form knows the people there are debts with, and starts with one of them if asked to`() = runTest(testDispatcher) {
        debts.value = listOf(debt("Sam", paid = "60.00"), debt("Eva"), debt("sam"))
        coEvery { useCase.add(any(), any()) } returns Result.success(Unit)
        val viewModel = formViewModel()
        viewModel.start(null, person = "Eva")
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.person).isEqualTo("Eva")
        assertThat(viewModel.uiState.value.knownPeople).hasSize(2)
        assertThat(viewModel.uiState.value.knownPeople).contains("Eva")

        viewModel.onAmountChanged("5")
        viewModel.save()
        advanceUntilIdle()
        coVerify(exactly = 1) { useCase.add(match { it.person == "Eva" }, any()) }
    }

    @Test
    fun `without the names of others the form works as well`() = runTest(testDispatcher) {
        coEvery { repository.getAll() } throws IllegalStateException("closed")
        val viewModel = formViewModel()
        viewModel.start(null)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.loadError).isNull()
        assertThat(viewModel.uiState.value.isLoading).isFalse()
        assertThat(viewModel.uiState.value.knownPeople).isEmpty()
    }

    @Test
    fun `a debt needs a name and an amount`() = runTest(testDispatcher) {
        val viewModel = formViewModel()
        viewModel.start(null)
        advanceUntilIdle()
        viewModel.save()

        assertThat(viewModel.uiState.value.personError).isEqualTo(UiText.Resource(R.string.error_person_required))
        assertThat(viewModel.uiState.value.amountError).isEqualTo(UiText.Resource(R.string.error_amount_required))
    }

    @Test
    fun `editing changes only the name, the note and the due date`() = runTest(testDispatcher) {
        coEvery { repository.getById("sam") } returns debt("sam")
        coEvery { useCase.edit(any(), any(), any(), any()) } returns Result.success(Unit)
        val viewModel = formViewModel()
        viewModel.start("sam")
        advanceUntilIdle()
        viewModel.onPersonChanged("Samira")
        val day = 1_773_532_800_000L
        viewModel.onDueDatePicked(day)
        viewModel.save()
        advanceUntilIdle()

        coVerify { useCase.edit("sam", "Samira", "", PickerDates.endOfDay(day)) }
        assertThat(viewModel.uiState.value.isSaved).isTrue()
    }

    @Test
    fun `a debt that is gone can not be edited`() = runTest(testDispatcher) {
        coEvery { repository.getById("sam") } returns null
        val viewModel = formViewModel()
        viewModel.start("sam")
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.loadError).isEqualTo(UiText.Resource(R.string.error_debt_not_found))
    }

    @Test
    fun `a payment can be deleted, and brought back`() = runTest(testDispatcher) {
        val deleted = DeletedPayment(debt("sam", paid = "10.00").payments.single())
        coEvery { useCase.deletePayment("sam", "p") } returns Result.success(deleted)
        coEvery { useCase.restorePayment(deleted) } returns Result.success(Unit)
        debts.value = listOf(debt("sam", paid = "10.00"))
        val viewModel = payingViewModel()
        viewModel.start("sam")
        advanceUntilIdle()
        viewModel.deletePayment("p")
        advanceUntilIdle()

        coVerify(exactly = 1) { useCase.deletePayment("sam", "p") }
        val notice = savedEntries.notice.value!!
        assertThat(notice.text).isEqualTo(UiText.Resource(R.string.debt_payment_deleted))
        assertThat(notice.undo!!.act()).isTrue()
        coVerify(exactly = 1) { useCase.restorePayment(deleted) }
    }

    @Test
    fun `a payment that was gone already can't be brought back`() = runTest(testDispatcher) {
        coEvery { useCase.deletePayment("sam", "p") } returns Result.success(null)
        val viewModel = payingViewModel()
        viewModel.start("sam")
        advanceUntilIdle()
        viewModel.deletePayment("p")
        advanceUntilIdle()
        val notice = savedEntries.notice.value!!
        assertThat(notice.text).isEqualTo(UiText.Resource(R.string.debt_payment_deleted))
        assertThat(notice.undo).isNull()
    }

    @Test
    fun `a debt in a currency without a rate is not in the totals, and they say so`() = runTest(testDispatcher) {
        val unknown = Currency(code = "XYZ", name = "Unknown", symbol = "X", exchangeRateToDefault = BigDecimal.ZERO)
        every { currencyRepository.getAllCurrencies() } returns flowOf(listOf(usd, eur, unknown))
        debts.value = listOf(debt("sam", "60.00"), debt("eva", "20.00", currency = "XYZ"))
        val viewModel = PersonDebtsViewModel(repository, currencyRepository)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.total.owedToUser).isEqualTo(BigDecimal("60.00"))
        assertThat(state.total.withoutRate).containsExactly("XYZ")
        assertThat(state.total.convertedTo).isNull()
        assertThat(state.open.map { it.total.unit.symbol }).containsExactly("$", "X")
    }

    @Test
    fun `everything that is left can be paid back, also when it has more decimals than can be typed`() = runTest(testDispatcher) {
        coEvery { useCase.addPayment(any(), any(), any(), any()) } returns Result.success(payment)
        debts.value = listOf(debt("sam", "10.005"))
        val viewModel = payingViewModel()
        viewModel.start("sam")
        advanceUntilIdle()
        viewModel.startPayment()
        assertThat(viewModel.uiState.value.payment?.amount).isEqualTo("10.005")

        viewModel.savePayment()
        advanceUntilIdle()
        coVerify(exactly = 1) { useCase.addPayment("sam", BigDecimal("10.005"), any(), any()) }
    }

    @Test
    fun `a debt can be in any currency, which is added with it`() = runTest(testDispatcher) {
        val added = slot<Currency>()
        val saved = slot<PersonDebt>()
        coEvery { addCurrency(capture(added)) } returns Result.success(Unit)
        coEvery { useCase.add(capture(saved), null) } returns Result.success(Unit)
        val viewModel = formViewModel()
        viewModel.start(null)
        advanceUntilIdle()
        viewModel.onPersonChanged("Sam")
        viewModel.onWalletSelected(null)
        viewModel.onCurrencyChosen(CurrencyCatalog.find("JPY", Locale.US)!!)
        viewModel.onRateChanged("150")
        viewModel.onAmountChanged("1500")
        viewModel.save()
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.isSaved).isTrue()
        assertThat(added.captured.code).isEqualTo("JPY")
        assertThat(added.captured.isManualRate).isTrue()
        assertThat(saved.captured.currency).isEqualTo("JPY")
        assertThat(saved.captured.amount).isEqualTo(BigDecimal("1500"))
    }

    @Test
    fun `with a wallet the currency chosen before does not matter`() = runTest(testDispatcher) {
        coEvery { useCase.add(any(), any()) } returns Result.success(Unit)
        val viewModel = formViewModel()
        viewModel.start(null)
        advanceUntilIdle()
        viewModel.onPersonChanged("Sam")
        viewModel.onWalletSelected(null)
        viewModel.onCurrencyChosen(CurrencyCatalog.find("JPY", Locale.US)!!)
        viewModel.onRateChanged("nonsense")
        viewModel.onWalletSelected(trip)
        viewModel.onAmountChanged("15.50")
        viewModel.save()
        advanceUntilIdle()

        coVerify(exactly = 1) { useCase.add(match { it.currency == "EUR" && it.amount == BigDecimal("15.50") }, "trip") }
        coVerify(exactly = 0) { addCurrency(any()) }
    }
}
