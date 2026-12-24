package com.youssefsolh.personalwallet.presentation.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.BudgetStatus
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.usecase.MonthSpending
import com.youssefsolh.personalwallet.domain.usecase.UpcomingEntry
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.presentation.goals.GoalsRoute
import com.youssefsolh.personalwallet.presentation.navigation.AddTransactionRoute
import com.youssefsolh.personalwallet.presentation.navigation.AddWalletRoute
import com.youssefsolh.personalwallet.presentation.navigation.CurrenciesRoute
import com.youssefsolh.personalwallet.presentation.navigation.EditRecurringRoute
import com.youssefsolh.personalwallet.presentation.navigation.RecurringRoute
import com.youssefsolh.personalwallet.presentation.navigation.SettingsRoute
import com.youssefsolh.personalwallet.presentation.navigation.TopLevelTab
import com.youssefsolh.personalwallet.presentation.navigation.WalletDetailRoute
import com.youssefsolh.personalwallet.presentation.ui.common.AddButton
import com.youssefsolh.personalwallet.presentation.ui.common.CategoryAvatar
import com.youssefsolh.personalwallet.presentation.ui.common.EmptyState
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.WithoutRateNote
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.categoryDisplayName
import com.youssefsolh.personalwallet.presentation.ui.common.formatList
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.ui.theme.moneyColors

/** What Home can ask for. */
class HomeActions(
    /** Goes on to a screen, given by its route. */
    val onOpen: (route: Any) -> Unit = {},
    val onOpenTab: (TopLevelTab) -> Unit = {},
    val onDismissNotice: () -> Unit = {},
    val onRetry: () -> Unit = {}
)

@Composable
fun HomeScreen(
    onOpen: (route: Any) -> Unit,
    onOpenTab: (TopLevelTab) -> Unit,
    onEdit: (walletId: String, transactionId: String) -> Unit,
    onRepeat: (transactionId: String) -> Unit,
    onOpenDebts: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
    actionsViewModel: TransactionActionsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    HomeContent(
        state = state,
        actions = HomeActions(onOpen, onOpenTab, viewModel::dismissNotice, viewModel::retry),
        transactionActions = transactionActions(actionsViewModel, onEdit, onRepeat, onOpenDebts)
    )
}

/**
 * Home, drawn from state alone so it can be previewed and screenshot-tested. Its parts answer one
 * question each, and a part that has nothing to say is not there.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeContent(state: HomeUiState, actions: HomeActions, transactionActions: TransactionActions) {
    val snackbarHostState = remember { SnackbarHostState() }
    val openTransaction = rememberOpenTransaction()
    val isReady = !state.isLoading && state.error == null
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    IconButton(onClick = { actions.onOpen(SettingsRoute) }) {
                        Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.nav_settings))
                    }
                }
            )
        },
        floatingActionButton = {
            // The first step has a button of its own, in the middle of the screen
            if (isReady && !state.isNew) {
                AddButton(label = stringResource(R.string.action_add), onClick = { actions.onOpen(AddTransactionRoute()) })
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
            when {
                state.isLoading -> LoadingState()

                state.error != null -> ErrorState(message = state.error.asString(), onRetry = actions.onRetry)

                else -> MoneyList {
                    if (!state.isEmpty) {
                        item(key = "total") { TotalCard(state, onOpen = actions.onOpen) }
                    }
                    state.notice?.let { notice ->
                        item(key = "notice") {
                            NoticeCard(notice, onAction = { actions.onOpen(notice.destination) }, onDismiss = actions.onDismissNotice)
                        }
                    }
                    if (state.isNew) {
                        item(key = "first") { FirstStep(hasWallet = state.wallets.isNotEmpty(), onOpen = actions.onOpen) }
                    } else {
                        overview(state, actions, openTransaction)
                    }
                    if (!state.isEmpty) wallets(state, onOpen = actions.onOpen)
                }
            }
        }
    }
    TransactionDetailsHost(openTransaction, state.latest.asSequence(), transactionActions, snackbarHostState)
}

private fun LazyListScope.overview(state: HomeUiState, actions: HomeActions, openTransaction: OpenTransaction) {
    state.spending?.let { spending ->
        item(key = "spending") { SpendingCard(spending, onOpen = { actions.onOpenTab(TopLevelTab.REPORTS) }) }
    }
    if (state.budgets.isNotEmpty()) {
        item(key = "budgets") { Heading(stringResource(R.string.budgets_title)) }
        items(state.budgets, key = { "budget-" + it.budget.id }) { status ->
            BudgetRow(status, state.unit, onOpen = { actions.onOpen(transactionsOf(status)) })
        }
    }
    if (state.upcoming.isNotEmpty()) {
        item(key = "upcoming") { Heading(stringResource(R.string.home_upcoming)) }
        items(state.upcoming, key = { "upcoming-" + it.rule.id }) { entry ->
            UpcomingRow(
                entry = entry,
                today = state.today,
                onOpen = { actions.onOpen(if (entry.isWaiting) RecurringRoute else EditRecurringRoute(entry.rule.id)) }
            )
        }
    }
    item(key = "latest") { Heading(stringResource(R.string.home_latest)) }
    items(state.latest, key = { it.id }) { row ->
        TransactionRow(
            row = row,
            onClick = { openTransaction.open(row) },
            date = dayLabel(row.item.transaction.timestamp, state.today)
        )
    }
    item(key = "all") {
        ListButton(stringResource(R.string.transactions_title), onClick = { actions.onOpenTab(TopLevelTab.TRANSACTIONS) })
    }
}

/** What a budget has been spent on. */
private fun transactionsOf(status: BudgetStatus) = TransactionListRoute(
    type = TransactionType.EXPENSE.name,
    categoryId = status.budget.categoryId.takeUnless { status.budget.isForAllSpending },
    start = status.start,
    end = status.end
)

private fun LazyListScope.wallets(state: HomeUiState, onOpen: (route: Any) -> Unit) {
    item(key = "wallets") { Heading(stringResource(R.string.dashboard_wallets)) }
    items(state.wallets, key = { "wallet-" + it.id }) { wallet ->
        WalletRow(wallet, state, onOpen = { onOpen(WalletDetailRoute(wallet.id)) })
    }
    item(key = "add-wallet") {
        ListButton(stringResource(R.string.dashboard_add_wallet), icon = true, onClick = { onOpen(AddWalletRoute) })
    }
}

@Composable
private fun Heading(text: String) = SectionHeading(text, Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp))

/** A quiet button at the end of a part of the list. */
@Composable
private fun ListButton(text: String, onClick: () -> Unit, icon: Boolean = false) {
    TextButton(onClick = onClick, modifier = Modifier.padding(horizontal = 4.dp).heightIn(min = 48.dp)) {
        if (icon) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        }
        Text(text)
    }
}

/** How much there is, how much of it is meant for goals, and which wallets are not in the number. */
@Composable
private fun TotalCard(state: HomeUiState, onOpen: (route: Any) -> Unit) {
    val total = state.total
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        )
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            // Read out as one item: "Total balance, $1,234.50"
            Column(modifier = Modifier.semantics(mergeDescendants = true) { }) {
                Text(text = stringResource(R.string.dashboard_total_balance), style = MaterialTheme.typography.titleSmall)
                FittingText(
                    text = formatMoney(total.amount, state.unit),
                    style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold)
                )
                if (state.isTotalConverted) {
                    Text(
                        text = stringResource(R.string.dashboard_total_balance_in, state.currencyCode),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            if (total.putAside.signum() > 0) {
                TotalCardLink(
                    text = stringResource(R.string.home_put_aside, formatMoney(total.putAside, state.unit)),
                    onClick = { onOpen(GoalsRoute) }
                )
            }
            if (total.notCounted.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.home_not_counted, formatList(total.notCounted.map { it.name })),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            if (total.leftOut.isNotEmpty()) {
                WithoutRateNote(
                    names = total.leftOut.map { "${it.name} (${it.currency})" },
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                TotalCardLink(text = stringResource(R.string.home_set_rate), onClick = { onOpen(CurrenciesRoute) })
            }
        }
    }
}

/** A line of the card that leads on. It begins where the other lines begin. */
@Composable
private fun TotalCardLink(text: String, onClick: () -> Unit) = TextButton(
    onClick = onClick,
    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onPrimaryContainer),
    contentPadding = PaddingValues(vertical = 8.dp)
) {
    Text(text, modifier = Modifier.weight(1f, fill = false))
    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
}

/** Something the user should know now, with a way to deal with it and a way to put it aside. */
@Composable
private fun NoticeCard(notice: HomeNotice, onAction: () -> Unit, onDismiss: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
        )
    ) {
        Column(modifier = Modifier.padding(start = 20.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = notice.title.asString(),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() }
                    )
                    Text(text = notice.text.asString(), style = MaterialTheme.typography.bodyMedium)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cd_notice_close))
                }
            }
            Button(
                onClick = onAction,
                modifier = Modifier
                    .padding(top = 8.dp, end = 20.dp)
                    .heightIn(min = 48.dp)
            ) { Text(notice.actionLabel.asString()) }
        }
    }
}

/** What went out this month, and whether that is more or less than usual. Opens the reports. */
@Composable
private fun SpendingCard(spending: MonthSpending, onOpen: () -> Unit) {
    Card(
        onClick = onOpen,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
            Text(text = stringResource(R.string.home_spent_this_month), style = MaterialTheme.typography.titleSmall)
            FittingText(
                text = formatMoney(spending.spent, spending.unit),
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold)
            )
            spending.spentBefore?.let { before ->
                val change = spending.spent - before
                Text(
                    text = if (change.signum() == 0) {
                        stringResource(R.string.home_spent_same)
                    } else {
                        stringResource(
                            if (change.signum() > 0) R.string.home_spent_more else R.string.home_spent_less,
                            formatMoney(change.abs(), spending.unit)
                        )
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            WithoutRateNote(spending.withoutRate)
        }
    }
}

/** A budget that is nearly used up or overspent. Opens what it was spent on. */
@Composable
private fun BudgetRow(status: BudgetStatus, unit: MoneyUnit, onOpen: () -> Unit) {
    val name = if (status.budget.isForAllSpending) {
        stringResource(R.string.filter_all_categories)
    } else {
        categoryDisplayName(status.budget.categoryId, status.category?.name)
    }
    val spent = stringResource(R.string.budget_spent_of, formatMoney(status.spent, unit), formatMoney(status.limit, unit))
    val left = if (status.isOver) {
        stringResource(R.string.budget_over, formatMoney(status.remaining.abs(), unit))
    } else {
        stringResource(R.string.budget_left, formatMoney(status.remaining, unit))
    }
    val description = listOf(name, left, spent).joinToString(stringResource(R.string.list_separator))
    val color = if (status.isOver) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onOpen)
            .semantics { contentDescription = description }
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .clearAndSetSemantics { },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CategoryAvatar(icon = status.category?.icon ?: "💰", colorHex = status.category?.color, size = 36.dp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(text = name, style = MaterialTheme.typography.bodyLarge)
                LinearProgressIndicator(
                    progress = { status.fraction.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp),
                    color = color,
                    drawStopIndicator = {}
                )
                Text(
                    text = left,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (status.isOver) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** Something recurring that is due soon, or a bill that waits for an answer. */
@Composable
private fun UpcomingRow(entry: UpcomingEntry, today: Long, onOpen: () -> Unit) {
    val rule = entry.rule
    val title = when {
        rule.description.isNotEmpty() -> rule.description
        rule.type == TransactionType.TRANSFER ->
            stringResource(R.string.transaction_transfer_to, entry.toWallet?.name ?: stringResource(R.string.wallet_deleted_name))
        else -> categoryDisplayName(rule.categoryId, entry.category?.name)
    }
    val day = dayLabel(entry.date, today)
    val unit = (if (rule.type == TransactionType.INCOME) entry.toWallet else entry.fromWallet)?.unit ?: MoneyUnit(symbol = "")
    val amount = if (rule.type == TransactionType.TRANSFER) {
        formatMoney(rule.amount, unit)
    } else {
        MoneyFormatter.formatSigned(rule.amount, unit, incoming = rule.type == TransactionType.INCOME)
    }
    val subtitle = if (entry.isWaiting) stringResource(R.string.home_upcoming_waiting, day) else day
    MoneyRow(
        title = title,
        amount = amount,
        description = listOf(title, amount, subtitle).joinToString(stringResource(R.string.list_separator)),
        onClick = onOpen,
        subtitle = subtitle,
        amountColor = when (rule.type) {
            TransactionType.INCOME -> MaterialTheme.moneyColors.income
            TransactionType.EXPENSE -> MaterialTheme.moneyColors.expense
            TransactionType.TRANSFER -> MaterialTheme.moneyColors.transfer
        },
        leading = { CategoryAvatar(icon = entry.category?.icon ?: "💰", colorHex = entry.category?.color, size = 36.dp) }
    )
}

@Composable
private fun WalletRow(wallet: Wallet, state: HomeUiState, onOpen: () -> Unit) {
    val balance = formatMoney(wallet.balance, wallet.unit)
    val notes = listOfNotNull(
        wallet.currency.takeIf { it != state.currencyCode },
        when {
            !wallet.isInTotal -> stringResource(R.string.wallet_not_in_total)
            wallet in state.total.leftOut -> stringResource(R.string.currency_no_rate)
            else -> null
        }
    )
    val separator = stringResource(R.string.list_separator)
    MoneyRow(
        title = wallet.name,
        amount = balance,
        description = (listOf(wallet.name, stringResource(R.string.wallet_balance_value, balance)) + notes).joinToString(separator),
        onClick = onOpen,
        subtitle = notes.joinToString(" · "),
        leading = {
            Surface(
                modifier = Modifier.size(36.dp),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.secondaryContainer
            ) {
                Icon(
                    imageVector = Icons.Default.AccountBalanceWallet,
                    contentDescription = null,
                    modifier = Modifier.padding(8.dp),
                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }
    )
}

/** For someone who has just begun: one thing to do next, and what it is good for. */
@Composable
private fun FirstStep(hasWallet: Boolean, onOpen: (route: Any) -> Unit) {
    if (hasWallet) {
        EmptyState(
            icon = Icons.AutoMirrored.Filled.ReceiptLong,
            title = stringResource(R.string.home_first_title),
            message = stringResource(R.string.home_first_message),
            action = {
                Button(onClick = { onOpen(AddTransactionRoute()) }) { Text(stringResource(R.string.wallet_add_transaction)) }
            }
        )
    } else {
        EmptyState(
            icon = Icons.Default.AccountBalanceWallet,
            title = stringResource(R.string.dashboard_empty_title),
            message = stringResource(R.string.dashboard_empty_message),
            action = { Button(onClick = { onOpen(AddWalletRoute) }) { Text(stringResource(R.string.dashboard_add_wallet)) } }
        )
    }
}
