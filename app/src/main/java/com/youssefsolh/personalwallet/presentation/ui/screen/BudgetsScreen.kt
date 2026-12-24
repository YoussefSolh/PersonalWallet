package com.youssefsolh.personalwallet.presentation.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.BudgetStatus
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.presentation.planning.budgetName
import com.youssefsolh.personalwallet.presentation.ui.common.AddButton
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.CategoryAvatar
import com.youssefsolh.personalwallet.presentation.ui.common.EmptyState
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.PageList
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.WithoutRateNote
import com.youssefsolh.personalwallet.presentation.ui.common.asButton
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.common.formatPercent
import com.youssefsolh.personalwallet.presentation.ui.common.formatPeriod
import com.youssefsolh.personalwallet.presentation.viewmodel.BudgetsUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.BudgetsViewModel
import com.youssefsolh.personalwallet.ui.theme.chartColors
import kotlin.math.floor

/** What the budgets screen can ask for. */
class BudgetsActions(
    val onAdd: () -> Unit = {},
    val onOpen: (BudgetStatus) -> Unit = {},
    val onEdit: (budgetId: String) -> Unit = {},
    val onRetry: () -> Unit = {}
)

@Composable
fun BudgetsScreen(
    onNavigateBack: () -> Unit,
    onAdd: () -> Unit,
    onOpen: (BudgetStatus) -> Unit,
    onEdit: (budgetId: String) -> Unit,
    viewModel: BudgetsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    BudgetsContent(
        state = state,
        actions = BudgetsActions(onAdd = onAdd, onOpen = onOpen, onEdit = onEdit, onRetry = viewModel::refresh),
        onNavigateBack = onNavigateBack
    )
}

/** The budgets, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BudgetsContent(state: BudgetsUiState, actions: BudgetsActions, onNavigateBack: () -> Unit) {
    val overview = state.overview
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.budgets_title)) },
                navigationIcon = { BackButton(onNavigateBack) }
            )
        },
        floatingActionButton = {
            if (overview != null) AddButton(label = stringResource(R.string.budget_add), onClick = actions.onAdd)
        }
    ) { padding ->
        when {
            state.loadError != null -> ErrorState(
                message = state.loadError.asString(),
                modifier = Modifier.padding(padding),
                onRetry = actions.onRetry
            )

            overview == null -> LoadingState(Modifier.padding(padding))

            // There are some, even when all of them are left out below
            overview.budgets.isEmpty() && overview.withoutRate.isEmpty() -> EmptyState(
                icon = Icons.Default.Savings,
                title = stringResource(R.string.budgets_empty_title),
                message = stringResource(R.string.budgets_none_message),
                modifier = Modifier.padding(padding).verticalScroll(rememberScrollState())
            )

            else -> PageList(
                modifier = Modifier.padding(padding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                state.groups.forEach { group ->
                    item(key = "${group.start} ${group.end}") {
                        SectionHeading(
                            text = formatPeriod(LocalContext.current, group.start, group.end),
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                    items(group.budgets, key = { it.budget.id }) { status ->
                        BudgetRow(
                            status = status,
                            unit = overview.unit,
                            onOpen = { actions.onOpen(status) },
                            onEdit = { actions.onEdit(status.budget.id) }
                        )
                    }
                }
                item(key = "without_rate") { WithoutRateNote(overview.withoutRate) }
            }
        }
    }
}

/** The colour of a budget: something is wrong, something wants attention, or all is well. The words next to it say the same. */
@Composable
fun budgetColor(status: BudgetStatus): Color = when {
    status.isOver -> MaterialTheme.colorScheme.error
    status.isCloseToLimit -> MaterialTheme.colorScheme.tertiary
    else -> MaterialTheme.colorScheme.primary
}

/** How much of a budget is left, or how much it is over. */
@Composable
fun budgetRemainder(status: BudgetStatus, unit: MoneyUnit): String = if (status.isOver) {
    stringResource(R.string.budget_over, formatMoney(status.remaining.negate(), unit))
} else {
    stringResource(R.string.budget_left, formatMoney(status.remaining, unit))
}

@Composable
fun BudgetBar(status: BudgetStatus, modifier: Modifier = Modifier) {
    LinearProgressIndicator(
        progress = { status.fraction.coerceIn(0f, 1f) },
        modifier = modifier
            .fillMaxWidth()
            .height(8.dp)
            // The text next to it says the same in words
            .clearAndSetSemantics { },
        color = if (status.isCloseToLimit && !status.isOver) MaterialTheme.chartColors.attention else budgetColor(status),
        drawStopIndicator = {}
    )
}

@Composable
private fun BudgetRow(status: BudgetStatus, unit: MoneyUnit, onOpen: () -> Unit, onEdit: () -> Unit) {
    val name = budgetName(status).asString()
    val sides = Modifier.padding(end = 16.dp)
    Card(onClick = onOpen, modifier = Modifier.fillMaxWidth().asButton()) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            BudgetAvatar(status)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(sides, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    // A limit below zero, from overspending before, has no share
                    if (status.limit.signum() > 0) {
                        Text(
                            // Rounded down: 100% only when all of it is used
                            text = formatPercent(floor(status.fraction * 100.0) / 100),
                            style = MaterialTheme.typography.labelLarge,
                            color = budgetColor(status)
                        )
                    }
                }
                BudgetBar(status, sides)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BudgetNumbers(status, unit, Modifier.weight(1f))
                    // Next to the numbers and not to the name, which needs the room when the text is large
                    IconButton(onClick = onEdit, modifier = Modifier.padding(end = 4.dp)) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = stringResource(R.string.cd_category_edit, name),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BudgetNumbers(status: BudgetStatus, unit: MoneyUnit, modifier: Modifier) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(
                R.string.budget_spent_of,
                formatMoney(status.spent, unit),
                formatMoney(status.limit, unit)
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = quiet
        )
        Text(
            text = budgetRemainder(status, unit),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = if (status.isOver) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = budgetDays(status, unit),
            style = MaterialTheme.typography.bodyMedium,
            color = quiet
        )
        carriedText(status, unit)?.let { text ->
            Text(text = text, style = MaterialTheme.typography.bodySmall, color = quiet)
        }
    }
}

@Composable
fun BudgetAvatar(status: BudgetStatus) =
    CategoryAvatar(icon = status.category?.icon ?: "💰", colorHex = status.category?.color, size = 40.dp)

/** How long the budget has to last and how much that is a day, as long as there is something left. */
@Composable
fun budgetDays(status: BudgetStatus, unit: MoneyUnit): String {
    val perDay = status.perDay
    return if (perDay != null) {
        pluralStringResource(R.plurals.budget_days_per_day, status.daysLeft, status.daysLeft, formatMoney(perDay, unit))
    } else {
        pluralStringResource(R.plurals.budget_days, status.daysLeft, status.daysLeft)
    }
}

@Composable
private fun carriedText(status: BudgetStatus, unit: MoneyUnit): String? = when (status.carriedOver.signum()) {
    1 -> stringResource(R.string.budget_carried_more, formatMoney(status.carriedOver, unit))
    -1 -> stringResource(R.string.budget_carried_less, formatMoney(status.carriedOver.negate(), unit))
    else -> null
}
