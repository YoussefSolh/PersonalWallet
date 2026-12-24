package com.youssefsolh.personalwallet.presentation.left

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.left.Household
import com.youssefsolh.personalwallet.domain.left.LeftUntilPayDay
import com.youssefsolh.personalwallet.domain.left.ObserveLeftUseCase
import com.youssefsolh.personalwallet.domain.left.PayDay
import com.youssefsolh.personalwallet.domain.left.PayDaySettings
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.testutil.FixedTime
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LeftViewModelTest {

    @get:Rule
    val time = FixedTime()

    private val dispatcher = StandardTestDispatcher()
    private val home = Household(time)

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
        home.wallet("bank", "1000")
        home.rule("rent", "600", on = "2026-03-20")
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(
        observe: ObserveLeftUseCase = home.observe,
        settings: PayDaySettings = home.payDaySettings,
        opened: String = "2026-03-15T10:30"
    ) = LeftViewModel(observe, settings, dispatcher).apply { now = { time.at(opened) + dispatcher.scheduler.currentTime } }

    private val LeftUiState.left: LeftUntilPayDay get() = overview!!.left!!

    @Test
    fun `it is worked out once somebody looks`() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        assertThat(viewModel.uiState.value.isLoading).isTrue()
        viewModel.uiState.test {
            assertThat(awaitItem().isLoading).isTrue()
            assertThat(awaitItem().left.amount.toInt()).isEqualTo(400)
        }
    }

    @Test
    fun `at midnight there is a day less, and on pay day it is about the next month`() = runTest(dispatcher) {
        viewModel(opened = "2026-03-23T23:59").uiState.test {
            skipItems(1)
            assertThat(awaitItem().left.days).isEqualTo(2)
            advanceTimeBy(60_001)
            assertThat(awaitItem().left.days).isEqualTo(1)
            advanceTimeBy(DAY)
            with(awaitItem().left) {
                assertThat(days).isEqualTo(31)
                assertThat(lastDay).isEqualTo(home.day("2026-04-24"))
            }
        }
    }

    @Test
    fun `an answer to the question shows the number at once`() = runTest(dispatcher) {
        home.periodSettings.isMonthStartDayChosen.value = false
        val viewModel = viewModel()
        viewModel.uiState.test {
            skipItems(1)
            with(awaitItem().overview!!) {
                assertThat(left).isNull()
                assertThat(isCardShown).isTrue()
            }
            viewModel.choosePayDay(PayDay.DayOfMonth(20))
            with(awaitItem()) {
                assertThat(left.lastDay).isEqualTo(home.day("2026-03-19"))
                // The rent is due on pay day
                assertThat(left.amount.toInt()).isEqualTo(1000)
            }
        }
    }

    @Test
    fun `once sent away the card stays away`() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.uiState.test {
            skipItems(1)
            assertThat(awaitItem().overview!!.isCardShown).isTrue()
            viewModel.showOnHome(false)
            assertThat(awaitItem().overview!!.isCardShown).isFalse()
        }
    }

    @Test
    fun `a failure is told in plain words, and can be tried again`() = runTest(dispatcher) {
        val observe: ObserveLeftUseCase = mockk()
        val overview = home.overview("2026-03-15T10:30")
        every { observe(any()) } returnsMany listOf(flow { throw IllegalStateException("disk") }, flowOf(overview))
        val viewModel = viewModel(observe)
        viewModel.uiState.test {
            skipItems(1)
            with(awaitItem()) {
                assertThat(loadError).isEqualTo(uiText(R.string.left_load_failed))
                assertThat(isLoading).isFalse()
            }
            viewModel.retry()
            assertThat(awaitItem()).isEqualTo(LeftUiState(overview))
        }
    }

    @Test
    fun `when the pay day can not be saved, it says so once`() = runTest(dispatcher) {
        val broken = object : PayDaySettings by home.payDaySettings {
            override suspend fun setPayDay(payDay: PayDay) = throw IllegalStateException("disk")
        }
        val viewModel = viewModel(settings = broken)
        viewModel.uiState.test {
            skipItems(2)
            viewModel.choosePayDay(PayDay.DayOfMonth(20))
            assertThat(awaitItem().message).isEqualTo(uiText(R.string.reminders_save_failed))
            viewModel.clearMessage()
            assertThat(awaitItem().message).isNull()
        }
    }

    private companion object {
        const val DAY = 24L * 60 * 60 * 1000
    }
}
