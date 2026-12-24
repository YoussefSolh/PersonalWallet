package com.youssefsolh.personalwallet.presentation.ui.screen

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.presentation.planning.LabelsAndAmount
import com.youssefsolh.personalwallet.presentation.planning.dueText
import com.youssefsolh.personalwallet.presentation.times.timesLines
import com.youssefsolh.personalwallet.presentation.ui.common.AddButton
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.CategoryAvatar
import com.youssefsolh.personalwallet.presentation.ui.common.EmptyState
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.PageList
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.asButton
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.formatCount
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.common.formatSignedMoney
import com.youssefsolh.personalwallet.presentation.viewmodel.Backlog
import com.youssefsolh.personalwallet.presentation.viewmodel.RecurringListUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.RecurringListViewModel
import com.youssefsolh.personalwallet.presentation.viewmodel.RecurringRow
import com.youssefsolh.personalwallet.ui.theme.moneyColors

/** What the list of bills and recurring transactions can ask for. */
class RecurringListActions(
    val onAdd: () -> Unit = {},
    val onEdit: (ruleId: String) -> Unit = {},
    /** Opens a bill that is due, to add it after a look at its amount. */
    val onOpenBill: (ruleId: String) -> Unit = {},
    val onSkip: (RecurringRow) -> Unit = {},
    val onUndoSkip: () -> Unit = {},
    /** The two answers to everything that waits after a long time. */
    val onAddAll: () -> Unit = {},
    val onSkipAll: () -> Unit = {},
    val onMessageShown: () -> Unit = {},
    val onRetry: () -> Unit = {}
)

/** With [putOffReminders] the user came here with "Later", from a notification that could not do it itself. */
@Composable
fun RecurringListScreen(
    onNavigateBack: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (ruleId: String) -> Unit,
    onOpenBill: (ruleId: String) -> Unit,
    putOffReminders: Boolean = false,
    viewModel: RecurringListViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    LaunchedEffect(putOffReminders) {
        if (putOffReminders) viewModel.putOffReminders()
    }
    RecurringListContent(
        state = state,
        actions = RecurringListActions(
            onAdd = onAdd,
            onEdit = onEdit,
            onOpenBill = onOpenBill,
            onSkip = viewModel::skip,
            onUndoSkip = viewModel::undoSkip,
            onAddAll = viewModel::addAll,
            onSkipAll = viewModel::skipAll,
            onMessageShown = viewModel::clearMessage,
            onRetry = viewModel::refresh
        ),
        onNavigateBack = onNavigateBack
    )
}

/** The list, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecurringListContent(state: RecurringListUiState, actions: RecurringListActions, onNavigateBack: () -> Unit) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(
        message = state.message,
        snackbarHostState = snackbarHostState,
        onConsumed = actions.onMessageShown,
        actionLabel = if (state.skipped != null || state.skippedDates != null) stringResource(R.string.action_undo) else null,
        actionKey = state.skipped ?: state.skippedDates,
        onAction = actions.onUndoSkip
    )
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.bills_title)) },
                navigationIcon = { BackButton(onNavigateBack) }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = { AddButton(label = stringResource(R.string.action_add), onClick = actions.onAdd) }
    ) { padding ->
        when {
            state.isLoading -> LoadingState(Modifier.padding(padding))

            state.loadError != null -> ErrorState(
                message = state.loadError.asString(),
                modifier = Modifier.padding(padding),
                onRetry = actions.onRetry
            )

            state.rows.isEmpty() -> EmptyState(
                icon = Icons.Default.EventRepeat,
                title = stringResource(R.string.recurring_empty_title),
                message = stringResource(R.string.bills_none_message),
                modifier = Modifier.padding(padding).verticalScroll(rememberScrollState())
            )

            else -> PageList(
                modifier = Modifier.padding(padding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                state.backlog?.let { backlog -> item(key = "backlog") { BacklogCard(backlog, !state.isAnswering, actions) } }
                section(R.string.bills_due, state.due) { row -> DueRow(row, actions) }
                section(R.string.bills_next, state.next) { row -> RuleRow(row, onClick = { actions.onEdit(row.rule.id) }) }
                section(R.string.bills_paused, state.paused) { row -> RuleRow(row, onClick = { actions.onEdit(row.rule.id) }) }
            }
        }
    }
}

private fun LazyListScope.section(
    @StringRes title: Int,
    rows: List<RecurringRow>,
    rowContent: @Composable (RecurringRow) -> Unit
) {
    if (rows.isEmpty()) return
    item(key = title) { SectionHeading(stringResource(title), modifier = Modifier.padding(top = 8.dp)) }
    items(rows, key = { it.rule.id }) { row -> rowContent(row) }
}

@StringRes
fun RecurrenceFrequency.labelRes(): Int = when (this) {
    RecurrenceFrequency.DAILY -> R.string.frequency_daily
    RecurrenceFrequency.WEEKLY -> R.string.frequency_weekly
    RecurrenceFrequency.EVERY_TWO_WEEKS -> R.string.frequency_two_weeks
    RecurrenceFrequency.MONTHLY -> R.string.frequency_monthly
    RecurrenceFrequency.YEARLY -> R.string.frequency_yearly
}

/** Asks about everything at once that has come due since the app last did its daily work. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BacklogCard(backlog: Backlog, isEnabled: Boolean, actions: RecurringListActions) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = pluralStringResource(R.plurals.backlog_title, backlog.dates, formatCount(backlog.dates)),
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = stringResource(R.string.backlog_message, formatDate(backlog.lastWork), formatDate(backlog.today)),
                style = MaterialTheme.typography.bodyMedium
            )
            FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                TextButton(onClick = actions.onSkipAll, enabled = isEnabled) { Text(stringResource(R.string.backlog_skip_all)) }
                FilledTonalButton(onClick = actions.onAddAll, enabled = isEnabled) { Text(stringResource(R.string.backlog_add_all)) }
            }
        }
    }
}

/** A bill whose day has come, with the two things that can be done about it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DueRow(row: RecurringRow, actions: RecurringListActions) {
    val name = row.name.asString()
    val addLabel = stringResource(R.string.cd_bill_add, name)
    val skipLabel = stringResource(R.string.cd_bill_skip, name)
    Card(onClick = { actions.onOpenBill(row.rule.id) }, modifier = Modifier.fillMaxWidth().asButton()) {
        RowContent(row, name) {
            Text(
                text = dueText(row.rule.nextDate, row.daysLeft).asString(),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            if (row.lacksMoney) QuietText(stringResource(R.string.bill_lacks_money))
            if (row.openDates > 1) {
                QuietText(pluralStringResource(R.plurals.bill_more_dates, row.openDates - 1, row.openDates - 1))
            }
        }
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
        ) {
            TextButton(onClick = { actions.onSkip(row) }, modifier = Modifier.semantics { contentDescription = skipLabel }) {
                Text(stringResource(R.string.bill_skip))
            }
            FilledTonalButton(
                onClick = { actions.onOpenBill(row.rule.id) },
                modifier = Modifier.semantics { contentDescription = addLabel }
            ) {
                Text(stringResource(R.string.bill_add))
            }
        }
    }
}

@Composable
private fun RuleRow(row: RecurringRow, onClick: () -> Unit) {
    val rule = row.rule
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth().asButton()) {
        RowContent(row, row.name.asString()) {
            val frequency = stringResource(rule.frequency.labelRes())
            QuietText(if (rule.asksFirst) "$frequency · ${stringResource(R.string.bill_asks_first)}" else frequency)
            QuietText(
                when {
                    rule.hasEnded -> stringResource(R.string.bill_ended, formatDate(rule.endDate ?: rule.nextDate))
                    rule.isPaused -> stringResource(R.string.recurring_paused)
                    else -> stringResource(R.string.recurring_next, formatDate(rule.nextDate))
                }
            )
            if (rule.endDate != null && !rule.hasEnded) {
                QuietText(stringResource(R.string.bill_until, formatDate(rule.endDate)))
            }
        }
    }
}

@Composable
private fun RowContent(row: RecurringRow, name: String, details: @Composable () -> Unit) {
    Row(
        modifier = Modifier.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CategoryAvatar(icon = row.category?.icon ?: "💰", colorHex = row.category?.color, size = 40.dp)
        LabelsAndAmount(
            amount = {
                Text(
                    text = ruleAmount(row),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = when (row.rule.type) {
                        TransactionType.INCOME -> MaterialTheme.moneyColors.income
                        TransactionType.EXPENSE -> MaterialTheme.moneyColors.expense
                        TransactionType.TRANSFER -> MaterialTheme.moneyColors.transfer
                    }
                )
            }
        ) {
            Text(text = name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            details()
            timesLines(row.rule, row.ownWallet?.unit).forEach { QuietText(it) }
        }
    }
}

/** With a sign for money that comes in or goes out. A transfer only moves it. */
@Composable
fun ruleAmount(row: RecurringRow): String {
    val rule = row.rule
    val unit = row.ownWallet?.unit ?: MoneyUnit(symbol = "")
    return if (rule.type == TransactionType.TRANSFER) {
        formatMoney(rule.amount, unit)
    } else {
        formatSignedMoney(rule.amount, unit, rule.type == TransactionType.INCOME)
    }
}

@Composable
private fun QuietText(text: String) =
    Text(text = text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
