package com.youssefsolh.personalwallet.presentation.planning

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.repository.PeriodSettings
import com.youssefsolh.personalwallet.domain.usecase.GetPeriodsUseCase
import com.youssefsolh.personalwallet.testutil.FakePeriodSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/** The setting "My month starts on". */
@OptIn(ExperimentalCoroutinesApi::class)
class MonthStartViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setMainDispatcher() = Dispatchers.setMain(testDispatcher)

    @After
    fun resetMainDispatcher() = Dispatchers.resetMain()

    @Test
    fun `the row shows the stored day, and the new one once it is saved`() = runTest(testDispatcher) {
        val settings = FakePeriodSettings(startDay = 1)
        val viewModel = MonthStartViewModel(settings, GetPeriodsUseCase(settings))
        var isClosed = false
        viewModel.day.test {
            assertThat(awaitItem()).isNull()
            assertThat(awaitItem()).isEqualTo(1)
            viewModel.choose(27, onDone = { isClosed = true })
            assertThat(awaitItem()).isEqualTo(27)
        }
        assertThat(isClosed).isTrue()
        assertThat(viewModel.hasFailed.value).isFalse()
    }

    @Test
    fun `the dialog stays open and says so when the day could not be saved`() = runTest(testDispatcher) {
        val working = FakePeriodSettings()
        val broken = object : PeriodSettings by working {
            override suspend fun setMonthStartDay(day: Int) = throw IllegalStateException("disk")
        }
        val viewModel = MonthStartViewModel(broken, GetPeriodsUseCase(broken))
        var isClosed = false
        viewModel.choose(27, onDone = { isClosed = true })
        advanceUntilIdle()
        assertThat(isClosed).isFalse()
        assertThat(viewModel.hasFailed.value).isTrue()
        assertThat(working.monthStartDay.value).isEqualTo(1)
    }
}
