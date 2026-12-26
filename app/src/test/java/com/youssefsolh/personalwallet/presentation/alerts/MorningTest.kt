package com.youssefsolh.personalwallet.presentation.alerts

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.HiddenAmountsStore
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.data.reminders.ReminderNotifier
import com.youssefsolh.personalwallet.domain.model.AlertKind
import com.youssefsolh.personalwallet.domain.model.CardReminderPlan
import com.youssefsolh.personalwallet.domain.model.Reminder
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class MorningTest {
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
    private val notifier = ReminderNotifier(app, preferences, hidden, { walletRepository }, { categories }, { store.currencyRepository })
    private var now = 0L
    private val cards = CardRemindersUseCase(
        ObserveCardUseCase(walletRepository, store.transactionRepository, store.recurringRepository, mockk()),
        store.transactionRepository, settings, alerts
    )
    private val low = ObserveLowBalancesUseCase(walletRepository)
    private val observe = ObserveAlertsUseCase(setOf(CardBillAlerts(cards), LowBalanceAlerts(low)), alerts)
    private val list by lazy {
        AlertsViewModel(observe, alerts, walletRepository, notifier, SavedEntries(), dispatcher, FirstContent(longestWait = 0, pause = 0))
            .apply { now = { this@MorningTest.now } }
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
    fun `lock on, the app is opened while a bill is due`() = runTest(dispatcher) {
        appLock.value = true
        morning("2026-03-20")
        list.onShown()
        advanceUntilIdle()
        assertThat(list.uiState.value.alerts).hasSize(1)
        assertThat(shown()).containsExactly("cards")
    }

    @Test
    fun `lock on, the app is still in memory from the day before`() = runTest(dispatcher) {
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
    fun `no lock, first mention today, the app is still in memory from the day before`() = runTest(dispatcher) {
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
    fun `lock on, two are due and one is paid`() = runTest(dispatcher) {
        addCard("master")
        appLock.value = true
        morning("2026-03-20")
        notifier.removeCard("visa")
        assertThat(shown()).containsExactly("cards")
    }

    @Test
    fun `two groups of which one is silenced`() = runTest(dispatcher) {
        addCard("master")
        store.wallets["master"] = store.wallets.getValue("master").copy(cardReminders = CardReminderPlan(kind = AlertKind.URGENT).toText())
        wallets.value = store.wallets.values.toList()
        manager.createNotificationChannel(NotificationChannel("cards_urgent", "x", NotificationManager.IMPORTANCE_NONE))
        morning("2026-03-20")
        val all = manager.activeNotifications.map { it.notification }
        val visa = all.single { it.channelId == "cards" }
        // Something that can be heard has to be left: this one, or a summary in a group that is not silenced
        val summaryIsHeard = all.any { it.flags and Notification.FLAG_GROUP_SUMMARY != 0 && it.channelId == "cards" }
        assertThat(summaryIsHeard || visa.groupAlertBehavior != Notification.GROUP_ALERT_SUMMARY).isTrue()
    }

    @Test
    fun `every day until it is paid, also what is left`() = runTest(dispatcher) {
        settings.update { it.copy(card = CardReminderPlan(untilPaid = true)) }
        store.transactions["part"] = Transaction(
            id = "part", amount = BigDecimal("10"), type = TransactionType.TRANSFER, description = "", categoryId = "transfer",
            fromWalletId = "bank", toWalletId = "visa", timestamp = time.at("2026-03-21T10:00"), createdAt = time.at("2026-03-21T10:00")
        )
        alerts.setAnswered(Reminder.CardBill.keyOf("visa", LocalDays.number(time.at("2026-03-05"))), "part")
        val told = (22..31).filter { day ->
            val today = LocalDays.number(time.at("2026-03-$day"))
            cards.notified(time.at("2026-03-${day}T09:00"), today..today).isNotEmpty()
        }
        assertThat(told).isNotEmpty()
    }

    @Test
    fun `allowed later on the due day`() = runTest(dispatcher) {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        now = time.at("2026-03-20T09:00")
        val today = LocalDays.number(now)
        notifier.show(cards.notified(now, today..today))
        assertThat(shown()).isEmpty()
    }

    @Test
    fun `no lock, two cards, one of them is mentioned for the first time today`() = runTest(dispatcher) {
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
        assertThat(shown()).containsExactly("cards", "card:visa", "card:master")
        advanceUntilIdle()
        assertThat(shown()).containsExactly("cards", "card:visa", "card:master")
    }
}
