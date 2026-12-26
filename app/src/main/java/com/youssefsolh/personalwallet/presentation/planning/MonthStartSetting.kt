package com.youssefsolh.personalwallet.presentation.planning

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.repository.PeriodSettings
import com.youssefsolh.personalwallet.domain.usecase.GetPeriodsUseCase
import com.youssefsolh.personalwallet.domain.util.Periods
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.ui.common.InlineError
import com.youssefsolh.personalwallet.presentation.ui.common.formatCount
import com.youssefsolh.personalwallet.presentation.ui.common.formatPeriod
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.ui.screen.SettingsRow
import com.youssefsolh.personalwallet.presentation.ui.window.AlertDialog
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MonthStartViewModel @Inject constructor(
    private val settings: PeriodSettings,
    getPeriods: GetPeriodsUseCase
) : ViewModel() {

    /** Null until it has been read. */
    val day: StateFlow<Int?> = getPeriods.observe().map { it.monthStartDay }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MS), null)

    private val _hasFailed = MutableStateFlow(false)
    val hasFailed: StateFlow<Boolean> = _hasFailed.asStateFlow()

    fun choose(day: Int, onDone: () -> Unit) {
        viewModelScope.launch {
            val saved = resultOf { settings.setMonthStartDay(day) }
                .onFailure { Log.w("MonthStart", "Saving the first day of the month failed", it) }
            _hasFailed.value = saved.isFailure
            if (saved.isSuccess) onDone()
        }
    }

    private companion object {
        const val STOP_AFTER_MS = 5_000L
    }
}

/** The row in Settings for the day on which the user's month starts, with its dialog. */
@Composable
fun MonthStartSetting(viewModel: MonthStartViewModel = hiltViewModel()) {
    val day by viewModel.day.collectAsStateWithLifecycle()
    val hasFailed by viewModel.hasFailed.collectAsStateWithLifecycle()
    var choosing by rememberSaveable { mutableStateOf(false) }

    SettingsRow(
        title = stringResource(R.string.month_start_title),
        subtitle = day?.let { stringResource(R.string.month_start_day, it) }.orEmpty(),
        onClick = { choosing = true }
    )
    day?.takeIf { choosing }?.let { stored ->
        MonthStartDialog(
            stored = stored,
            monthWith = { Periods(it).month(System.currentTimeMillis()) },
            hasFailed = hasFailed,
            onChosen = { chosen -> viewModel.choose(chosen, onDone = { choosing = false }) },
            onDismiss = { choosing = false }
        )
    }
}

/** Chooses a day from 1 to 31. [monthWith] is this month if it started on a day. */
@Composable
fun MonthStartDialog(
    stored: Int,
    monthWith: (day: Int) -> ReportBuckets.Range,
    onChosen: (Int) -> Unit,
    onDismiss: () -> Unit,
    hasFailed: Boolean = false
) {
    var chosen by rememberSaveable { mutableIntStateOf(stored) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.month_start_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(stringResource(R.string.month_start_message))
                DaysOfMonth(chosen, onChosen = { chosen = it })
                val month = monthWith(chosen)
                Text(
                    text = stringResource(R.string.month_start_now, formatPeriod(LocalContext.current, month.start, month.end)),
                    // It changes with the day that is chosen above
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (chosen > SHORTEST_MONTH) Text(stringResource(R.string.month_start_short_months))
                if (hasFailed) InlineError(uiText(R.string.month_start_failed))
            }
        },
        confirmButton = { TextButton(onClick = { onChosen(chosen) }) { Text(stringResource(R.string.action_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

internal const val SHORTEST_MONTH = 28

/** The days from 1 to 31, laid out like a page of a calendar. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DaysOfMonth(chosen: Int, onChosen: (Int) -> Unit) {
    FlowRow(
        modifier = Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.Center
    ) {
        Periods.MONTH_START_DAYS.forEach { day ->
            DayCell(day, isChosen = day == chosen, onClick = { onChosen(day) })
        }
    }
}

@Composable
private fun DayCell(day: Int, isChosen: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .clip(CircleShape)
            .background(if (isChosen) MaterialTheme.colorScheme.primary else Color.Transparent)
            .selectable(selected = isChosen, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = formatCount(day),
            style = MaterialTheme.typography.bodyLarge,
            color = if (isChosen) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
        )
    }
}
