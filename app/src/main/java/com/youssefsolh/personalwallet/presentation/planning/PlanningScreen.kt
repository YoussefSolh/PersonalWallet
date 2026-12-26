package com.youssefsolh.personalwallet.presentation.planning

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.BudgetStatus
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.presentation.forecast.ForecastLine
import com.youssefsolh.personalwallet.presentation.forecast.ForecastRoute
import com.youssefsolh.personalwallet.presentation.guide.GuidePlace
import com.youssefsolh.personalwallet.presentation.guide.GuideReady
import com.youssefsolh.personalwallet.presentation.guide.GuideTarget
import com.youssefsolh.personalwallet.presentation.guide.GuideTip
import com.youssefsolh.personalwallet.presentation.guide.GuideTipCard
import com.youssefsolh.personalwallet.presentation.guide.guideTarget
import com.youssefsolh.personalwallet.presentation.home.transactionsOf
import com.youssefsolh.personalwallet.presentation.navigation.AddPersonDebtRoute
import com.youssefsolh.personalwallet.presentation.navigation.AddRecurringRoute
import com.youssefsolh.personalwallet.presentation.navigation.BudgetsRoute
import com.youssefsolh.personalwallet.presentation.navigation.DebtsRoute
import com.youssefsolh.personalwallet.presentation.navigation.EditRecurringRoute
import com.youssefsolh.personalwallet.presentation.navigation.PersonDebtRoute
import com.youssefsolh.personalwallet.presentation.navigation.RecurringRoute
import com.youssefsolh.personalwallet.presentation.ui.common.PageInTwoParts
import com.youssefsolh.personalwallet.presentation.ui.common.amountColor
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.common.markedWhileOpen
import com.youssefsolh.personalwallet.presentation.ui.common.opening
import com.youssefsolh.personalwallet.presentation.ui.icons.CategoryAvatar
import com.youssefsolh.personalwallet.presentation.ui.screen.BudgetAvatar
import com.youssefsolh.personalwallet.presentation.ui.screen.BudgetBar
import com.youssefsolh.personalwallet.presentation.ui.screen.budgetRemainder
import com.youssefsolh.personalwallet.presentation.ui.screen.ruleAmount
import com.youssefsolh.personalwallet.presentation.viewmodel.RecurringRow

/**
 * The Planning tab. Everything on it leads somewhere: [onOpen] gets the route.
 *
 * The savings goals and the subscriptions belong to other packages, which draw their parts of the tab in [goals] and [subscriptions].
 * So do loans and everything the user has, in [more].
 */
@Composable
fun PlanningScreen(
    onOpen: (route: Any) -> Unit,
    goals: @Composable () -> Unit = {},
    subscriptions: @Composable () -> Unit = {},
    more: @Composable () -> Unit = {},
    topBarActions: @Composable RowScope.() -> Unit = {},
    viewModel: PlanningViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    PlanningContent(state = state, onOpen = onOpen, goals = goals, subscriptions = subscriptions, more = more, topBarActions = topBarActions)
}

/** The tab, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanningContent(
    state: PlanningUiState,
    onOpen: (route: Any) -> Unit,
    goals: @Composable () -> Unit = {},
    subscriptions: @Composable () -> Unit = {},
    more: @Composable () -> Unit = {},
    topBarActions: @Composable RowScope.() -> Unit = {}
) {
    if (!state.budgets.isLoading) GuideReady(GuidePlace.PLANNING)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.planning_title)) },
                actions = {
                    IconButton(onClick = { onOpen(RemindersRoute) }) {
                        Icon(painterResource(R.drawable.symbol_tune), contentDescription = stringResource(R.string.reminders_title))
                    }
                    topBarActions()
                }
            )
        }
    ) { padding ->
        PageInTwoParts(
            modifier = Modifier.padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            first = {
                GuideTipCard(GuideTip.PLANNING)
                Part(
                    title = R.string.budgets_title,
                    part = state.budgets,
                    start = R.string.planning_start_budget,
                    onStart = { onOpen(EditBudgetRoute()) },
                    modifier = if (state.budgets.items.isEmpty()) Modifier else Modifier.guideTarget(GuideTarget.BUDGETS),
                    startModifier = Modifier.guideTarget(GuideTarget.ADD_BUDGET),
                    // Without budgets there is nothing more to see. The other two may have some that are paused or paid
                    onShowAll = if (state.budgets.items.isEmpty() && !state.areBudgetsLeftOut) null else ({ onOpen(BudgetsRoute) })
                ) { BudgetLine(it, state.budgetUnit, onClick = { onOpen(transactionsOf(it)) }) }

                Part(
                    title = R.string.bills_title,
                    part = state.bills,
                    start = R.string.planning_start_bill,
                    onStart = { onOpen(AddRecurringRoute) },
                    onShowAll = { onOpen(RecurringRoute) }
                ) { row ->
                    val isWaiting = row.openDates > 0
                    BillLine(row, onClick = { onOpen(if (isWaiting) BillRoute(row.rule.id) else EditRecurringRoute(row.rule.id)) })
                }
            },
            second = {
                Part(
                    title = R.string.debts_title,
                    part = state.debts,
                    start = R.string.planning_start_debt,
                    onStart = { onOpen(AddPersonDebtRoute()) },
                    onShowAll = { onOpen(DebtsRoute) }
                ) { DebtLine(it, onClick = { onOpen(PersonDebtRoute(it.item.debt.id)) }) }

                goals()

                subscriptions()

                more()

                ForecastLine(onOpen = { onOpen(ForecastRoute) })
            }
        )
    }
}

/**
 * One part: its first lines and the way to all of it. Without any there is one line that starts
 * the first.
 */
@Composable
private fun <T> Part(
    @StringRes title: Int,
    part: PlanningPart<T>,
    @StringRes start: Int,
    onStart: () -> Unit,
    onShowAll: (() -> Unit)?,
    modifier: Modifier = Modifier,
    startModifier: Modifier = Modifier,
    line: @Composable (T) -> Unit
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PartHeading(stringResource(title), onShowAll)
        val loading = stringResource(R.string.state_loading)
        Card(modifier = Modifier.fillMaxWidth()) {
            when {
                part.isLoading -> CircularProgressIndicator(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(16.dp)
                        .semantics { contentDescription = loading }
                )

                part.hasFailed -> Text(
                    text = stringResource(R.string.planning_load_failed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(16.dp)
                )

                part.items.isEmpty() -> Box(startModifier) { StartLine(stringResource(start), onStart) }

                else -> part.items.forEachIndexed { index, item ->
                    if (index > 0) HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    line(item)
                }
            }
        }
    }
}

@Composable
private fun StartLine(text: String, onClick: () -> Unit) = Line(onClick) {
    Icon(painterResource(R.drawable.symbol_add), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.weight(1f)
    )
}

@Composable
private fun Line(onClick: () -> Unit, key: String? = null, content: @Composable RowScope.() -> Unit) = Row(
    modifier = Modifier
        .fillMaxWidth()
        .then(if (key == null) Modifier else Modifier.markedWhileOpen(key))
        .clickable(role = Role.Button, onClick = if (key == null) onClick else opening(key, onClick))
        .heightIn(min = 56.dp)
        .padding(horizontal = 16.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    content = content
)

@Composable
private fun BudgetLine(status: BudgetStatus, unit: MoneyUnit, onClick: () -> Unit) = Line(onClick, key = status.budget.id) {
    BudgetAvatar(status)
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text = budgetName(status).asString(), style = MaterialTheme.typography.bodyLarge)
        BudgetBar(status)
        Text(
            text = budgetRemainder(status, unit),
            style = MaterialTheme.typography.bodyMedium,
            color = if (status.isOver) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun BillLine(row: RecurringRow, onClick: () -> Unit) = Line(onClick, key = row.rule.id) {
    CategoryAvatar(icon = row.category?.icon ?: "💰", colorHex = row.category?.color, size = 40.dp)
    TitleAndAmount(
        title = row.name.asString(),
        date = nextText(row.rule, row.daysLeft).asString(),
        color = when {
            row.openDates == 0 -> MaterialTheme.colorScheme.onSurfaceVariant
            row.daysLeft < 0 -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.tertiary
        },
        amount = ruleAmount(row),
        amountColor = amountColor(row.rule.type)
    )
}

@Composable
private fun DebtLine(debt: PlanningDebt, onClick: () -> Unit) = Line(onClick, key = debt.item.debt.id) {
    val direction = stringResource(
        if (debt.item.debt.direction == DebtDirection.LENT) R.string.debt_owes_you else R.string.debt_you_owe
    )
    val due = debt.daysLeft?.let { daysLeft -> debt.item.debt.dueDate?.let { dueText(it, daysLeft).asString() } }
    TitleAndAmount(
        title = debt.item.debt.person,
        date = listOfNotNull(direction, due).joinToString(" · "),
        color = when {
            debt.daysLeft == null || debt.daysLeft > 0 -> MaterialTheme.colorScheme.onSurfaceVariant
            debt.daysLeft < 0 -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.tertiary
        },
        amount = formatMoney(debt.item.remaining, debt.unit)
    )
}

@Composable
private fun RowScope.TitleAndAmount(
    title: String,
    date: String,
    color: Color,
    amount: String,
    amountColor: Color = MaterialTheme.colorScheme.onSurface
) = LabelsAndAmount(
    amount = {
        Text(text = amount, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = amountColor)
    }
) {
    Text(text = title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
    Text(text = date, style = MaterialTheme.typography.bodyMedium, color = color)
}
