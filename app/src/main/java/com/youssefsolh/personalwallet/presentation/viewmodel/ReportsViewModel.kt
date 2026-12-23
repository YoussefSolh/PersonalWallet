package com.youssefsolh.personalwallet.presentation.viewmodel

import kotlinx.coroutines.flow.drop
import com.youssefsolh.personalwallet.domain.usecase.GetReportComparisonUseCase
import com.youssefsolh.personalwallet.domain.model.PeriodTotals
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Report
import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import com.youssefsolh.personalwallet.domain.usecase.GetReportUseCase
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What a report covers: the calendar week, month or year around a day, or any range of days. */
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
    choreSignal: ChoreSignal
) : ViewModel() {

    private val _uiState = MutableStateFlow(ReportsUiState())
    val uiState: StateFlow<ReportsUiState> = _uiState.asStateFlow()

    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    private var loadJob: Job? = null

    init {
        viewModelScope.launch { choreSignal.finished.drop(1).collect { refresh() } }
    }

    /**
     * Reads the report for the period on screen again: this month when the screen opens
     * for the first time. The screen calls it each time it comes to the front, because
     * transactions may have been added or changed since the last look.
     */
    fun refresh() {
        val state = _uiState.value
        if (state.hasPeriod) {
            _uiState.update { it.copy(canGoForward = canGoForward(it.period, it.endDate)) }
            load()
        } else {
            onPeriodSelected(state.period)
        }
    }

    /** Shows the current week, month or year. A custom range comes with its dates, in [onCustomRangeSelected]. */
    fun onPeriodSelected(period: ReportPeriod) {
        val unit = period.unit ?: return
        show(period, ReportBuckets.unitContaining(now(), unit))
    }

    /** Shows the days picked in a date range picker; with no end date, the one day. */
    fun onCustomRangeSelected(startPickerMillis: Long, endPickerMillis: Long?) {
        val first = minOf(startPickerMillis, endPickerMillis ?: startPickerMillis)
        val last = maxOf(startPickerMillis, endPickerMillis ?: startPickerMillis)
        show(ReportPeriod.CUSTOM, ReportBuckets.Range(PickerDates.startOfDay(first), PickerDates.endOfDay(last)))
    }

    /** Steps back to the week, month or year before the one on screen. */
    fun onPreviousPeriod() {
        val state = _uiState.value
        val unit = state.period.unit ?: return
        if (!state.hasPeriod) return
        show(state.period, ReportBuckets.unitContaining(state.startDate - 1, unit))
    }

    /** Steps forward to the next week, month or year, unless it has not started yet. */
    fun onNextPeriod() {
        val state = _uiState.value
        val unit = state.period.unit ?: return
        if (!state.hasPeriod || !canGoForward(state.period, state.endDate)) return
        show(state.period, ReportBuckets.unitContaining(state.endDate + 1, unit))
    }

    private fun canGoForward(period: ReportPeriod, endDate: Long): Boolean =
        period.unit != null && endDate < now()

    private fun show(period: ReportPeriod, range: ReportBuckets.Range) {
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
        load()
    }

    private fun load() {
        // Only the latest request may fill the screen
        loadJob?.cancel()
        val state = _uiState.value
        loadJob = viewModelScope.launch {
            getReport(state.startDate, state.endDate).fold(
                onSuccess = { report ->
                    // Nice to have: without it the report is still complete
                    val previous = getComparison(state.startDate, state.endDate, state.period.unit, now()).getOrNull()
                    _uiState.update { it.copy(report = report, previous = previous, isLoading = false, error = null) }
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
    val isLoading: Boolean = true,
    val error: UiText? = null
) {
    /** Stepping from period to period is for weeks, months and years, not for a custom range. */
    val canStep: Boolean get() = period.unit != null
}
