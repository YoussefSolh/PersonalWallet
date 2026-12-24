package com.youssefsolh.personalwallet.presentation.planning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.presentation.times.timesLines
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.CategoryAvatar
import com.youssefsolh.personalwallet.presentation.ui.common.DayPickerDialog
import com.youssefsolh.personalwallet.presentation.ui.common.EmptyState
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.PickerField
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.SubmitButton
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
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
    val currentOnNavigateBack by rememberUpdatedState(onNavigateBack)
    LaunchedEffect(ruleId) { viewModel.start(ruleId) }
    LaunchedEffect(state.isDone) {
        if (state.isDone) currentOnNavigateBack()
    }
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
        onNavigateBack = onNavigateBack
    )
}

/** One bill, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BillContent(state: BillUiState, actions: BillActions, onNavigateBack: () -> Unit) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    var choosingDate by rememberSaveable { mutableStateOf(false) }
    val row = state.row

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.bills_due)) },
                navigationIcon = { BackButton(onNavigateBack) },
                actions = {
                    if (row != null) {
                        IconButton(onClick = { actions.onEdit(row.rule.id) }) {
                            Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.recurring_edit))
                        }
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        when {
            state.loadError != null -> ErrorState(message = state.loadError.asString(), modifier = Modifier.padding(padding))

            state.isAnswered -> EmptyState(
                icon = Icons.Default.TaskAlt,
                title = stringResource(R.string.bill_answered_title),
                message = stringResource(R.string.bill_answered_already),
                modifier = Modifier.padding(padding)
            )

            row == null -> LoadingState(Modifier.padding(padding))

            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .consumeWindowInsets(padding)
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BillHeader(row)
                AmountField(
                    value = state.amount,
                    onValueChange = actions.onAmountChanged,
                    label = stringResource(R.string.transaction_amount_label),
                    unit = row.ownWallet?.unit,
                    error = state.amountError,
                    imeAction = ImeAction.Done
                )
                PickerField(
                    label = stringResource(R.string.transaction_date_label),
                    value = formatDate(state.date),
                    placeholder = "",
                    onClick = { choosingDate = true },
                    trailingIcon = Icons.Default.CalendarToday
                )
                SubmitButton(
                    text = stringResource(R.string.bill_add),
                    onClick = actions.onAdd,
                    busy = state.isSaving || state.isDone,
                    modifier = Modifier.padding(top = 8.dp)
                )
                OutlinedButton(
                    onClick = actions.onSkip,
                    enabled = !state.isSaving && !state.isDone,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Text(stringResource(R.string.bill_skip_once))
                }
            }
        }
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
        stringResource(R.string.debts_route, row.fromWallet?.name ?: deleted, row.toWallet?.name ?: deleted)
    } else {
        row.ownWallet?.name ?: deleted
    }
}
