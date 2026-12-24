package com.youssefsolh.personalwallet.presentation.ui.screen

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.presentation.ui.common.AddButton
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.CategoryAvatar
import com.youssefsolh.personalwallet.presentation.ui.common.EmptyState
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.categoryDisplayName
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.viewmodel.RecurringListUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.RecurringListViewModel
import com.youssefsolh.personalwallet.presentation.viewmodel.RecurringRow
import com.youssefsolh.personalwallet.ui.theme.moneyColors

@Composable
fun RecurringListScreen(
    onNavigateBack: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (ruleId: String) -> Unit,
    viewModel: RecurringListViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    RecurringListContent(
        state = state,
        onNavigateBack = onNavigateBack,
        onAdd = onAdd,
        onEdit = onEdit,
        onRetry = viewModel::retry
    )
}

/** The recurring transactions, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecurringListContent(
    state: RecurringListUiState,
    onNavigateBack: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (ruleId: String) -> Unit,
    onRetry: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.recurring_title)) },
                navigationIcon = { BackButton(onNavigateBack) }
            )
        },
        floatingActionButton = { AddButton(label = stringResource(R.string.recurring_add), onClick = onAdd) }
    ) { padding ->
        when {
            state.isLoading -> LoadingState(Modifier.padding(padding))

            state.loadError != null -> ErrorState(
                message = state.loadError.asString(),
                modifier = Modifier.padding(padding),
                onRetry = onRetry
            )

            state.rows.isEmpty() -> EmptyState(
                icon = Icons.Default.EventRepeat,
                title = stringResource(R.string.recurring_empty_title),
                message = stringResource(R.string.recurring_empty_message),
                modifier = Modifier.padding(padding)
            )

            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(state.rows, key = { it.rule.id }) { row ->
                    RecurringRuleRow(row = row, onClick = { onEdit(row.rule.id) })
                }
            }
        }
    }
}

@StringRes
fun RecurrenceFrequency.labelRes(): Int = when (this) {
    RecurrenceFrequency.DAILY -> R.string.frequency_daily
    RecurrenceFrequency.WEEKLY -> R.string.frequency_weekly
    RecurrenceFrequency.EVERY_TWO_WEEKS -> R.string.frequency_two_weeks
    RecurrenceFrequency.MONTHLY -> R.string.frequency_monthly
    RecurrenceFrequency.YEARLY -> R.string.frequency_yearly
}

@Composable
private fun RecurringRuleRow(row: RecurringRow, onClick: () -> Unit) {
    val rule = row.rule
    val category = categoryDisplayName(rule.categoryId, row.category?.name)
    val unit = (if (rule.type == TransactionType.INCOME) row.toWallet else row.fromWallet)?.unit ?: MoneyUnit(symbol = "")
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CategoryAvatar(icon = row.category?.icon ?: "💰", colorHex = row.category?.color, size = 40.dp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = rule.description.ifEmpty { category },
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(rule.frequency.labelRes()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = if (rule.isPaused) {
                        stringResource(R.string.recurring_paused)
                    } else {
                        stringResource(R.string.recurring_next, formatDate(rule.nextDate))
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = if (rule.type == TransactionType.TRANSFER) {
                    formatMoney(rule.amount, unit)
                } else {
                    MoneyFormatter.formatSigned(rule.amount, unit, rule.type == TransactionType.INCOME)
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = when (rule.type) {
                    TransactionType.INCOME -> MaterialTheme.moneyColors.income
                    TransactionType.EXPENSE -> MaterialTheme.moneyColors.expense
                    TransactionType.TRANSFER -> MaterialTheme.moneyColors.transfer
                }
            )
        }
    }
}
