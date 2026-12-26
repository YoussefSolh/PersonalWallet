package com.youssefsolh.personalwallet.presentation.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.userDescription
import com.youssefsolh.personalwallet.domain.util.DebtTotal
import com.youssefsolh.personalwallet.domain.util.personKey
import com.youssefsolh.personalwallet.presentation.amounts.SpokenAmounts
import com.youssefsolh.personalwallet.presentation.home.MoneyList
import com.youssefsolh.personalwallet.presentation.home.isTextLarge
import com.youssefsolh.personalwallet.presentation.people.PersonLine
import com.youssefsolh.personalwallet.presentation.ui.common.AddButton
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.EmptyState
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.WithoutRateNote
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.displayName
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.window.AlertDialog
import com.youssefsolh.personalwallet.presentation.viewmodel.DebtRow
import com.youssefsolh.personalwallet.presentation.viewmodel.DebtUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.DebtViewModel
import com.youssefsolh.personalwallet.presentation.viewmodel.PersonDebtsUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.PersonDebtsViewModel

/** What the debts screen can ask for. */
class DebtListActions(
    val onSettle: (debtId: String) -> Unit = {},
    val onRetry: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

@Composable
fun DebtListScreen(
    onNavigateBack: () -> Unit,
    onAddDebt: () -> Unit,
    onOpenPerson: (name: String) -> Unit,
    viewModel: DebtViewModel = hiltViewModel(),
    peopleViewModel: PersonDebtsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val people by peopleViewModel.uiState.collectAsStateWithLifecycle()
    val actions = remember(viewModel, peopleViewModel) {
        DebtListActions(
            onSettle = viewModel::settle,
            onRetry = {
                viewModel.retry()
                peopleViewModel.retry()
            },
            onMessageShown = viewModel::clearMessage
        )
    }
    DebtListContent(
        state = state,
        people = people,
        actions = actions,
        onNavigateBack = onNavigateBack,
        onAddDebt = onAddDebt,
        onOpenPerson = onOpenPerson
    )
}

/** The debts screen, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DebtListContent(
    state: DebtUiState,
    people: PersonDebtsUiState,
    actions: DebtListActions,
    onNavigateBack: () -> Unit,
    onAddDebt: () -> Unit,
    onOpenPerson: (name: String) -> Unit
) {
    val loadError = state.loadError ?: people.loadError
    var showSettled by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)

    // The debt waiting for a yes or no. Kept by id, so it survives a rotation
    var confirmingId by rememberSaveable { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.debts_title)) },
                navigationIcon = { BackButton(onNavigateBack) }
            )
        },
        floatingActionButton = { AddButton(label = stringResource(R.string.debt_add), onClick = onAddDebt) },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        when {
            loadError == null && (state.isLoading || people.isLoading) -> LoadingState(Modifier.padding(padding))

            loadError != null -> ErrorState(
                message = loadError.asString(),
                modifier = Modifier.padding(padding),
                onRetry = actions.onRetry
            )

            state.debts.isEmpty() && people.open.isEmpty() && people.settled.isEmpty() -> EmptyState(
                icon = R.drawable.symbol_handshake,
                title = stringResource(R.string.debts_empty_title),
                message = stringResource(R.string.debts_empty_message),
                modifier = Modifier.padding(padding).verticalScroll(rememberScrollState())
            )

            else -> Box(modifier = Modifier.padding(padding)) {
                MoneyList {
                    personLines(people, showSettled, onShowSettled = { showSettled = it }, onOpenPerson = onOpenPerson)
                    if (state.debts.isNotEmpty()) {
                        item(key = "wallets") { OwnWalletsHeading() }
                    }
                    items(state.debts, key = { it.debt.id }) { row ->
                        DebtCard(
                            row = row,
                            // One settlement at a time
                            settleEnabled = state.settlingId == null,
                            onSettle = { confirmingId = row.debt.id }
                        )
                    }
                }
            }
        }
    }

    // Looked up in the current list: a debt settled meanwhile takes its question with it
    val confirming = state.debts.firstOrNull { it.debt.id == confirmingId }
    if (confirming != null) {
        SettleDialog(
            row = confirming,
            onConfirm = {
                confirmingId = null
                actions.onSettle(confirming.debt.id)
            },
            onDismiss = { confirmingId = null }
        )
    }
}

/** One line for each person: first those with whom something is open, and the others when they are asked for. */
private fun LazyListScope.personLines(
    people: PersonDebtsUiState,
    showSettled: Boolean,
    onShowSettled: (Boolean) -> Unit,
    onOpenPerson: (name: String) -> Unit
) {
    if (people.open.isEmpty() && people.settled.isEmpty()) return
    item(key = "people") {
        SectionHeading(stringResource(R.string.debts_people_title), Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
    }
    if (people.open.isNotEmpty()) {
        item(key = "totals") { DebtTotals(people.total) }
        items(people.open, key = { "person-" + personKey(it.person.name) }) { row ->
            PersonLine(row, onClick = { onOpenPerson(row.person.name) })
        }
    }
    if (people.settled.isNotEmpty()) {
        item(key = "settled") {
            TextButton(onClick = { onShowSettled(!showSettled) }, modifier = Modifier.fillMaxWidth()) {
                Text(
                    if (showSettled) {
                        stringResource(R.string.people_hide_settled)
                    } else {
                        pluralStringResource(R.plurals.people_show_settled, people.settled.size, people.settled.size)
                    }
                )
            }
        }
        if (showSettled) {
            items(people.settled, key = { "person-" + personKey(it.person.name) }) { row ->
                PersonLine(row, onClick = { onOpenPerson(row.person.name) })
            }
        }
    }
}

/** What follows is no debt with anybody: money the user moved between wallets, to be moved back. */
@Composable
private fun OwnWalletsHeading() {
    Column(
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        SectionHeading(stringResource(R.string.debts_wallets_title))
        Text(
            text = stringResource(R.string.debts_wallets_message),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** What the open debts below it add up to, in the default currency: both sides next to each other. */
@Composable
private fun DebtTotals(total: DebtTotal) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        )
    ) {
        FlowRow(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            // An amount in large text needs the whole width
            maxItemsInEachRow = if (isTextLarge()) 1 else 2
        ) {
            listOf(
                R.string.debts_total_owed_to_you to total.owedToUser,
                R.string.debts_total_you_owe to total.owedByUser
            ).forEach { (label, amount) ->
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .semantics(mergeDescendants = true) { }
                ) {
                    Text(text = stringResource(label), style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = formatMoney(amount, total.unit),
                        style = MaterialTheme.typography.titleLarge
                    )
                }
            }
        }
        total.convertedTo?.let { code ->
            Text(
                text = stringResource(R.string.dashboard_total_balance_in, code),
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                style = MaterialTheme.typography.bodySmall
            )
        }
        WithoutRateNote(
            names = total.withoutRate,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
    }
}

@Composable
private fun DebtCard(row: DebtRow, settleEnabled: Boolean, onSettle: () -> Unit) {
    val debt = row.debt
    val deletedWallet = stringResource(R.string.wallet_deleted_name)
    val title = debt.userDescription.ifEmpty { stringResource(R.string.debts_untitled) }
    val settleDescription = stringResource(R.string.cd_debts_settle, title)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Column(
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    // Read out as one item, before the button that acts on it
                    .semantics(mergeDescendants = true) { },
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(
                            R.string.debts_route,
                            row.fromWallet?.displayName() ?: deletedWallet,
                            row.toWallet?.displayName() ?: deletedWallet
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = formatDate(debt.timestamp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = formatMoney(debt.amount, row.sentUnit),
                        style = MaterialTheme.typography.titleMedium
                    )
                    if (row.isCrossCurrency) {
                        // The other wallet's currency: this is the amount that goes back
                        Text(
                            text = stringResource(
                                R.string.debts_received,
                                formatMoney(row.amountToReturn, row.returnUnit)
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            FilledTonalButton(
                onClick = onSettle,
                enabled = settleEnabled,
                modifier = Modifier
                    .align(Alignment.End)
                    // Every card has this button: say which debt it settles
                    .semantics { contentDescription = settleDescription }
            ) {
                Text(stringResource(R.string.debts_settle))
            }
        }
    }
}

@Composable
private fun SettleDialog(row: DebtRow, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val deletedWallet = stringResource(R.string.wallet_deleted_name)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.debts_settle_title)) },
        text = {
            SpokenAmounts()
            Text(
                stringResource(
                    R.string.debts_settle_message,
                    formatMoney(row.amountToReturn, row.returnUnit),
                    row.toWallet?.displayName() ?: deletedWallet,
                    row.fromWallet?.displayName() ?: deletedWallet
                )
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(stringResource(R.string.debts_settle)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}
