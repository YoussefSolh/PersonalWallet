package com.youssefsolh.personalwallet.presentation.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DisplayMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.presentation.entry.CategoryChooser
import com.youssefsolh.personalwallet.presentation.entry.CategoryPage
import com.youssefsolh.personalwallet.presentation.entry.ENTRY_TYPES
import com.youssefsolh.personalwallet.presentation.ui.window.AlertDialog
import com.youssefsolh.personalwallet.presentation.ui.window.DatePickerDialog
import com.youssefsolh.personalwallet.presentation.ui.window.Dialog
import com.youssefsolh.personalwallet.ui.theme.moneyColors

/** The colour of an amount with a sign, the same wherever it is shown. */
@Composable
@ReadOnlyComposable
fun amountColor(type: TransactionType): Color = when (type) {
    TransactionType.INCOME -> MaterialTheme.moneyColors.income
    TransactionType.EXPENSE -> MaterialTheme.moneyColors.expense
    TransactionType.TRANSFER -> MaterialTheme.moneyColors.transfer
}

/** Expense, income or transfer. The choices go on in a second line when they do not fit into one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TypeSelector(selected: TransactionType, onSelected: (TransactionType) -> Unit) {
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ENTRY_TYPES.forEach { type ->
            ChoiceChip(
                selected = selected == type,
                onClick = { onSelected(type) },
                label = stringResource(type.labelRes())
            )
        }
    }
}

/**
 * Chooses one of the categories in a dialog, or goes on to make a new one when [onAddCategory] is
 * given. With [use], how much each category is used by its id, the most used ones come first.
 * With a [noneLabel], no category at all is a choice too.
 *
 * Where there is little height it takes the whole window, so that something of the list is to be seen.
 */
@Composable
fun CategoryDialog(
    categories: List<Category>,
    selectedId: String?,
    onSelected: (Category) -> Unit,
    onDismiss: () -> Unit,
    onAddCategory: (() -> Unit)? = null,
    use: Map<String, Double> = emptyMap(),
    title: String = stringResource(R.string.transaction_category_dialog_title),
    noneLabel: String? = null,
    onNoneSelected: () -> Unit = {}
) {
    val add: ((name: String) -> Unit)? = onAddCategory?.let { { _ -> it() } }
    if (isWindowLow()) {
        Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            CategoryPage(categories, selectedId, use, onSelected, add, onClose = onDismiss, title, noneLabel, onNoneSelected)
        }
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            CategoryChooser(
                categories = categories,
                selectedId = selectedId,
                onSelected = onSelected,
                use = use,
                onAddCategory = add,
                noneLabel = noneLabel,
                onNoneSelected = onNoneSelected
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
        dismissButton = onAddCategory?.let {
            { TextButton(onClick = it) { Text(stringResource(R.string.transaction_category_add)) } }
        }
    )
}

/**
 * Chooses a day. Works in UTC days inside; PickerDates converts to and from the device's time zone.
 *
 * Where a calendar does not fit, on a phone held sideways or with large text, the day is typed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayPickerDialog(initial: Long, onPicked: (pickerMillis: Long) -> Unit, onDismiss: () -> Unit) {
    val hasRoom = LocalWindowInfo.current.containerDpSize.height >= CALENDAR_HEIGHT && LocalDensity.current.fontScale <= CALENDAR_TEXT
    val pickerState = rememberDatePickerState(
        initialSelectedDateMillis = PickerDates.toPickerMillis(initial),
        initialDisplayMode = if (hasRoom) DisplayMode.Picker else DisplayMode.Input
    )
    DatePickerDialog(
        modifier = Modifier.calendarFits(),
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    pickerState.selectedDateMillis?.let(onPicked)
                    onDismiss()
                }
            ) { Text(stringResource(R.string.action_ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    ) {
        DatePicker(state = pickerState)
    }
}

/** What the calendar with its title and buttons needs, in dp, and the largest text its days have room for. */
private val CALENDAR_HEIGHT = 580.dp
private const val CALENDAR_TEXT = 1.5f
