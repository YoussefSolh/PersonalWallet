package com.youssefsolh.personalwallet.presentation.planning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.presentation.accounts.walletAndCard
import com.youssefsolh.personalwallet.presentation.times.timesLines
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.DayPickerDialog
import com.youssefsolh.personalwallet.presentation.ui.common.EmptyState
import com.youssefsolh.personalwallet.presentation.ui.common.FormButton
import com.youssefsolh.personalwallet.presentation.ui.common.FormPage
import com.youssefsolh.personalwallet.presentation.ui.common.GoOnWhenSaved
import com.youssefsolh.personalwallet.presentation.ui.common.PickerField
import com.youssefsolh.personalwallet.presentation.ui.common.QuietButton
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.askBeforeLeaving
import com.youssefsolh.personalwallet.presentation.ui.common.displayName
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.icons.CategoryAvatar
import com.youssefsolh.personalwallet.presentation.ui.screen.labelRes
import com.youssefsolh.personalwallet.presentation.viewmodel.RecurringRow

/** What the screen for a bill can ask for. */
class BillActions(
    val onAmountChanged: (String) -> Unit = {},
    val onDatePicked: (pickerMillis: Long) -> Unit = {},
    val onAdd: () -> Unit = {},
    val onSkip: () -> Unit = {},
    val onEdit: (ruleId: String) -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

@Composable
fun BillScreen(
    ruleId: String,
    onNavigateBack: () -> Unit,
    onEdit: (ruleId: String) -> Unit,
    viewModel: BillViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val hasChanges by viewModel.hasChanges.collectAsStateWithLifecycle(initialValue = false)
    LaunchedEffect(ruleId) { viewModel.start(ruleId) }
    GoOnWhenSaved(state.isDone, onNavigateBack)
    BillContent(
        state = state,
        actions = BillActions(
            onAmountChanged = viewModel::onAmountChanged,
            onDatePicked = viewModel::onDatePicked,
            onAdd = viewModel::add,
            onSkip = viewModel::skip,
            onEdit = onEdit,
            onMessageShown = viewModel::clearMessage
        ),
        onNavigateBack = askBeforeLeaving(hasChanges, onNavigateBack)
    )
}

/** One bill, drawn from state alone so it can be previewed and screenshot-tested. */
@Composable
fun BillContent(state: BillUiState, actions: BillActions, onNavigateBack: () -> Unit) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    var choosingDate by rememberSaveable { mutableStateOf(false) }
    val row = state.row

    FormPage(
        title = stringResource(R.string.bills_due),
        onNavigateBack = onNavigateBack,
        button = FormButton(
            text = stringResource(R.string.bill_add),
            shortText = stringResource(R.string.bill_add),
            onClick = actions.onAdd,
            isBusy = state.isSaving || state.isDone
        ),
        messages = snackbarHostState,
        isLoading = row == null && !state.isAnswered,
        loadError = state.loadError,
        insteadOfForm = if (state.isAnswered) {
            { modifier ->
                EmptyState(
                    icon = R.drawable.symbol_task_alt,
                    title = stringResource(R.string.bill_answered_title),
                    message = stringResource(R.string.bill_answered_already),
                    modifier = modifier
                )
            }
        } else {
            null
        },
        actions = {
            if (row != null) {
                IconButton(onClick = { actions.onEdit(row.rule.id) }) {
                    Icon(painterResource(R.drawable.symbol_edit), contentDescription = stringResource(R.string.recurring_edit))
                }
            }
        },
        belowButton = {
            QuietButton(
                onClick = actions.onSkip,
                enabled = !state.isSaving && !state.isDone,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Text(stringResource(R.string.bill_skip_once))
            }
        }
    ) {
        if (row != null) BillHeader(row)
        AmountField(
            value = state.amount,
            onValueChange = actions.onAmountChanged,
            label = stringResource(R.string.transaction_amount_label),
            unit = row?.ownWallet?.unit,
            error = state.amountError,
            imeAction = ImeAction.Done
        )
        if (row?.rule?.isSubscription == true) {
            Text(
                text = stringResource(R.string.subs_bill_price),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        PickerField(
            label = stringResource(R.string.transaction_date_label),
            value = formatDate(state.date),
            placeholder = "",
            onClick = { choosingDate = true },
            trailingIcon = R.drawable.symbol_calendar_today
        )
    }

    if (choosingDate) {
        DayPickerDialog(initial = state.date, onPicked = actions.onDatePicked, onDismiss = { choosingDate = false })
    }
}

@Composable
private fun BillHeader(row: RecurringRow) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier.padding(bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        CategoryAvatar(icon = row.category?.icon ?: "💰", colorHex = row.category?.color)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = row.name.asString(), style = MaterialTheme.typography.titleLarge)
            Text(
                text = dueText(row.rule.nextDate, row.daysLeft).asString(),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium
            )
            if (row.lacksMoney) Text(text = stringResource(R.string.bill_lacks_money), style = MaterialTheme.typography.bodyMedium, color = quiet)
            if (row.openDates > 1) {
                Text(
                    text = pluralStringResource(R.plurals.bill_more_dates, row.openDates - 1, row.openDates - 1),
                    style = MaterialTheme.typography.bodyMedium,
                    color = quiet
                )
            }
            Text(
                text = listOf(stringResource(row.rule.frequency.labelRes()), walletsText(row)).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = quiet
            )
            timesLines(row.rule, row.ownWallet?.unit).forEach { Text(text = it, style = MaterialTheme.typography.bodyMedium, color = quiet) }
        }
    }
}

@Composable
private fun walletsText(row: RecurringRow): String {
    val deleted = stringResource(R.string.wallet_deleted_name)
    return if (row.rule.type == TransactionType.TRANSFER) {
        stringResource(R.string.debts_route, walletAndCard(row.fromWallet?.displayName() ?: deleted, row.debitCard?.name), row.toWallet?.displayName() ?: deleted)
    } else {
        walletAndCard(row.ownWallet?.displayName() ?: deleted, row.debitCard?.name)
    }
}
