package com.youssefsolh.personalwallet.presentation.guide

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.usecase.HasDueDatesUseCase
import com.youssefsolh.personalwallet.testutil.FakeAlertStore
import com.youssefsolh.personalwallet.testutil.MemorySettings
import com.youssefsolh.personalwallet.testutil.afterProcessDeath
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class GuideViewModelTest {

    private val memory = GuideMemory(MemorySettings())
    private val wallets = MutableStateFlow(listOf(Wallet(id = "cash", name = "Cash", balance = BigDecimal.ZERO)))
    private val alerts = FakeAlertStore()
    private val walletRepository: WalletRepository = mockk { coEvery { getAllWallets() } returns wallets }
    private val ruleRepository: RecurringTransactionRepository = mockk {
        coEvery { getAll() } returns MutableStateFlow(emptyList<RecurringTransaction>())
    }

    private fun viewModel(state: SavedStateHandle = SavedStateHandle()) =
        GuideViewModel(memory, HasDueDatesUseCase(walletRepository, ruleRepository), alerts, state)

    @Before
    fun setMain() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun resetMain() = Dispatchers.resetMain()

    @Test
    fun `whoever updates is offered nothing`() {
        val guide = viewModel()
        assertThat(guide.isOfferOpen.value).isFalse()
        assertThat(guide.openTips.value).isEmpty()
        assertThat(guide.progress.value).isNull()
    }

    @Test
    fun `after the set-up the tour is offered until it is answered, and never again`() = runTest {
        viewModel().onSetUp()
        // The app was closed before anybody could answer
        val guide = viewModel()
        assertThat(guide.isOfferOpen.value).isTrue()

        guide.onLater()
        assertThat(guide.isOfferOpen.value).isFalse()
        assertThat(memory.isOfferOpen.first()).isFalse()
        assertThat(guide.progress.value).isNull()
    }

    @Test
    fun `a tour that was begun is not offered any more`() {
        val guide = viewModel()
        guide.onSetUp()
        guide.start(GuideTour.FIRST_STEPS)
        guide.end()
        assertThat(viewModel().isOfferOpen.value).isFalse()
    }

    @Test
    fun `a tip is shown once`() {
        val guide = viewModel()
        guide.onSetUp()
        assertThat(guide.openTips.value).isEqualTo(GuideTip.entries.toSet())
        guide.onTipRead(GuideTip.REPORTS)
        assertThat(viewModel().openTips.value).isEqualTo(GuideTip.entries.toSet() - GuideTip.REPORTS)
    }

    @Test
    fun `the tour is where it was after the phone has closed the app`() {
        val state = SavedStateHandle()
        val guide = viewModel(state)
        guide.start(GuideTour.FIRST_STEPS)
        guide.nextStep()
        assertThat(viewModel(state.afterProcessDeath()).progress.value).isEqualTo(guide.progress.value)

        guide.end()
        assertThat(viewModel(state.afterProcessDeath()).progress.value).isNull()
    }

    /** Up to the question whether to be told before something is due. */
    private fun GuideViewModel.goToTheQuestion() {
        start(GuideTour.FIRST_STEPS)
        while (progress.value!!.move.action != GuideAction.ASK) nextStep()
    }

    @Test
    fun `whoever wants no reminder is not asked by Android either`() = runTest {
        wallets.value += Wallet(id = "visa", name = "Visa", balance = BigDecimal.ZERO, kind = WalletKind.CARD)
        alerts.setToAsk()
        val guide = viewModel()
        guide.goToTheQuestion()
        assertThat(alerts.isToAsk.value).isTrue()
        guide.nextStep()
        assertThat(guide.progress.value).isNull()
        assertThat(alerts.isToAsk.value).isFalse()
        assertThat(alerts.isAsked).isTrue()
    }

    @Test
    fun `saying no without a due day leaves the question for the first one`() = runTest {
        wallets.value += Wallet(id = "visa", name = "Visa", balance = BigDecimal.ZERO, kind = WalletKind.CARD)
        val guide = viewModel()
        guide.goToTheQuestion()
        guide.nextStep()
        assertThat(alerts.isAsked).isFalse()
    }

    @Test
    fun `a card that is added on the way is asked about at the end`() {
        val guide = viewModel()
        guide.start(GuideTour.FIRST_STEPS)
        assertThat(guide.facts.value.hasDueDates).isFalse()
        wallets.value += Wallet(id = "visa", name = "Visa", balance = BigDecimal.ZERO, kind = WalletKind.CARD)
        assertThat(guide.facts.value.hasDueDates).isTrue()

        while (!guide.progress.value!!.isEnd(guide.facts.value)) guide.next()
        assertThat(guide.progress.value!!.move.target).isEqualTo(GuideTarget.REMINDER_KINDS)
    }
}
