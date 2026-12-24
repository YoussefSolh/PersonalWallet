package com.youssefsolh.personalwallet.presentation.planning

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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
import com.youssefsolh.personalwallet.domain.model.BudgetStatus
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.presentation.navigation.AddPersonDebtRoute
import com.youssefsolh.personalwallet.presentation.navigation.AddRecurringRoute
import com.youssefsolh.personalwallet.presentation.navigation.BudgetsRoute
import com.youssefsolh.personalwallet.presentation.navigation.DebtsRoute
import com.youssefsolh.personalwallet.presentation.navigation.EditRecurringRoute
import com.youssefsolh.personalwallet.presentation.navigation.PersonDebtRoute
import com.youssefsolh.personalwallet.presentation.navigation.RecurringRoute
import com.youssefsolh.personalwallet.presentation.ui.common.CategoryAvatar
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.common.inTheMiddle
import com.youssefsolh.personalwallet.presentation.ui.screen.BudgetAvatar
import com.youssefsolh.personalwallet.presentation.ui.screen.BudgetBar
import com.youssefsolh.personalwallet.presentation.ui.screen.budgetRemainder
import com.youssefsolh.personalwallet.presentation.ui.screen.ruleAmount
import com.youssefsolh.personalwallet.presentation.viewmodel.RecurringRow

/**
 * The Planning tab. Everything on it leads somewhere: [onOpen] gets the route.
 *
 * The savings goals belong to another package, which draws its part of the tab in [goals].
 */
@Composable
fun PlanningScreen(
    onOpen: (route: Any) -> Unit,
    goals: @Composable () -> Unit = {},
    topBarActions: @Composable RowScope.() -> Unit = {},
    viewModel: PlanningViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    PlanningContent(state = state, onOpen = onOpen, goals = goals, topBarActions = topBarActions)
}

/** The tab, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanningContent(
    state: PlanningUiState,
    onOpen: (route: Any) -> Unit,
    goals: @Composable () -> Unit = {},
    topBarActions: @Composable RowScope.() -> Unit = {}
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.planning_title)) },
                actions = {
                    IconButton(onClick = { onOpen(RemindersRoute) }) {
                        Icon(Icons.Default.Notifications, contentDescription = stringResource(R.string.reminders_title))
                    }
                    topBarActions()
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .inTheMiddle()
                .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Part(
                title = R.string.budgets_title,
                part = state.budgets,
                start = R.string.planning_start_budget,
                onStart = { onOpen(EditBudgetRoute()) },
                // Without budgets there is nothing more to see. The other two may have some that are paused or paid
                onShowAll = if (state.budgets.items.isEmpty()) null else ({ onOpen(BudgetsRoute) })
            ) { BudgetLine(it, state.budgetUnit, onClick = { onOpen(EditBudgetRoute(it.budget.id)) }) }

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

            Part(
                title = R.string.debts_title,
                part = state.debts,
                start = R.string.planning_start_debt,
                onStart = { onOpen(AddPersonDebtRoute) },
                onShowAll = { onOpen(DebtsRoute) }
            ) { DebtLine(it, onClick = { onOpen(PersonDebtRoute(it.item.debt.id)) }) }

            goals()
        }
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
    line: @Composable (T) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val name = stringResource(title)
        val showAll = stringResource(R.string.cd_planning_show_all, name)
        Row(modifier = Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            SectionHeading(text = name, modifier = Modifier.weight(1f))
            if (onShowAll != null) {
                TextButton(onClick = onShowAll, modifier = Modifier.semantics { contentDescription = showAll }) {
                    Text(stringResource(R.string.planning_show_all))
                }
            }
        }
        Card(modifier = Modifier.fillMaxWidth()) {
            when {
                part.isLoading -> CircularProgressIndicator(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(16.dp)
                )

                part.hasFailed -> Text(
                    text = stringResource(R.string.planning_load_failed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(16.dp)
                )

                part.items.isEmpty() -> StartLine(stringResource(start), onStart)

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
    Icon(Icons.Default.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.weight(1f)
    )
}

@Composable
private fun Line(onClick: () -> Unit, content: @Composable RowScope.() -> Unit) = Row(
    modifier = Modifier
        .fillMaxWidth()
        .clickable(role = Role.Button, onClick = onClick)
        .heightIn(min = 56.dp)
        .padding(horizontal = 16.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    content = content
)

@Composable
private fun BudgetLine(status: BudgetStatus, unit: MoneyUnit, onClick: () -> Unit) = Line(onClick) {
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
private fun BillLine(row: RecurringRow, onClick: () -> Unit) = Line(onClick) {
    CategoryAvatar(icon = row.category?.icon ?: "💰", colorHex = row.category?.color, size = 40.dp)
    TitleAndAmount(
        title = row.name.asString(),
        date = dueText(row.rule.nextDate, row.daysLeft).asString(),
        color = when {
            row.openDates == 0 -> MaterialTheme.colorScheme.onSurfaceVariant
            row.daysLeft < 0 -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.tertiary
        },
        amount = ruleAmount(row)
    )
}

@Composable
private fun DebtLine(debt: PlanningDebt, onClick: () -> Unit) = Line(onClick) {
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
private fun RowScope.TitleAndAmount(title: String, date: String, color: Color, amount: String) = LabelsAndAmount(
    amount = { Text(text = amount, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
) {
    Text(text = title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
    Text(text = date, style = MaterialTheme.typography.bodyMedium, color = color)
}
