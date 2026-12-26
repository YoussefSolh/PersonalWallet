package com.youssefsolh.personalwallet.presentation.planning

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.BudgetPeriod
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.presentation.guide.GuideTarget
import com.youssefsolh.personalwallet.presentation.guide.guideTarget
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.CategoryDialog
import com.youssefsolh.personalwallet.presentation.ui.common.ChoiceChip
import com.youssefsolh.personalwallet.presentation.ui.common.DayPickerDialog
import com.youssefsolh.personalwallet.presentation.ui.common.FormButton
import com.youssefsolh.personalwallet.presentation.ui.common.FormPage
import com.youssefsolh.personalwallet.presentation.ui.common.GoOnWhenSaved
import com.youssefsolh.personalwallet.presentation.ui.common.PickerField
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.SwitchRow
import com.youssefsolh.personalwallet.presentation.ui.common.askBeforeLeaving
import com.youssefsolh.personalwallet.presentation.ui.common.categoryDisplayName
import com.youssefsolh.personalwallet.presentation.ui.common.displayName
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatPeriod

/** What the form for a budget can ask for. */
class EditBudgetActions(
    val onForAllSelected: (Boolean) -> Unit = {},
    val onCategorySelected: (Category) -> Unit = {},
    val onAmountChanged: (String) -> Unit = {},
    val onPeriodSelected: (BudgetPeriod) -> Unit = {},
    val onStartPicked: (pickerMillis: Long) -> Unit = {},
    val onCarriesOverChanged: (Boolean) -> Unit = {},
    val onSave: () -> Unit = {},
    val onDelete: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

/** Sets a new budget, or changes [budgetId] when one is given. */
@Composable
fun EditBudgetScreen(
    onNavigateBack: () -> Unit,
    onDeleted: () -> Unit,
    budgetId: String? = null,
    viewModel: EditBudgetViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val hasChanges by viewModel.hasChanges.collectAsStateWithLifecycle(initialValue = false)
    LaunchedEffect(budgetId) { viewModel.start(budgetId) }
    GoOnWhenSaved(state.isDone) { if (state.isDeleted) onDeleted() else onNavigateBack() }

    val actions = remember(viewModel) {
        EditBudgetActions(
            onForAllSelected = viewModel::onForAllSelected,
            onCategorySelected = viewModel::onCategorySelected,
            onAmountChanged = viewModel::onAmountChanged,
            onPeriodSelected = viewModel::onPeriodSelected,
            onStartPicked = viewModel::onStartPicked,
            onCarriesOverChanged = viewModel::onCarriesOverChanged,
            onSave = viewModel::save,
            onDelete = viewModel::delete,
            onMessageShown = viewModel::clearMessage
        )
    }
    EditBudgetContent(
        state = state.copy(isEditMode = budgetId != null),
        actions = actions,
        onNavigateBack = askBeforeLeaving(hasChanges, onNavigateBack)
    )
}

/** The form, drawn from state alone so it can be previewed and screenshot-tested. */
@Composable
fun EditBudgetContent(state: EditBudgetUiState, actions: EditBudgetActions, onNavigateBack: () -> Unit) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    var choosingCategory by rememberSaveable { mutableStateOf(false) }
    var choosingStart by rememberSaveable { mutableStateOf(false) }

    FormPage(
        title = stringResource(if (state.isEditMode) R.string.budget_edit else R.string.budget_add),
        onNavigateBack = onNavigateBack,
        button = FormButton(
            text = stringResource(if (state.isEditMode) R.string.action_save_changes else R.string.budget_add),
            onClick = actions.onSave,
            isBusy = state.isSaving || state.isDone,
            isSaved = state.isDone && !state.isDeleted,
            target = GuideTarget.SAVE_BUDGET
        ),
        messages = snackbarHostState,
        isLoading = state.isLoading,
        loadError = state.loadError,
        actions = {
            if (state.existing != null) {
                IconButton(onClick = actions.onDelete) {
                    Icon(painterResource(R.drawable.symbol_delete), contentDescription = stringResource(R.string.action_delete))
                }
            }
        }
    ) {
        val purpose = if (state.isForAllSpending) state.isForAllSpending else state.category?.id
        Column(
            modifier = Modifier.guideTarget(GuideTarget.BUDGET_PURPOSE, done = purpose),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) { Purpose(state, actions, onChooseCategory = { choosingCategory = true }) }
        AmountField(
            value = state.amount,
            onValueChange = actions.onAmountChanged,
            label = stringResource(state.period.limitLabelRes()),
            unit = state.unit,
            modifier = Modifier.guideTarget(GuideTarget.BUDGET_AMOUNT, done = state.amount.ifBlank { null }),
            error = state.amountError,
            imeAction = ImeAction.Done
        )
        PeriodChoice(state, actions, onChooseStart = { choosingStart = true })
        SwitchRow(
            title = stringResource(R.string.budget_carry_title),
            subtitle = stringResource(R.string.budget_carry_message),
            checked = state.carriesOver,
            onCheckedChange = actions.onCarriesOverChanged,
            modifier = Modifier.padding(vertical = 8.dp)
        )
    }

    if (choosingCategory) {
        CategoryDialog(
            categories = state.categories,
            selectedId = state.category?.id,
            onSelected = {
                choosingCategory = false
                actions.onCategorySelected(it)
            },
            onDismiss = { choosingCategory = false }
        )
    }
    if (choosingStart) {
        DayPickerDialog(initial = state.startDate, onPicked = actions.onStartPicked, onDismiss = { choosingStart = false })
    }
}

/** What the budget is for. That stays: another category gets a budget of its own. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Purpose(state: EditBudgetUiState, actions: EditBudgetActions, onChooseCategory: () -> Unit) {
    val existing = state.existing
    if (existing == null && state.canBeForAllSpending) {
        FlowRow(modifier = Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChip(
                selected = !state.isForAllSpending,
                onClick = { actions.onForAllSelected(false) },
                label = stringResource(R.string.budget_one_category)
            )
            ChoiceChip(
                selected = state.isForAllSpending,
                onClick = { actions.onForAllSelected(true) },
                label = stringResource(R.string.budget_all_spending)
            )
        }
    }
    if (existing != null || !state.isForAllSpending) {
        PickerField(
            label = stringResource(R.string.transaction_category_label),
            value = when {
                existing?.isForAllSpending == true -> stringResource(R.string.budget_all_spending)
                existing != null -> categoryDisplayName(existing.categoryId, state.category?.name)
                else -> state.category?.displayName()
            },
            placeholder = stringResource(R.string.transaction_category_select),
            onClick = onChooseCategory,
            enabled = existing == null,
            error = state.categoryError
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PeriodChoice(state: EditBudgetUiState, actions: EditBudgetActions, onChooseStart: () -> Unit) {
    SectionHeading(stringResource(R.string.budget_period_title), modifier = Modifier.padding(top = 8.dp))
    FlowRow(modifier = Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BudgetPeriod.entries.forEach { period ->
            ChoiceChip(
                selected = period == state.period,
                onClick = { actions.onPeriodSelected(period) },
                label = stringResource(period.labelRes())
            )
        }
    }
    if (state.period == BudgetPeriod.TWO_WEEKS) {
        PickerField(
            label = stringResource(R.string.budget_start_label),
            value = formatDate(state.startDate),
            placeholder = "",
            onClick = onChooseStart,
            trailingIcon = R.drawable.symbol_calendar_today
        )
    }
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    state.currentPeriod?.let { now ->
        Text(
            text = stringResource(R.string.budget_period_now, formatPeriod(LocalContext.current, now.start, now.end)),
            style = MaterialTheme.typography.bodyMedium,
            color = quiet
        )
    }
    if (state.period == BudgetPeriod.MONTH) {
        Text(
            text = stringResource(R.string.budget_period_month_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = quiet
        )
    }
}

@StringRes
private fun BudgetPeriod.labelRes(): Int = when (this) {
    BudgetPeriod.MONTH -> R.string.budget_period_month
    BudgetPeriod.WEEK -> R.string.budget_period_week
    BudgetPeriod.TWO_WEEKS -> R.string.budget_period_two_weeks
}

@StringRes
private fun BudgetPeriod.limitLabelRes(): Int = when (this) {
    BudgetPeriod.MONTH -> R.string.budget_amount_label
    BudgetPeriod.WEEK -> R.string.budget_limit_week
    BudgetPeriod.TWO_WEEKS -> R.string.budget_limit_two_weeks
}
