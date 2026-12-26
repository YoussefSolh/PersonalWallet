package com.youssefsolh.personalwallet.presentation.planning

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.data.reminders.ReminderKind
import com.youssefsolh.personalwallet.data.reminders.ReminderNotifier
import com.youssefsolh.personalwallet.data.reminders.ReminderPlanner
import com.youssefsolh.personalwallet.domain.circles.HasCirclesUseCase
import com.youssefsolh.personalwallet.domain.model.AlertKind
import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.ReminderSettings
import com.youssefsolh.personalwallet.domain.model.SavingsCircle
import com.youssefsolh.personalwallet.domain.repository.ReminderStore
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.testutil.FakeCircles
import com.youssefsolh.personalwallet.testutil.FakeReminderStore
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.math.BigDecimal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReminderSettingsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val store = FakeReminderStore()
    private val planner: ReminderPlanner = mockk(relaxed = true)
    private val notifier: ReminderNotifier = mockk(relaxed = true)
    private val circles = FakeCircles()
    private val appLock = MutableStateFlow(false)
    private val preferences: UserPreferences = mockk { every { appLockEnabled } returns appLock }

    private fun viewModel(store: ReminderStore = this.store) = 
        ReminderSettingsViewModel(store, planner, notifier, preferences, HasCirclesUseCase(circles))

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        every { notifier.isAllowed() } returns true
        every { notifier.blockedKinds() } returns emptySet()
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `savings groups are named only to somebody who has one`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.hasCircles).isFalse()
        val circle = SavingsCircle("c", "Family", "USD", BigDecimal.TEN, RecurrenceFrequency.MONTHLY, startDay = 20_000, rounds = 3)
        circles.insert(circle, listOf(CircleMember("me", "c", "", isMe = true, place = 1)))
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.hasCircles).isTrue()
        // Stopped, and nothing is open
        circles.update(circle.copy(closedDay = 20_001))
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.hasCircles).isFalse()
    }

    @Test
    fun `everything but the question in the evening is on at first`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        assertThat(viewModel.uiState.value.settings).isNull()
        advanceUntilIdle()
        val settings = viewModel.uiState.value.settings!!
        assertThat(ReminderKind.entries.filter { settings.isOn(it) })
            .containsExactlyElementsIn(ReminderKind.entries - ReminderKind.EVENING)
    }

    @Test
    fun `each change is stored, and the reminders are planned anew`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        viewModel.onPermissionAnswered(ReminderKind.EVENING, isAllowed = true)
        viewModel.setEnabled(ReminderKind.DEBTS, false)
        viewModel.setDaysBefore(3)
        viewModel.setMorningTime(7 * 60)
        viewModel.setEveningTime(21 * 60 + 30)
        advanceUntilIdle()

        val expected = ReminderSettings(debts = false, daysBefore = 3, evening = true, morningTime = 420, eveningTime = 1290)
        assertThat(store.settings.value).isEqualTo(expected)
        assertThat(viewModel.uiState.value.settings).isEqualTo(expected)
        coVerify(exactly = 5) { planner.plan(any(), any()) }
    }

    @Test
    fun `without the permission the switch goes back and it is explained why`() = runTest(testDispatcher) {
        every { notifier.isAllowed() } returns false
        val viewModel = viewModel()
        viewModel.onPermissionAnswered(ReminderKind.EVENING, isAllowed = false)
        advanceUntilIdle()
        assertThat(store.settings.value.evening).isFalse()
        assertThat(viewModel.uiState.value.wasRefused).isTrue()
        assertThat(viewModel.uiState.value.isBlocked).isTrue()

        // Allowed in the phone's settings since
        every { notifier.isAllowed() } returns true
        viewModel.checkPhone()
        assertThat(viewModel.uiState.value.wasRefused).isFalse()
        assertThat(viewModel.uiState.value.isBlocked).isFalse()
    }

    @Test
    fun `it shows which kinds the phone silences`() = runTest(testDispatcher) {
        every { notifier.blockedKinds() } returns setOf(ReminderKind.DEBTS)
        val viewModel = viewModel()
        viewModel.checkPhone()
        assertThat(viewModel.uiState.value.blockedKinds).containsExactly(ReminderKind.DEBTS)

        // When everything is blocked, that is all there is to say
        every { notifier.isAllowed() } returns false
        viewModel.checkPhone()
        assertThat(viewModel.uiState.value.isBlocked).isTrue()
        assertThat(viewModel.uiState.value.blockedKinds).isEmpty()
    }

    @Test
    fun `it knows whether app lock hides names and amounts`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.isAppLockOn).isFalse()
        appLock.value = true
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.isAppLockOn).isTrue()
    }

    @Test
    fun `a test comes the way that is chosen for cards, and it is said when the phone holds it back`() = runTest(testDispatcher) {
        store.update { it.copy(card = it.card.copy(kind = AlertKind.QUIET)) }
        every { notifier.showTest(AlertKind.QUIET) } returns true
        val viewModel = viewModel()
        advanceUntilIdle()
        viewModel.sendTest()
        assertThat(viewModel.uiState.value.message).isNull()
        every { notifier.showTest(any()) } returns false
        viewModel.sendTest()
        assertThat(viewModel.uiState.value.message).isEqualTo(uiText(R.string.plan_test_failed))
    }

    @Test
    fun `a change that could not be stored is said`() = runTest(testDispatcher) {
        val broken = object : ReminderStore by store {
            override suspend fun update(change: (ReminderSettings) -> ReminderSettings) = throw IllegalStateException("disk")
        }
        val viewModel = viewModel(broken)
        viewModel.setEnabled(ReminderKind.BILLS, false)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.message).isEqualTo(uiText(R.string.reminders_save_failed))
        assertThat(viewModel.uiState.value.settings?.bills).isTrue()
    }
}
