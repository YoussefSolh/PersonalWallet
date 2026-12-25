package com.youssefsolh.personalwallet.presentation.left

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.left.BudgetReserve
import com.youssefsolh.personalwallet.domain.left.LeftOverview
import com.youssefsolh.personalwallet.domain.left.LeftUntilPayDay
import com.youssefsolh.personalwallet.domain.left.PayDay
import com.youssefsolh.personalwallet.domain.left.PlannedMoney
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.presentation.home.MoneyList
import com.youssefsolh.personalwallet.presentation.home.MoneyRow
import com.youssefsolh.personalwallet.presentation.home.isTextLarge
import com.youssefsolh.personalwallet.presentation.home.transactionsOf
import com.youssefsolh.personalwallet.presentation.navigation.CurrenciesRoute
import com.youssefsolh.personalwallet.presentation.navigation.DebtsRoute
import com.youssefsolh.personalwallet.presentation.navigation.EditRecurringRoute
import com.youssefsolh.personalwallet.presentation.navigation.EditTransactionRoute
import com.youssefsolh.personalwallet.presentation.navigation.PersonDebtRoute
import com.youssefsolh.personalwallet.presentation.navigation.WalletDetailRoute
import com.youssefsolh.personalwallet.presentation.planning.BillRoute
import com.youssefsolh.personalwallet.presentation.planning.budgetName
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.CategoryAvatar
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.SwitchRow
import com.youssefsolh.personalwallet.presentation.ui.common.WithoutRateNote
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.formatList
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import java.math.BigDecimal

/** What the page can ask for. */
class LeftActions(
    /** Goes on to where a line can be changed, given by its route. */
    val onOpen: (route: Any) -> Unit = {},
    val onPayDayChosen: (PayDay) -> Unit = {},
    val onShownOnHome: (Boolean) -> Unit = {},
    val onRetry: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

@Composable
fun LeftScreen(onNavigateBack: () -> Unit, onOpen: (route: Any) -> Unit, viewModel: LeftViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LeftContent(
        state = state,
        actions = LeftActions(
            onOpen = onOpen,
            onPayDayChosen = viewModel::choosePayDay,
            onShownOnHome = viewModel::showOnHome,
            onRetry = viewModel::retry,
            onMessageShown = viewModel::clearMessage
        ),
        onNavigateBack = onNavigateBack
    )
}

/**
 * How the number comes about, line by line: what is there, less what is planned, less what the budgets
 * still have. Every line leads to where it can be changed. Drawn from state alone, so that it can be
 * previewed and screenshot-tested.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LeftContent(state: LeftUiState, actions: LeftActions, onNavigateBack: () -> Unit) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    val overview = state.overview
    val left = overview?.left
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.left_title)) },
                navigationIcon = { BackButton(onNavigateBack) }
            )
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
            when {
                state.loadError != null -> ErrorState(message = state.loadError.asString(), onRetry = actions.onRetry)

                overview == null -> LoadingState()

                else -> MoneyList {
                    if (left == null) {
                        item(key = "question") {
                            PayDayQuestion(overview, actions.onPayDayChosen, Modifier.padding(horizontal = 16.dp))
                        }
                    } else {
                        item(key = "number") { NumberCard(left) }
                        item(key = "pay-day") { PayDayRow(overview, actions.onPayDayChosen) }
                        wallets(left, actions.onOpen)
                        planned(left, actions.onOpen)
                        budgets(left, actions.onOpen)
                        item(key = "result") { Result(left) }
                        expected(left, actions.onOpen)
                    }
                    item(key = "on-home") {
                        SwitchRow(
                            title = stringResource(R.string.left_on_home_title),
                            subtitle = stringResource(R.string.left_on_home_message),
                            checked = overview.isOnHome,
                            onCheckedChange = actions.onShownOnHome,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NumberCard(left: LeftUntilPayDay) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        )
    ) {
        LeftNumber(left, MaterialTheme.typography.headlineLarge, Modifier.padding(20.dp))
    }
}

/** The next pay day and how it is known. Opens the choice of another one. */
@Composable
private fun PayDayRow(overview: LeftOverview, onChosen: (PayDay) -> Unit) {
    val payDay = overview.left?.payDay ?: return
    var isChoosing by rememberSaveable { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button) { isChoosing = true }
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = stringResource(R.string.left_pay_day), style = MaterialTheme.typography.bodyLarge)
            Text(
                text = "${dayText(payDay.day, overview.today)} · ${payDayText(overview)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = Icons.Default.Edit,
            contentDescription = stringResource(R.string.left_pay_day_choose),
            tint = MaterialTheme.colorScheme.primary
        )
    }
    if (isChoosing) PayDayDialog(overview, onChosen, onDismiss = { isChoosing = false })
}

// The lines of the calculation

private fun LazyListScope.wallets(left: LeftUntilPayDay, onOpen: (route: Any) -> Unit) {
    item(key = "wallets") { PartHeading(stringResource(R.string.left_wallets), formatMoney(left.money, left.unit)) }
    items(left.wallets, key = { "wallet-" + it.wallet.id }) { counted ->
        Line(
            title = counted.wallet.name,
            notes = walletNotes(counted, left.currency),
            amount = formatMoney(counted.amount, left.unit),
            onClick = { onOpen(WalletDetailRoute(counted.wallet.id)) },
            leading = { WalletIcon() }
        )
    }
    val notCounted = left.notCounted
    if (notCounted.isNotEmpty()) {
        item(key = "not-counted") {
            PartNote(stringResource(R.string.left_not_counted, formatList(notCounted.map { it.name })))
        }
    }
    if (!left.withoutRate.isEmpty) {
        item(key = "without-rate") {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                WithoutRateNote(
                    with(left.withoutRate) {
                        wallets.map { "${it.name} (${it.currency})" } + planned.map { "${it.name.asString()} (${it.currency})" } + inBudgets
                    }
                )
                TextButton(onClick = { onOpen(CurrenciesRoute) }, contentPadding = PaddingValues(vertical = 8.dp)) {
                    Text(stringResource(R.string.home_set_rate))
                }
            }
        }
    }
}

private fun LazyListScope.planned(left: LeftUntilPayDay, onOpen: (route: Any) -> Unit) {
    item(key = "planned") { PartHeading(stringResource(R.string.left_planned), lessMoney(left.plannedSum, left)) }
    if (left.planned.isEmpty()) {
        item(key = "nothing-planned") { PartNote(stringResource(R.string.left_planned_none)) }
    }
    items(left.planned, key = { "planned-" + it.key }) { planned ->
        PlannedLine(planned, left, amount = lessMoney(planned.inDefault ?: BigDecimal.ZERO, left), onOpen)
    }
    if (left.dueLater.isNotEmpty()) {
        item(key = "due-later") { PartNote(stringResource(R.string.card_due_later, formatList(left.dueLater.map { it.name }))) }
    }
}

private fun LazyListScope.budgets(left: LeftUntilPayDay, onOpen: (route: Any) -> Unit) {
    // While the pay is due there are no days that they could be for
    if (left.budgets.isEmpty() || left.isPayDue) return
    val (reserved, usedUp) = left.budgets.partition { it.amount.signum() > 0 }
    item(key = "budgets") { PartHeading(stringResource(R.string.left_budgets), lessMoney(left.reserved, left)) }
    item(key = "budgets-message") { PartNote(stringResource(R.string.left_budgets_message)) }
    items(reserved.inOrder(), key = { "budget-" + it.status.budget.id }) { reserve ->
        val status = reserve.status
        Line(
            title = budgetName(status).asString(),
            notes = budgetNotes(reserve, left.unit),
            amount = lessMoney(reserve.amount, left),
            onClick = { onOpen(transactionsOf(status)) },
            leading = { CategoryAvatar(icon = status.category?.icon ?: "💰", colorHex = status.category?.color, size = 36.dp) }
        )
    }
    if (usedUp.isNotEmpty()) {
        item(key = "budgets-used-up") {
            PartNote(stringResource(R.string.left_budgets_empty, formatList(usedUp.map { budgetName(it.status).asString() })))
        }
    }
}

/** Those that are a part of another one first, because that one refers to them. */
private fun List<BudgetReserve>.inOrder(): List<BudgetReserve> =
    sortedWith(compareBy({ it.status.budget.isForAllSpending }, { it.insideBudgets.isNotEmpty() }))

private fun LazyListScope.expected(left: LeftUntilPayDay, onOpen: (route: Any) -> Unit) {
    if (left.expected.isEmpty()) return
    item(key = "expected") { PartHeading(stringResource(R.string.left_expected)) }
    item(key = "expected-message") { PartNote(stringResource(R.string.left_expected_message)) }
    items(left.expected, key = { "expected-" + it.key }) { expected ->
        val inDefault = expected.inDefault
        PlannedLine(
            planned = expected,
            left = left,
            amount = if (inDefault != null) formatMoney(inDefault, left.unit) else formatMoney(expected.amount, expected.unit),
            onOpen = onOpen
        )
    }
}

@Composable
private fun PlannedLine(planned: PlannedMoney, left: LeftUntilPayDay, amount: String, onOpen: (route: Any) -> Unit) = Line(
    title = planned.name.asString(),
    notes = plannedNotes(planned, left.today, left.currency),
    amount = amount,
    onClick = { onOpen(planned.route(left.today)) },
    leading = {
        val category = when (val source = planned.source) {
            is PlannedMoney.Source.Rule -> source.category
            is PlannedMoney.Source.Entry -> source.category
            is PlannedMoney.Source.Debt, is PlannedMoney.Source.Card -> null
        }
        val icon = category?.icon ?: when (planned.source) {
            is PlannedMoney.Source.Debt -> "🤝"
            is PlannedMoney.Source.Card -> "💳"
            else -> "💰"
        }
        CategoryAvatar(icon = icon, colorHex = category?.color, size = 36.dp)
    }
)

/** Where it can be changed. What was due and has not been added can be added or skipped. */
private fun PlannedMoney.route(today: Long): Any = when (val source = source) {
    is PlannedMoney.Source.Rule ->
        if (days.first() <= today) BillRoute(source.rule.id) else EditRecurringRoute(source.rule.id)
    is PlannedMoney.Source.Entry -> with(source.transaction) {
        if (categoryId in SystemCategories.personDebtIds) {
            DebtsRoute
        } else {
            EditTransactionRoute(walletId = (fromWalletId ?: toWalletId).orEmpty(), transactionId = id)
        }
    }
    is PlannedMoney.Source.Debt -> PersonDebtRoute(source.debt.id)
    is PlannedMoney.Source.Card -> WalletDetailRoute(source.card.id)
}

private val PlannedMoney.key: String
    get() = when (val source = source) {
        is PlannedMoney.Source.Rule -> "rule-" + source.rule.id
        is PlannedMoney.Source.Entry -> "entry-" + source.transaction.id
        is PlannedMoney.Source.Debt -> "debt-" + source.debt.id
        is PlannedMoney.Source.Card -> "card-" + source.card.id + "-" + source.bill?.closingDay
    }

/** What is taken away, with a minus in front. */
private fun lessMoney(amount: BigDecimal, left: LeftUntilPayDay): String = formatMoney(amount.negate(), left.unit)

@Composable
private fun Result(left: LeftUntilPayDay) {
    val title = stringResource(if (left.amount.signum() < 0) R.string.left_missing_title else R.string.left_title)
    Column(modifier = Modifier.padding(top = 12.dp)) {
        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
        PartHeading(title, formatMoney(left.amount.abs(), left.unit))
        if (left.isConverted) PartNote(stringResource(R.string.reports_converted_note, left.currency))
    }
}

/** The title of a part, with what the part adds up to. */
@Composable
private fun PartHeading(title: String, sum: String? = null) {
    val description = listOfNotNull(title, sum).joinToString(stringResource(R.string.list_separator))
    val isLarge = isTextLarge()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clearAndSetSemantics {
                heading()
                contentDescription = description
            }
            .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            if (sum != null && isLarge) Text(text = sum, style = MaterialTheme.typography.titleMedium)
        }
        if (sum != null && !isLarge) Text(text = sum, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun PartNote(text: String) = Text(
    text = text,
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
)

@Composable
private fun Line(title: String, notes: List<String>, amount: String, onClick: () -> Unit, leading: @Composable () -> Unit) = MoneyRow(
    title = title,
    amount = amount,
    description = (listOf(title, amount) + notes).joinToString(stringResource(R.string.list_separator)),
    onClick = onClick,
    subtitle = notes.joinToString("\n"),
    subtitleLines = Int.MAX_VALUE,
    leading = leading
)

@Composable
private fun WalletIcon() = Surface(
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
