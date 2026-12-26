package com.youssefsolh.personalwallet.presentation.home

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DateRangePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.presentation.ui.common.calendarFits
import com.youssefsolh.personalwallet.presentation.ui.window.DatePickerDialog

/** A calendar to pick the first and the last day of a period. With one day picked, the second value is null. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateRangeDialog(
    initialStart: Long?,
    initialEnd: Long?,
    onConfirm: (startPickerMillis: Long, endPickerMillis: Long?) -> Unit,
    onDismiss: () -> Unit
) {
    // The picker counts days in UTC, the app in the device's time zone
    val pickerState = rememberDateRangePickerState(
        initialSelectedStartDateMillis = initialStart?.let { PickerDates.toPickerMillis(it) },
        initialSelectedEndDateMillis = initialEnd?.let { PickerDates.toPickerMillis(it) }
    )
    DatePickerDialog(
        modifier = Modifier.calendarFits(),
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    pickerState.selectedStartDateMillis?.let { start ->
                        onConfirm(start, pickerState.selectedEndDateMillis)
                    }
                },
                enabled = pickerState.selectedStartDateMillis != null
            ) {
                Text(stringResource(R.string.action_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    ) {
        // The picker's own header leaves room for a close button, which a dialog does not have
        val dateFormatter = remember { DatePickerDefaults.dateFormatter() }
        DateRangePicker(
            state = pickerState,
            dateFormatter = dateFormatter,
            title = {
                DateRangePickerDefaults.DateRangePickerTitle(
                    displayMode = pickerState.displayMode,
                    modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp)
                )
            },
            headline = {
                DateRangePickerDefaults.DateRangePickerHeadline(
                    selectedStartDateMillis = pickerState.selectedStartDateMillis,
                    selectedEndDateMillis = pickerState.selectedEndDateMillis,
                    displayMode = pickerState.displayMode,
                    dateFormatter = dateFormatter,
                    modifier = Modifier.padding(start = 24.dp, end = 12.dp, bottom = 12.dp)
                )
            }
        )
    }
}
