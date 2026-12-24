package com.youssefsolh.personalwallet.presentation.viewmodel

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.Report
import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import com.youssefsolh.personalwallet.domain.usecase.GetReportComparisonUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetReportUseCase
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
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
import java.math.BigDecimal
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
class ReportsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val getReport: GetReportUseCase = mockk()
    private val getComparison: GetReportComparisonUseCase = mockk()
    private lateinit var viewModel: ReportsViewModel

    private val previousTimeZone = TimeZone.getDefault()
    private val previousLocale = Locale.getDefault()

    /** Sunday 15 March 2026, 10:30 UTC. In the US the week starts on Sunday. */
    private val now = at(2026, Calendar.MARCH, 15, 10, 30)

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        // Weeks, months and days are the device's: fix them so the dates below hold everywhere
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        Locale.setDefault(Locale.US)
        coEvery { getComparison(any(), any(), any(), any()) } returns Result.success(null)
        coEvery { getReport(any(), any(), any(), any()) } answers {
            Result.success(report(start = firstArg(), end = secondArg()))
        }
        viewModel = ReportsViewModel(getReport, getComparison, ChoreSignal())
        viewModel.now = { now }
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        TimeZone.setDefault(previousTimeZone)
        Locale.setDefault(previousLocale)
    }

    private fun at(year: Int, month: Int, day: Int, hour: Int = 0, minute: Int = 0): Long =
        Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(year, month, day, hour, minute, 0)
        }.timeInMillis

    private fun endOfDay(year: Int, month: Int, day: Int) = at(year, month, day + 1) - 1

    private fun report(start: Long, end: Long, income: String = "0") = Report(
        startDate = start,
        endDate = end,
        currencyCode = "USD",
        unit = MoneyUnit("$"),
        totalIncome = BigDecimal(income),
        totalExpense = BigDecimal.ZERO,
        categories = emptyList(),
        buckets = emptyList(),
        granularity = ReportGranularity.WEEK
    )

    private val state get() = viewModel.uiState.value

    @Test
    fun `nothing is read until the screen asks`() = runTest(testDispatcher) {
        advanceUntilIdle()

        assertThat(state.isLoading).isTrue()
        assertThat(state.hasPeriod).isFalse()
        coVerify(exactly = 0) { getReport(any(), any(), any(), any()) }
    }

    @Test
    fun `the first look is at this month`() = runTest(testDispatcher) {
        viewModel.refresh()
        advanceUntilIdle()

        assertThat(state.period).isEqualTo(ReportPeriod.MONTH)
        assertThat(state.startDate).isEqualTo(at(2026, Calendar.MARCH, 1))
        assertThat(state.endDate).isEqualTo(endOfDay(2026, Calendar.MARCH, 31))
        assertThat(state.isLoading).isFalse()
        assertThat(state.report?.startDate).isEqualTo(state.startDate)
        assertThat(state.canGoForward).isFalse()
        assertThat(state.canStep).isTrue()
    }

    @Test
    fun `coming back to the screen reads the same period again`() = runTest(testDispatcher) {
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.onPreviousPeriod()
        advanceUntilIdle()
        coEvery { getReport(any(), any(), any(), any()) } answers {
            Result.success(report(start = firstArg(), end = secondArg(), income = "25"))
        }

        viewModel.refresh()
        // What is on screen stays there while the new numbers are read
        assertThat(state.isLoading).isFalse()
        assertThat(state.report?.totalIncome).isEqualTo(BigDecimal("0"))
        advanceUntilIdle()

        assertThat(state.startDate).isEqualTo(at(2026, Calendar.FEBRUARY, 1))
        assertThat(state.report?.totalIncome).isEqualTo(BigDecimal("25"))
    }

    @Test
    fun `week and year are the ones around today`() = runTest(testDispatcher) {
        viewModel.onPeriodSelected(ReportPeriod.WEEK)
        advanceUntilIdle()
        assertThat(state.period).isEqualTo(ReportPeriod.WEEK)
        assertThat(state.startDate).isEqualTo(at(2026, Calendar.MARCH, 15))
        assertThat(state.endDate).isEqualTo(endOfDay(2026, Calendar.MARCH, 21))

        viewModel.onPeriodSelected(ReportPeriod.YEAR)
        advanceUntilIdle()
        assertThat(state.period).isEqualTo(ReportPeriod.YEAR)
        assertThat(state.startDate).isEqualTo(at(2026, Calendar.JANUARY, 1))
        assertThat(state.endDate).isEqualTo(endOfDay(2026, Calendar.DECEMBER, 31))
        assertThat(state.report?.endDate).isEqualTo(state.endDate)
    }

    @Test
    fun `stepping back and forward moves a whole month at a time`() = runTest(testDispatcher) {
        viewModel.refresh()
        advanceUntilIdle()

        viewModel.onPreviousPeriod()
        advanceUntilIdle()
        assertThat(state.startDate).isEqualTo(at(2026, Calendar.FEBRUARY, 1))
        assertThat(state.endDate).isEqualTo(endOfDay(2026, Calendar.FEBRUARY, 28))
        assertThat(state.canGoForward).isTrue()

        viewModel.onPreviousPeriod()
        advanceUntilIdle()
        assertThat(state.startDate).isEqualTo(at(2026, Calendar.JANUARY, 1))

        viewModel.onNextPeriod()
        viewModel.onNextPeriod()
        advanceUntilIdle()
        assertThat(state.startDate).isEqualTo(at(2026, Calendar.MARCH, 1))
        assertThat(state.canGoForward).isFalse()
        assertThat(state.report?.startDate).isEqualTo(at(2026, Calendar.MARCH, 1))
    }

    @Test
    fun `there is no stepping into a period that has not started`() = runTest(testDispatcher) {
        viewModel.refresh()
        advanceUntilIdle()

        viewModel.onNextPeriod()
        advanceUntilIdle()

        assertThat(state.startDate).isEqualTo(at(2026, Calendar.MARCH, 1))
        coVerify(exactly = 1) { getReport(any(), any(), any(), any()) }
    }

    @Test
    fun `a custom range runs from the start of its first day to the end of its last`() = runTest(testDispatcher) {
        // A date picker gives each day as midnight UTC
        viewModel.onCustomRangeSelected(at(2026, Calendar.FEBRUARY, 10), at(2026, Calendar.MARCH, 5))
        advanceUntilIdle()

        assertThat(state.period).isEqualTo(ReportPeriod.CUSTOM)
        assertThat(state.startDate).isEqualTo(at(2026, Calendar.FEBRUARY, 10))
        assertThat(state.endDate).isEqualTo(endOfDay(2026, Calendar.MARCH, 5))
        assertThat(state.canStep).isFalse()
        assertThat(state.canGoForward).isFalse()
        coVerify { getReport(at(2026, Calendar.FEBRUARY, 10), endOfDay(2026, Calendar.MARCH, 5), any(), any()) }
    }

    @Test
    fun `a custom range with one day picked, or picked backwards, still makes sense`() = runTest(testDispatcher) {
        viewModel.onCustomRangeSelected(at(2026, Calendar.MARCH, 5), null)
        advanceUntilIdle()
        assertThat(state.startDate).isEqualTo(at(2026, Calendar.MARCH, 5))
        assertThat(state.endDate).isEqualTo(endOfDay(2026, Calendar.MARCH, 5))

        viewModel.onCustomRangeSelected(at(2026, Calendar.MARCH, 5), at(2026, Calendar.MARCH, 1))
        advanceUntilIdle()
        assertThat(state.startDate).isEqualTo(at(2026, Calendar.MARCH, 1))
        assertThat(state.endDate).isEqualTo(endOfDay(2026, Calendar.MARCH, 5))
    }

    @Test
    fun `a custom range does not step, and choosing custom without dates changes nothing`() = runTest(testDispatcher) {
        viewModel.onCustomRangeSelected(at(2026, Calendar.FEBRUARY, 10), at(2026, Calendar.FEBRUARY, 12))
        advanceUntilIdle()

        viewModel.onPreviousPeriod()
        viewModel.onNextPeriod()
        viewModel.onPeriodSelected(ReportPeriod.CUSTOM)
        advanceUntilIdle()

        assertThat(state.startDate).isEqualTo(at(2026, Calendar.FEBRUARY, 10))
        coVerify(exactly = 1) { getReport(any(), any(), any(), any()) }
    }

    @Test
    fun `a failed read shows a message instead of an old report, and trying again recovers`() = runTest(testDispatcher) {
        viewModel.refresh()
        advanceUntilIdle()
        coEvery { getReport(any(), any(), any(), any()) } returns Result.failure(IllegalStateException("db"))

        viewModel.onPeriodSelected(ReportPeriod.YEAR)
        advanceUntilIdle()

        assertThat(state.report).isNull()
        assertThat(state.isLoading).isFalse()
        assertThat(state.error).isEqualTo(UiText.Resource(R.string.reports_load_failed))

        coEvery { getReport(any(), any(), any(), any()) } answers {
            Result.success(report(start = firstArg(), end = secondArg()))
        }
        viewModel.refresh()
        advanceUntilIdle()

        assertThat(state.error).isNull()
        assertThat(state.period).isEqualTo(ReportPeriod.YEAR)
        assertThat(state.report?.startDate).isEqualTo(at(2026, Calendar.JANUARY, 1))
    }

    @Test
    fun `only the last period asked for fills the screen`() = runTest(testDispatcher) {
        val slowMonth = CompletableDeferred<Result<Report>>()
        coEvery { getReport(at(2026, Calendar.MARCH, 1), any(), any(), any()) } coAnswers { slowMonth.await() }

        viewModel.refresh()
        advanceUntilIdle()
        viewModel.onPeriodSelected(ReportPeriod.YEAR)
        advanceUntilIdle()
        // The month's numbers arrive after the year was asked for: they must not replace it
        slowMonth.complete(Result.success(report(at(2026, Calendar.MARCH, 1), endOfDay(2026, Calendar.MARCH, 31), income = "999")))
        advanceUntilIdle()

        assertThat(state.period).isEqualTo(ReportPeriod.YEAR)
        assertThat(state.report?.startDate).isEqualTo(at(2026, Calendar.JANUARY, 1))
        assertThat(state.report?.totalIncome).isEqualTo(BigDecimal("0"))
    }

    @Test
    fun `a period that ends today can be stepped past once the day is over`() = runTest(testDispatcher) {
        var clock = at(2026, Calendar.MARCH, 31, 23, 0)
        viewModel.now = { clock }
        viewModel.refresh()
        advanceUntilIdle()
        assertThat(state.canGoForward).isFalse()

        clock = at(2026, Calendar.APRIL, 1, 8, 0)
        viewModel.refresh()
        advanceUntilIdle()

        assertThat(state.canGoForward).isTrue()
        assertThat(state.startDate).isEqualTo(at(2026, Calendar.MARCH, 1))
    }

    @Test
    fun `the report stays when it can not be compared`() = runTest {
        coEvery { getComparison(any(), any(), any(), any()) } returns Result.failure(IllegalStateException())
        viewModel.refresh()
        testDispatcher.scheduler.advanceUntilIdle()

        assertThat(viewModel.uiState.value.report).isNotNull()
        assertThat(viewModel.uiState.value.previous).isNull()
        assertThat(viewModel.uiState.value.error).isNull()
    }
}
