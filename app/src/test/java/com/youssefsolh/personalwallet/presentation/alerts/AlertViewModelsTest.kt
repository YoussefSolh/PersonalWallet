package com.youssefsolh.personalwallet.presentation.alerts

import androidx.lifecycle.viewModelScope
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.reminders.ReminderKind
import com.youssefsolh.personalwallet.data.reminders.ReminderNotifier
import com.youssefsolh.personalwallet.domain.model.AccountType
import com.youssefsolh.personalwallet.domain.model.AlertKind
import com.youssefsolh.personalwallet.domain.model.CardReminderPlan
import com.youssefsolh.personalwallet.domain.model.InterestPeriod
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.shortfall.ObserveShortfallsUseCase
import com.youssefsolh.personalwallet.domain.shortfall.ShortfallOutlook
import com.youssefsolh.personalwallet.domain.usecase.CardBillAlerts
import com.youssefsolh.personalwallet.domain.usecase.CardRemindersUseCase
import com.youssefsolh.personalwallet.domain.usecase.InterestAlerts
import com.youssefsolh.personalwallet.domain.usecase.LowBalanceAlerts
import com.youssefsolh.personalwallet.domain.usecase.ObserveAlertsUseCase
import com.youssefsolh.personalwallet.domain.usecase.ObserveCardUseCase
import com.youssefsolh.personalwallet.domain.usecase.ObserveInterestUseCase
import com.youssefsolh.personalwallet.domain.usecase.ObserveLowBalancesUseCase
import com.youssefsolh.personalwallet.domain.usecase.SetCardPlanUseCase
import com.youssefsolh.personalwallet.domain.util.FirstContent
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.cards.PayCardRoute
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.home.HomeNotice
import com.youssefsolh.personalwallet.presentation.navigation.AddTransactionRoute
import com.youssefsolh.personalwallet.presentation.navigation.WalletDetailRoute
import com.youssefsolh.personalwallet.testutil.FakeAlertStore
import com.youssefsolh.personalwallet.testutil.FakeReminderStore
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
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
import kotlin.coroutines.ContinuationInterceptor

/** The list behind the bell, the plan of a card, and when the app asks for the permission. */
@OptIn(ExperimentalCoroutinesApi::class)
class AlertViewModelsTest {

    @get:Rule
    val time = FixedTime()

    private val dispatcher = StandardTestDispatcher()
    private val store = InMemoryWalletStore()

    /** Follows changes, which the store in memory does not. */
    private val wallets = MutableStateFlow(emptyList<Wallet>())
    private val walletRepository = object : WalletRepository by store.walletRepository {
        override suspend fun getAllWallets(): Flow<List<Wallet>> = wallets
        override suspend fun updateWallet(wallet: Wallet) {
            store.walletRepository.updateWallet(wallet)
            wallets.value = store.wallets.values.toList()
        }
    }
    private val settings = FakeReminderStore()
    private val alerts = FakeAlertStore()
    private val notifier: ReminderNotifier = mockk(relaxed = true)
    private val savedEntries = SavedEntries()
    private var now = time.at("2026-03-20T10:00")

    private val cardReminders = CardRemindersUseCase(
        ObserveCardUseCase(walletRepository, store.transactionRepository, store.recurringRepository, mockk()),
        store.transactionRepository, settings, alerts
    )
    private var outlook = ShortfallOutlook()
    private val shortfalls: ObserveShortfallsUseCase = mockk { every { outlook(any()) } answers { flowOf(this@AlertViewModelsTest.outlook) } }
    private val list by lazy {
        AlertsViewModel(
            ObserveAlertsUseCase(setOf(CardBillAlerts(cardReminders)), alerts), alerts, walletRepository, notifier, shortfalls, savedEntries, dispatcher, FirstContent(longestWait = 0, pause = 0)
        ).apply {
            now = { this@AlertViewModelsTest.now }
            onShown()
        }
    }
    private val today get() = LocalDays.number(now)
    private val bill get() = "card/visa/${LocalDays.number(time.at("2026-03-05"))}"

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
        every { notifier.isAllowed() } returns true
        every { notifier.blockedKinds() } returns emptySet()
        setCard(dueDay = 20)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun setCard(dueDay: Int?) {
        store.addWallet("visa", "-80")
        store.wallets["visa"] = store.wallets.getValue("visa").copy(
            kind = WalletKind.CARD, statementDay = 5, dueDay = dueDay, openingBalance = BigDecimal(-80), createdAt = time.at("2026-03-01")
        )
        wallets.value = store.wallets.values.toList()
    }

    @Test
    fun `what was looked at is not new any more, but stays marked while the page is open`() = runTest(dispatcher) {
        list
        advanceUntilIdle()
        assertThat(list.uiState.value.newCount).isEqualTo(1)
        list.onSeen(list.uiState.value.alerts)
        advanceUntilIdle()
        assertThat(list.uiState.value.newCount).isEqualTo(0)
        assertThat(list.uiState.value.newHere).containsExactly("$bill/$today")
        verify { notifier.keepOnly(setOf("visa"), emptySet()) }
    }

    @Test
    fun `a list from yesterday takes no notification of today away`() = runTest(dispatcher) {
        settings.update { it.copy(card = CardReminderPlan.asBefore(isOn = true, daysBefore = 0)) }
        now = time.at("2026-03-19T20:00")
        list
        advanceUntilIdle()
        verify(exactly = 1) { notifier.keepOnly(emptySet(), emptySet()) }
        // The bill is told of for the first time. After that only the wallets change, and then only the marks
        now = time.at("2026-03-20T09:00")
        store.addWallet("cash", "5")
        wallets.value = store.wallets.values.toList()
        alerts.markSeen(listOf("something"))
        advanceUntilIdle()
        verify(exactly = 1) { notifier.keepOnly(emptySet(), emptySet()) }
        verify(atLeast = 1) { notifier.keepOnly(setOf("visa"), emptySet()) }
    }

    @Test
    fun `an empty list knows whether that is good news, and the bell does not ask`() = runTest(dispatcher) {
        outlook = ShortfallOutlook(isUnknown = true)
        list
        advanceUntilIdle()
        // Something is in it, and speaks for itself
        assertThat(list.uiState.value.outlook).isNull()
        list.clear(list.uiState.value.alerts)
        advanceUntilIdle()
        assertThat(list.uiState.value.outlook?.isUnknown).isTrue()

        clearMocks(shortfalls, answers = false)
        val bell = AlertsViewModel(
            ObserveAlertsUseCase(emptySet(), alerts), alerts, walletRepository, notifier, shortfalls, savedEntries, dispatcher, FirstContent(longestWait = 0, pause = 0)
        ).apply { onShown(isUrgent = false) }
        advanceUntilIdle()
        assertThat(bell.uiState.value.isLoading).isFalse()
        verify(exactly = 0) { shortfalls.outlook(any()) }
    }

    @Test
    fun `clearing can be undone, and takes the notification away as well`() = runTest(dispatcher) {
        list
        advanceUntilIdle()
        list.clear(list.uiState.value.alerts)
        advanceUntilIdle()
        assertThat(list.uiState.value.alerts).isEmpty()
        verify { notifier.keepOnly(emptySet(), emptySet()) }
        assertThat(savedEntries.notice.value!!.undo!!.act()).isTrue()
        advanceUntilIdle()
        assertThat(list.uiState.value.alerts).hasSize(1)
    }

    @Test
    fun `remind me tomorrow brings it back tomorrow, once for each time it was asked for`() = runTest(dispatcher) {
        list.putOffCards()
        list.putOffCards()
        advanceUntilIdle()
        assertThat(alerts.marks.value.putOff).containsExactly(bill, today + 1)
        assertThat(list.uiState.value.alerts).isEmpty()
        now += LocalDays.DAY_MILLIS
        list.onShown()
        advanceUntilIdle()
        assertThat(list.uiState.value.alerts).hasSize(1)
    }

    @Test
    fun `a card whose due day nobody has entered is named`() = runTest(dispatcher) {
        setCard(dueDay = null)
        list
        advanceUntilIdle()
        assertThat(list.uiState.value.cardsWithoutDays.map { it.id }).containsExactly("visa")
    }

    @Test
    fun `the page asks for the permission once, and not when there is one`() = runTest(dispatcher) {
        assertThat(list.mayAsk()).isFalse()
        every { notifier.isAllowed() } returns false
        assertThat(list.mayAsk()).isTrue()
        assertThat(list.mayAsk()).isFalse()
    }

    private fun question() =
        FirstDueDayViewModel(walletRepository, settings, alerts, notifier, dispatcher)

    @Test
    fun `looking for the first due day keeps off the main thread`() = runTest(dispatcher) {
        val background = StandardTestDispatcher(testScheduler, name = "background")
        var where: ContinuationInterceptor? = null
        val watched = object : WalletRepository by walletRepository {
            override suspend fun getAllWallets(): Flow<List<Wallet>> {
                where = currentCoroutineContext()[ContinuationInterceptor]
                return wallets
            }
        }
        FirstDueDayViewModel(watched, settings, alerts, notifier, background)
        advanceUntilIdle()
        assertThat(where).isSameInstanceAs(background)
    }

    @Test
    fun `the first due day is the moment to ask, and not the start of the app`() = runTest(dispatcher) {
        every { notifier.isAllowed() } returns false
        val later = question()
        advanceUntilIdle()
        // It was there before
        assertThat(later.isToAsk.value).isFalse()
        later.viewModelScope.cancel()

        setCard(dueDay = null)
        val first = question()
        advanceUntilIdle()
        assertThat(first.isToAsk.value).isFalse()
        setCard(dueDay = 20)
        advanceUntilIdle()
        assertThat(first.isToAsk.value).isTrue()
        // Nobody has asked yet, and the app was closed before a tour was over
        assertThat(alerts.isAsked).isFalse()
        first.viewModelScope.cancel()
        val next = question()
        advanceUntilIdle()
        assertThat(next.isToAsk.value).isTrue()
        assertThat(next.isStillToAsk()).isTrue()
        next.onAsked()
        advanceUntilIdle()
        assertThat(alerts.isAsked).isTrue()
        assertThat(next.isToAsk.value).isFalse()
        setCard(dueDay = null)
        advanceUntilIdle()
        setCard(dueDay = 20)
        advanceUntilIdle()
        assertThat(next.isToAsk.value).isFalse()
    }

    @Test
    fun `whoever wants to be told only in the app is not asked`() = runTest(dispatcher) {
        every { notifier.isAllowed() } returns false
        settings.update { it.copy(card = CardReminderPlan(kind = AlertKind.IN_APP)) }
        setCard(dueDay = null)
        val question = question()
        advanceUntilIdle()
        setCard(dueDay = 20)
        advanceUntilIdle()
        assertThat(question.isToAsk.value).isFalse()
        assertThat(alerts.isAsked).isFalse()
    }

    private fun plan(cardId: String?) =
        CardPlanViewModel(settings, SetCardPlanUseCase(walletRepository, store.runner), walletRepository, notifier).apply { start(cardId) }

    @Test
    fun `the plan for all cards is a setting`() = runTest(dispatcher) {
        val viewModel = plan(null)
        advanceUntilIdle()
        viewModel.change { it.copy(untilPaid = true) }
        viewModel.change { it.copy(kind = AlertKind.URGENT) }
        advanceUntilIdle()
        assertThat(settings.settings.value.card).isEqualTo(CardReminderPlan(untilPaid = true, kind = AlertKind.URGENT))
        assertThat(viewModel.uiState.value.plan).isEqualTo(settings.settings.value.card)
        assertThat(store.wallets.getValue("visa").cardReminders).isNull()
    }

    @Test
    fun `a card begins its own plan with that for all, and can go back`() = runTest(dispatcher) {
        settings.update { it.copy(card = CardReminderPlan(daysBefore = setOf(7))) }
        val viewModel = plan("visa")
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.isOwn).isFalse()
        viewModel.setOwn(true)
        viewModel.change { it.copy(daysBefore = it.daysBefore + 1) }
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.isOwn).isTrue()
        assertThat(CardReminderPlan.from(store.wallets.getValue("visa").cardReminders)).isEqualTo(CardReminderPlan(daysBefore = setOf(7, 1)))
        assertThat(settings.settings.value.card.daysBefore).containsExactly(7)
        assertThat(plan(null).also { advanceUntilIdle() }.uiState.value.cardsWithOwn.map { it.first.id }).containsExactly("visa")

        viewModel.setOwn(false)
        advanceUntilIdle()
        assertThat(store.wallets.getValue("visa").cardReminders).isNull()
        assertThat(viewModel.uiState.value.plan).isEqualTo(settings.settings.value.card)
    }

    @Test
    fun `it says which group the phone silences`() = runTest(dispatcher) {
        every { notifier.blockedKinds() } returns setOf(ReminderKind.CARDS_URGENT)
        val viewModel = plan(null)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.silenced).isNull()
        viewModel.change { it.copy(kind = AlertKind.URGENT) }
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.silenced).isEqualTo(ReminderKind.CARDS_URGENT)
        // The first one silences all of them
        every { notifier.blockedKinds() } returns setOf(ReminderKind.CARDS)
        viewModel.checkPhone()
        assertThat(viewModel.uiState.value.silenced).isEqualTo(ReminderKind.CARDS)
    }

    @Test
    fun `Home speaks of an account with too little in it, until it is closed or there is enough again`() = runTest(dispatcher) {
        fun hold(balance: String) {
            store.wallets["bank"] = Wallet("bank", "Bank", BigDecimal(balance), lowBalance = BigDecimal("100"))
            wallets.value = store.wallets.values.toList()
        }
        val notice = LowBalanceNotice(LowBalanceAlerts(ObserveLowBalancesUseCase(walletRepository)), alerts)
        hold("120")
        assertThat(notice.observe().first()).isNull()
        hold("80")
        assertThat(notice.observe().first()!!.destination).isEqualTo(WalletDetailRoute("bank"))
        notice.onDismissed()
        assertThat(notice.observe().first()).isNull()
    }

    @Test
    fun `Home speaks of interest that waits, and leads to its form`() = runTest(dispatcher) {
        store.wallets["savings"] = Wallet(
            "savings", "Savings", BigDecimal("1000"), openingBalance = BigDecimal("1000"), createdAt = time.at("2026-01-01"),
            accountType = AccountType.SAVINGS_ACCOUNT, interestRate = BigDecimal("3"), interestEvery = InterestPeriod.MONTH, interestDay = 1
        )
        wallets.value = store.wallets.values.toList()
        val source = InterestAlerts(ObserveInterestUseCase(walletRepository, store.transactionRepository))
        val notice = InterestNotice(source, alerts).apply { now = { this@AlertViewModelsTest.now } }
        val shown = notice.observe().first()!!
        assertThat(shown.importance).isEqualTo(HomeNotice.Importance.HINT)
        assertThat((shown.destination as AddTransactionRoute).walletId).isEqualTo("savings")
    }

    @Test
    fun `Home speaks of a bill that is due soon, and leads to its payment`() = runTest(dispatcher) {
        val notice = CardBillNotice(CardBillAlerts(cardReminders), alerts).apply { now = { this@AlertViewModelsTest.now } }
        assertThat(notice.observe().first()!!.destination).isEqualTo(PayCardRoute("visa", LocalDays.number(time.at("2026-03-05"))))
        notice.onDismissed()
        assertThat(notice.observe().first()).isNull()
        // The bill is there, but there is time
        now = time.at("2026-03-07T10:00")
        assertThat(cardReminders.observe { now }.first()).hasSize(1)
        assertThat(notice.observe().first()).isNull()
    }
}
