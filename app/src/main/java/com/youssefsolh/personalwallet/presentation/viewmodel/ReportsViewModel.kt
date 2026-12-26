package com.youssefsolh.personalwallet.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.PeriodTotals
import com.youssefsolh.personalwallet.domain.model.Report
import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import com.youssefsolh.personalwallet.domain.usecase.GetPeriodsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetReportComparisonUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetReportUseCase
import com.youssefsolh.personalwallet.domain.usecase.YearReview
import com.youssefsolh.personalwallet.domain.util.Background
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.Periods
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** What a report covers: the week, month or year around a day, or any range of days. */
enum class ReportPeriod(val unit: ReportGranularity?) {
    WEEK(ReportGranularity.WEEK),
    MONTH(ReportGranularity.MONTH),
    YEAR(ReportGranularity.YEAR),
    CUSTOM(null)
}

@HiltViewModel
class ReportsViewModel @Inject constructor(
    private val getReport: GetReportUseCase,
    private val getComparison: GetReportComparisonUseCase,
    private val getPeriods: GetPeriodsUseCase,
    choreSignal: ChoreSignal,
    @Background private val background: CoroutineDispatcher
) : ViewModel() {

    private val _uiState = MutableStateFlow(ReportsUiState())
    val uiState: StateFlow<ReportsUiState> = _uiState.asStateFlow()

    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    private var loadJob: Job? = null

    /** Two quick taps on an arrow are two steps: the second one waits for the first. */
    private val oneStepAtATime = Mutex()

    init {
        viewModelScope.launch { choreSignal.finished.drop(1).collect { refresh() } }
    }

    /**
     * Reads the report for the period on screen again: this month when the screen opens
     * for the first time. The screen calls it each time it comes to the front, because
     * transactions may have been added or changed since the last look, and the day on which
     * the user's month starts.
     */
    fun refresh() = step { state, periods ->
        val unit = state.period.unit
        when {
            unit == null -> ReportBuckets.Range(state.startDate, state.endDate)
            !state.hasPeriod || now() in state.startDate..state.endDate -> periods.containing(now(), unit)
            else -> periods.containing((state.startDate + state.endDate) / 2, unit)
        }
    }

    /** Shows the current week, month or year. A custom range comes with its dates, in [onCustomRangeSelected]. */
    fun onPeriodSelected(period: ReportPeriod) {
        val unit = period.unit ?: return
        step(period) { _, periods -> periods.containing(now(), unit) }
    }

    /** Shows the days picked in a date range picker; with no end date, the one day. */
    fun onCustomRangeSelected(startPickerMillis: Long, endPickerMillis: Long?) =
        step(ReportPeriod.CUSTOM) { _, _ -> PickerDates.range(startPickerMillis, endPickerMillis) }

    /** Steps back to the week, month or year before the one on screen. */
    fun onPreviousPeriod() = step { state, periods ->
        state.period.unit?.takeIf { state.hasPeriod }?.let { periods.containing(state.startDate - 1, it) }
    }

    /** Steps forward to the next week, month or year, unless it has not started yet. */
    fun onNextPeriod() = step { state, periods ->
        state.period.unit?.takeIf { state.hasPeriod && canGoForward(state.period, state.endDate) }
            ?.let { periods.containing(state.endDate + 1, it) }
    }

    /** Shows what a main category is made of, or hides it again. It stays that way in other periods. */
    fun onCategoryToggled(categoryId: String) = _uiState.update {
        val open = it.openCategories
        it.copy(openCategories = if (categoryId in open) open - categoryId else open + categoryId)
    }

    private fun canGoForward(period: ReportPeriod, endDate: Long): Boolean =
        period.unit != null && endDate < now()

    /** Goes to the range that [to] says, or nowhere when that is null. */
    private fun step(period: ReportPeriod? = null, to: (ReportsUiState, Periods) -> ReportBuckets.Range?) {
        viewModelScope.launch {
            oneStepAtATime.withLock {
                val state = _uiState.value
                val periods = getPeriods()
                to(state, periods)?.let { range -> show(period ?: state.period, range, periods.firstDayOfWeek) }
            }
        }
    }

    private fun show(period: ReportPeriod, range: ReportBuckets.Range, firstDayOfWeek: Int) {
        _uiState.update {
            it.copy(
                period = period,
                startDate = range.start,
                endDate = range.end,
                hasPeriod = true,
                canGoForward = canGoForward(period, range.end),
                // The report on screen stays until the new one is there, so the screen does not blink
                isLoading = it.report == null,
                error = null
            )
        }
        load(period, range, firstDayOfWeek)
    }

    private fun load(period: ReportPeriod, range: ReportBuckets.Range, firstDayOfWeek: Int) {
        // Only the latest request may fill the screen
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            withContext(background) { getReport(range.start, range.end, firstDayOfWeek = firstDayOfWeek) }.fold(
                onSuccess = { report ->
                    // Nice to have: without it the report is still complete
                    val previous = withContext(background) { getComparison(range.start, range.end, period.unit, now()) }.getOrNull()
                    _uiState.update {
                        val next = it.copy(report = report, previous = previous, isLoading = false, error = null)
                        next.copy(yearToReview = next.yearToReview(now()))
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            report = null,
                            isLoading = false,
                            error = error.toUiText(R.string.reports_load_failed)
                        )
                    }
                }
            )
        }
    }
}

data class ReportsUiState(
    val period: ReportPeriod = ReportPeriod.MONTH,
    /** First and last millisecond of the period on screen; meaningful once [hasPeriod]. */
    val startDate: Long = 0L,
    val endDate: Long = 0L,
    val hasPeriod: Boolean = false,
    /** Whether a later week, month or year has already started. */
    val canGoForward: Boolean = false,
    val report: Report? = null,
    /** The totals of the period before, when there was anything in it. */
    val previous: PeriodTotals? = null,
    /** The first moment of a year that can be looked back at from here. */
    val yearToReview: Long? = null,
    /** The ids of the main categories that show their subcategories. */
    val openCategories: Set<String> = emptySet(),
    val isLoading: Boolean = true,
    val error: UiText? = null
) {
    /**
     * The first moment of a year to look back at: the one on screen, once it is over or in its December. In December also
     * from any other period, and in January the last one. Null when there is nothing to look back at.
     */
    fun yearToReview(now: Long): Long? {
        val shown = report?.takeIf { it.transactionCount > 0 } ?: return null
        if (period == ReportPeriod.YEAR) return startDate.takeIf { YearReview.isReady(it, now) }
        val thisYear = ReportBuckets.unitContaining(now, ReportGranularity.YEAR).start
        if (now !in shown.startDate..shown.endDate) return null
        return when {
            YearReview.isReady(thisYear, now) -> thisYear
            // Something was noted in December as well
            period == ReportPeriod.MONTH && previous != null && LocalDays.number(now) - LocalDays.number(thisYear) < DAYS_OF_JANUARY ->
                ReportBuckets.unitContaining(thisYear - 1, ReportGranularity.YEAR).start
            else -> null
        }
    }

    /** Stepping from period to period is for weeks, months and years, not for a custom range. */
    val canStep: Boolean get() = period.unit != null

    private companion object {
        const val DAYS_OF_JANUARY = 31
    }
}
