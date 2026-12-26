package com.youssefsolh.personalwallet.presentation.forecast

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.circles.HasCirclesUseCase
import com.youssefsolh.personalwallet.domain.left.Household
import com.youssefsolh.personalwallet.domain.usecase.ObserveForecastUseCase
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.testutil.FakeCircles
import com.youssefsolh.personalwallet.testutil.FixedTime
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ForecastViewModelTest {

    @get:Rule
    val time = FixedTime()

    private val dispatcher = StandardTestDispatcher()
    private val home = Household(time, monthStart = 1)

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
        home.wallet("bank", "1000")
        home.earn("0.01", on = "2025-06-01")
        home.spend("300", on = "2026-02-10")
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(observe: ObserveForecastUseCase = home.observeForecast) =
        ForecastViewModel(observe, home.forecastSettings, HasCirclesUseCase(FakeCircles()), dispatcher).apply { now = { time.at("2026-03-15T10:30") } }

    @Test
    fun `everyday spending is counted until somebody turns it off`() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.uiState.test {
            assertThat(awaitItem().forecast).isNull()
            assertThat(awaitItem().forecast!!.months.last().estimated.toInt()).isEqualTo(100)
            viewModel.countEstimate(false)
            with(awaitItem().forecast!!) {
                assertThat(months.last().estimated.signum()).isEqualTo(0)
                assertThat(estimate).isNotNull()
            }
        }
    }

    @Test
    fun `when it can't be worked out it says so, and can be tried again`() = runTest(dispatcher) {
        var fails = true
        val observe: ObserveForecastUseCase = mockk {
            every { this@mockk(any()) } returns flow {
                if (fails) error("No database")
                emit(home.forecast("2026-03-15T10:30"))
            }
        }
        val viewModel = viewModel(observe)
        viewModel.uiState.test {
            skipItems(1)
            assertThat(awaitItem().loadError).isEqualTo(uiText(R.string.forecast_load_failed))
            fails = false
            viewModel.retry()
            assertThat(awaitItem().forecast).isNotNull()
        }
    }
}
