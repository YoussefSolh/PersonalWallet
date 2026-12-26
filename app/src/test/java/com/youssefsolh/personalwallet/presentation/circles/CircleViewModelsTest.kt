package com.youssefsolh.personalwallet.presentation.circles

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.reminders.ReminderNotifier
import com.youssefsolh.personalwallet.domain.circles.HowPaid
import com.youssefsolh.personalwallet.domain.circles.SavingsCircleUseCase
import com.youssefsolh.personalwallet.domain.circles.book
import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.SavingsCircle
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.usecase.UndoDeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.WalletBalanceUpdater
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.testutil.FakeCircles
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal

/** The form of a circle, its page and the form for the user's own money. */
@OptIn(ExperimentalCoroutinesApi::class)
class CircleViewModelsTest {

    private val dispatcher = StandardTestDispatcher()
    private val store = InMemoryWalletStore()
    private val circles = FakeCircles()
    private val savedEntries = SavedEntries()
    private val updater = WalletBalanceUpdater(store.walletRepository, store.currencyRepository)
    private val useCase = SavingsCircleUseCase(
        circles, store.transactionRepository, store.walletRepository,
        AddTransactionUseCase(store.transactionRepository, updater, store.runner, store.debitCards),
        DeleteTransactionUseCase(store.transactionRepository, updater, store.runner),
        UndoDeleteTransactionUseCase(store.transactionRepository, updater, store.runner),
        store.runner
    )
    private val notifier: ReminderNotifier = mockk(relaxed = true)
    private val notifications = CircleNotifications(circles, notifier)
    private val wallets = GetAllWalletsUseCase(store.walletRepository)
    private val today = LocalDays.number(System.currentTimeMillis())

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
        store.addCurrency("USD", "1", isDefault = true)
        store.addCurrency("JPY", "150", decimals = 0)
        store.addWallet("cash", "1000")
        store.addWallet("yen", "9000", "JPY")
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private suspend fun add(organiser: Boolean = false, start: Long = today) = useCase.create(
        SavingsCircle(
            "c", "Family", "USD", BigDecimal("100"), RecurrenceFrequency.WEEKLY, start, rounds = 3, isOrganiser = organiser, walletId = "cash"
        ),
        listOf(CircleMember("me", "c", "", isMe = true, place = 1)) + if (organiser) listOf(CircleMember("Ali", "c", "Ali", place = 2)) else emptyList(),
        upToDate = false, today = today
    ).getOrThrow()

    private suspend fun book() = circles.getById("c")!!.book()

    private fun TestScope.form(id: String? = null) = CircleFormViewModel(
        circles, store.currencyRepository, wallets, useCase, mockk(), mockk()
    ).also {
        it.start(id)
        advanceUntilIdle()
    }

    private fun TestScope.payment(money: CircleMoney, round: Int = 1) =
        CirclePaymentViewModel(circles, store.currencyRepository, wallets, useCase, savedEntries, notifications).also {
            it.start("c", money, round)
            advanceUntilIdle()
        }

    private fun resource(text: UiText?) = (text as? UiText.Resource)?.id

    @Test
    fun `a circle needs a name, an amount and the number of rounds`() = runTest(dispatcher) {
        val form = form()
        form.save()
        assertThat(resource(form.uiState.value.nameError)).isEqualTo(R.string.error_circle_name)
        form.onNameChanged(" Family ")
        form.save()
        assertThat(form.uiState.value.amountError).isNotNull()
        form.onAmountChanged("100")
        form.save()
        assertThat(resource(form.uiState.value.roundsError)).isEqualTo(R.string.error_circle_rounds)
        form.onRoundsChanged("10")
        form.save()
        form.save()
        advanceUntilIdle()

        val saved = circles.observeAll().first().single()
        assertThat(form.uiState.value.savedId).isEqualTo(saved.circle.id)
        assertThat(saved.circle.name).isEqualTo("Family")
        assertThat(saved.circle.currency).isEqualTo("USD")
        assertThat(saved.members.single().isMe).isTrue()
        assertThat(saved.members.single().place).isNull()
        assertThat(saved.payments).isEmpty()
    }

    @Test
    fun `an organiser's list goes on with the next free turn`() = runTest(dispatcher) {
        val form = form()
        form.onRoundsChanged("3")
        form.onOrganiserChanged(true)
        form.onShareChanged(form.uiState.value.shares.single().copy(place = 1))
        form.onShareAdded(false)
        form.onShareAdded(false)
        form.onShareAdded(false)
        assertThat(form.uiState.value.shares.map { it.place }).containsExactly(1, 2, 3, null).inOrder()
        form.onOrganiserChanged(false)
        assertThat(form.uiState.value.shares).hasSize(1)
    }

    @Test
    fun `an amount that can't be halved is refused`() = runTest(dispatcher) {
        val form = form()
        form.onNameChanged("Family")
        form.onRoundsChanged("4")
        form.onWalletSelected(store.wallets["yen"])
        form.onAmountChanged("1001")
        form.onShareChanged(form.uiState.value.shares.single().copy(isHalf = true))
        form.save()
        assertThat(resource(form.uiState.value.amountError)).isEqualTo(R.string.error_circle_half)
    }

    @Test
    fun `a circle from before today starts up to date`() = runTest(dispatcher) {
        val form = form()
        form.onNameChanged("Family")
        form.onAmountChanged("100")
        form.onRoundsChanged("10")
        form.onFrequencySelected(RecurrenceFrequency.WEEKLY)
        assertThat(form.uiState.value.hasPast).isFalse()
        form.onStartPicked((today - 10) * LocalDays.DAY_MILLIS)
        assertThat(form.uiState.value.hasPast).isTrue()
        form.save()
        advanceUntilIdle()
        assertThat(circles.observeAll().first().single().payments).hasSize(2)
        assertThat(store.balanceOf("cash")).isEqualTo(BigDecimal("1000"))
    }

    @Test
    fun `paying in suggests what is missing, and can be undone`() = runTest(dispatcher) {
        add()
        val form = payment(CircleMoney.PAY_IN)
        assertThat(form.uiState.value.amount).isEqualTo("100.00")
        assertThat(form.uiState.value.wallet?.id).isEqualTo("cash")
        assertThat(form.uiState.value.wallets).hasSize(1)
        form.onAmountChanged("100.01")
        form.save()
        assertThat(resource(form.uiState.value.amountError)).isEqualTo(R.string.circle_too_much)
        form.onAmountChanged("100")
        form.save()
        form.save()
        advanceUntilIdle()
        assertThat(form.uiState.value.isSaved).isTrue()
        assertThat(store.balanceOf("cash").toInt()).isEqualTo(900)

        assertThat(savedEntries.notice.value!!.undo!!.act()).isTrue()
        assertThat(store.balanceOf("cash").toInt()).isEqualTo(1000)
        assertThat(book().payments).isEmpty()
    }

    @Test
    fun `the pot comes with the payment that was taken off`() = runTest(dispatcher) {
        add()
        val form = payment(CircleMoney.GET_POT)
        assertThat(form.uiState.value.canBeKeptBack).isTrue()
        form.onKeptBackChanged(true)
        form.save()
        advanceUntilIdle()
        assertThat(store.balanceOf("cash").toInt()).isEqualTo(1200)
        assertThat(savedEntries.notice.value!!.undo!!.act()).isTrue()
        assertThat(store.balanceOf("cash").toInt()).isEqualTo(1000)
    }

    @Test
    fun `there is no form for what is done already`() = runTest(dispatcher) {
        add()
        useCase.payIn("c", 1, setOf("me"), HowPaid(today)).getOrThrow()
        assertThat(resource(payment(CircleMoney.PAY_IN).uiState.value.loadError)).isEqualTo(R.string.circle_nothing_open)
    }

    @Test
    fun `the page marks payments of others, changes turns and deletes, all with a way back`() = runTest(dispatcher) {
        add(organiser = true)
        val page = CircleViewModel(circles, store.currencyRepository, useCase, savedEntries, notifications)
        page.refresh("c")
        advanceUntilIdle()
        assertThat(page.uiState.value.shownRound).isEqualTo(1)
        page.markPaid(setOf("Ali"))
        advanceUntilIdle()
        assertThat(page.uiState.value.book!!.unpaid(1).map { it.id }).containsExactly("me")
        savedEntries.notice.value!!.undo!!.act()
        assertThat(book().payments).isEmpty()

        val me = book().mine.single()
        page.move(me, book().swapTargets(me, today).first { it.place == 2 })
        advanceUntilIdle()
        assertThat(book().mine.single().place).isEqualTo(2)

        page.delete()
        advanceUntilIdle()
        assertThat(page.uiState.value.isDeleted).isTrue()
        assertThat(page.uiState.value.loadError).isNull()
        assertThat(savedEntries.notice.value!!.undo!!.act()).isTrue()
        assertThat(book().members).hasSize(2)
    }

    @Test
    fun `paying a round takes away its notification and leaves the others`() = runTest(dispatcher) {
        add(organiser = true, start = today - 7)
        payment(CircleMoney.PAY_IN, round = 1).save()
        advanceUntilIdle()
        // The turn, the second round and the list of the first one are still open, and the third round is a week away
        verify(exactly = 1) { notifier.keepOfCircle("c", setOf("c/GET_POT/1", "c/PAY_IN/2", "c/PAY_IN/3", "c/LIST/1")) }

        val page = CircleViewModel(circles, store.currencyRepository, useCase, savedEntries, notifications)
        page.refresh("c")
        advanceUntilIdle()
        page.onRoundShown(1)
        page.markPaid(setOf("Ali"))
        advanceUntilIdle()
        verify(exactly = 1) { notifier.keepOfCircle("c", setOf("c/GET_POT/1", "c/PAY_IN/2", "c/PAY_IN/3")) }
        page.delete()
        advanceUntilIdle()
        verify(exactly = 1) { notifier.keepOfCircle("c", emptySet()) }
    }
}
