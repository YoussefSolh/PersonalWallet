package com.youssefsolh.personalwallet.presentation.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DisplayMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.TransactionWithCategory
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.presentation.entry.CategoryChooser
import com.youssefsolh.personalwallet.presentation.entry.ENTRY_TYPES
import com.youssefsolh.personalwallet.ui.theme.moneyColors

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
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            CategoryChooser(
                categories = categories,
                selectedId = selectedId,
                onSelected = onSelected,
                use = use,
                onAddCategory = onAddCategory?.let { add -> { _ -> add() } },
                noneLabel = noneLabel,
                onNoneSelected = onNoneSelected
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
        dismissButton = onAddCategory?.let { add ->
            { TextButton(onClick = add) { Text(stringResource(R.string.transaction_category_add)) } }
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
    val hasRoom = LocalConfiguration.current.screenHeightDp >= CALENDAR_HEIGHT && LocalDensity.current.fontScale <= CALENDAR_TEXT
    val pickerState = rememberDatePickerState(
        initialSelectedDateMillis = PickerDates.toPickerMillis(initial),
        initialDisplayMode = if (hasRoom) DisplayMode.Picker else DisplayMode.Input
    )
    DatePickerDialog(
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
private const val CALENDAR_HEIGHT = 580
private const val CALENDAR_TEXT = 1.5f

/** The colour of an amount: neutral for a transfer, otherwise green for money in and orange for money out. */
@Composable
fun amountColor(row: TransactionWithCategory) = when {
    row.transaction.type == TransactionType.TRANSFER -> MaterialTheme.moneyColors.transfer
    row.isIncoming -> MaterialTheme.moneyColors.income
    else -> MaterialTheme.moneyColors.expense
}

/** One transaction in a list: what it was, where it belongs, and how much. [walletName] is for lists of all wallets. */
@Composable
fun TransactionRow(row: TransactionWithCategory, onClick: () -> Unit, walletName: String? = null) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CategoryAvatar(icon = row.category?.icon ?: "💰", colorHex = row.category?.color, size = 40.dp)
            Column(modifier = Modifier.weight(1f)) {
                // Two lines each: on one line a long description pushes the date out of sight
                Text(
                    text = transactionTitle(row),
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = listOfNotNull(walletName, transactionSubtitle(row)).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    // The date comes last and must not be cut off
                    maxLines = if (walletName != null) 3 else 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = row.displayAmount,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = amountColor(row)
            )
        }
    }
}
