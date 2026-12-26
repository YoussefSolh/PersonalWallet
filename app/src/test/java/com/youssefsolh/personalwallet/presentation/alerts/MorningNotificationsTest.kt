package com.youssefsolh.personalwallet.presentation.alerts

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.HiddenAmountsStore
import com.youssefsolh.personalwallet.data.local.Look
import com.youssefsolh.personalwallet.data.local.LookSettings
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.data.reminders.ReminderNotifier
import com.youssefsolh.personalwallet.domain.model.CardReminderPlan
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.shortfall.ObserveShortfallsUseCase
import com.youssefsolh.personalwallet.domain.shortfall.ShortfallOutlook
import com.youssefsolh.personalwallet.domain.usecase.CardBillAlerts
import com.youssefsolh.personalwallet.domain.usecase.CardRemindersUseCase
import com.youssefsolh.personalwallet.domain.usecase.LowBalanceAlerts
import com.youssefsolh.personalwallet.domain.usecase.ObserveAlertsUseCase
import com.youssefsolh.personalwallet.domain.usecase.ObserveCardUseCase
import com.youssefsolh.personalwallet.domain.usecase.ObserveLowBalancesUseCase
import com.youssefsolh.personalwallet.domain.usecase.TellLowBalancesUseCase
import com.youssefsolh.personalwallet.domain.util.FirstContent
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.testutil.FakeAlertStore
import com.youssefsolh.personalwallet.testutil.FakeReminderStore
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.math.BigDecimal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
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
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** The morning run and the open app on the same day: what the phone has just told is still there afterwards. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class MorningNotificationsTest {
    @get:Rule
    val time = FixedTime()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val manager = app.getSystemService(NotificationManager::class.java)
    private val dispatcher = StandardTestDispatcher()
    private val store = InMemoryWalletStore()
    private val wallets = MutableStateFlow(emptyList<Wallet>())
    private val walletRepository = object : WalletRepository by store.walletRepository {
        override suspend fun getAllWallets(): Flow<List<Wallet>> = wallets
    }
    private val settings = FakeReminderStore()
    private val alerts = FakeAlertStore()
    private val appLock = MutableStateFlow(false)
    private val preferences: UserPreferences = mockk { every { appLockEnabled } returns appLock }
    private val hidden: HiddenAmountsStore = mockk { every { areHidden } returns MutableStateFlow(false) }
    private val categories: CategoryRepository = mockk { coEvery { getAllCategoriesIncludingDeleted() } returns flowOf(emptyList()) }
    private val look: LookSettings = mockk { every { look } returns MutableStateFlow(Look()) }
    private val notifier = ReminderNotifier(app, preferences, hidden, look, { walletRepository }, { categories }, { store.currencyRepository })
    private var now = 0L
    private val cards = CardRemindersUseCase(
        ObserveCardUseCase(walletRepository, store.transactionRepository, store.recurringRepository, mockk()),
        store.transactionRepository, settings, alerts
    )
    private val low = ObserveLowBalancesUseCase(walletRepository)
    private val observe = ObserveAlertsUseCase(setOf(CardBillAlerts(cards), LowBalanceAlerts(low)), alerts)
    private val shortfalls: ObserveShortfallsUseCase = mockk { every { outlook(any()) } returns flowOf(ShortfallOutlook()) }
    private val list by lazy {
        AlertsViewModel(observe, alerts, walletRepository, notifier, shortfalls, SavedEntries(), dispatcher, FirstContent(longestWait = 0, pause = 0))
            .apply { now = { this@MorningNotificationsTest.now } }
    }

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        addCard("visa")
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun addCard(id: String) {
        store.addWallet(id, "-80")
        store.wallets[id] = store.wallets.getValue(id).copy(
            kind = WalletKind.CARD, statementDay = 5, dueDay = 20, openingBalance = BigDecimal(-80), createdAt = time.at("2026-03-01")
        )
        wallets.value = store.wallets.values.toList()
    }

    private fun shown() = manager.activeNotifications.map { it.tag }

    /** As ReminderRuns.daily does it, in its order. */
    private suspend fun morning(day: String) {
        now = time.at("${day}T09:00")
        val today = LocalDays.number(now)
        notifier.show(cards.notified(now, today..today))
        assertThat(shown()).isNotEmpty()
        TellLowBalancesUseCase(low, alerts)(true) { notifier.showLowBalances(it) }
        observe.tidyUp(now)
    }

    @Test
    fun `with app lock on, the reminder of a bill is still there after the app was opened`() = runTest(dispatcher) {
        appLock.value = true
        morning("2026-03-20")
        list.onShown()
        advanceUntilIdle()
        assertThat(list.uiState.value.alerts).hasSize(1)
        assertThat(shown()).containsExactly("cards")
    }

    @Test
    fun `with app lock on, the first reminder of the day outlives a list from the day before`() = runTest(dispatcher) {
        appLock.value = true
        now = time.at("2026-03-19T20:00")
        list.onShown()
        advanceUntilIdle()
        list.onSeen(list.uiState.value.alerts)
        advanceUntilIdle()
        morning("2026-03-20")
        assertThat(shown()).containsExactly("cards")
        advanceUntilIdle()
        assertThat(shown()).containsExactly("cards")
    }

    @Test
    fun `the first reminder of a bill and of a low balance outlive a list from the day before`() = runTest(dispatcher) {
        settings.update { it.copy(card = CardReminderPlan.asBefore(isOn = true, daysBefore = 0)) }
        now = time.at("2026-03-19T20:00")
        store.wallets["bank"] = Wallet("bank", "Bank", BigDecimal("50"), lowBalance = BigDecimal("100"))
        wallets.value = store.wallets.values.toList()
        list.onShown()
        advanceUntilIdle()
        morning("2026-03-20")
        assertThat(shown()).containsAtLeast("card:visa", "low:bank")
        advanceUntilIdle()
        assertThat(shown()).containsAtLeast("card:visa", "low:bank")
    }

    @Test
    fun `with app lock on, the reminder stays for the other card when one is paid`() = runTest(dispatcher) {
        addCard("master")
        appLock.value = true
        morning("2026-03-20")
        notifier.removeCard("visa")
        assertThat(shown()).containsExactly("cards")
    }

    @Test
    fun `two cards, one of them mentioned for the first time, both stay`() = runTest(dispatcher) {
        settings.update { it.copy(card = CardReminderPlan.asBefore(isOn = true, daysBefore = 0)) }
        addCard("master")
        store.wallets["master"] = store.wallets.getValue("master").copy(cardReminders = CardReminderPlan().toText())
        wallets.value = store.wallets.values.toList()
        now = time.at("2026-03-19T20:00")
        list.onShown()
        advanceUntilIdle()
        list.onSeen(list.uiState.value.alerts)
        advanceUntilIdle()
        morning("2026-03-20")
        assertThat(shown()).containsExactly("cards_summary", "card:visa", "card:master")
        advanceUntilIdle()
        assertThat(shown()).containsExactly("cards_summary", "card:visa", "card:master")
    }
}
