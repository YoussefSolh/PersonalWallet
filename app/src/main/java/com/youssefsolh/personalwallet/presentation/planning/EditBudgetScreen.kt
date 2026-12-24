package com.youssefsolh.personalwallet.presentation.planning

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.BudgetPeriod
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.CategoryDialog
import com.youssefsolh.personalwallet.presentation.ui.common.ChoiceChip
import com.youssefsolh.personalwallet.presentation.ui.common.ConfirmDialog
import com.youssefsolh.personalwallet.presentation.ui.common.DayPickerDialog
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.PickerField
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.SubmitButton
import com.youssefsolh.personalwallet.presentation.ui.common.SwitchRow
import com.youssefsolh.personalwallet.presentation.ui.common.asString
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
    budgetId: String? = null,
    viewModel: EditBudgetViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnNavigateBack by rememberUpdatedState(onNavigateBack)
    LaunchedEffect(budgetId) { viewModel.start(budgetId) }
    LaunchedEffect(state.isDone) {
        if (state.isDone) currentOnNavigateBack()
    }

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
    EditBudgetContent(state = state.copy(isEditMode = budgetId != null), actions = actions, onNavigateBack = onNavigateBack)
}

/** The form, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditBudgetContent(state: EditBudgetUiState, actions: EditBudgetActions, onNavigateBack: () -> Unit) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    var choosingCategory by rememberSaveable { mutableStateOf(false) }
    var choosingStart by rememberSaveable { mutableStateOf(false) }
    var confirmingDelete by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (state.isEditMode) R.string.budget_edit else R.string.budget_add)) },
                navigationIcon = { BackButton(onNavigateBack) },
                actions = {
                    if (state.existing != null) {
                        IconButton(onClick = { confirmingDelete = true }) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_delete))
                        }
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        when {
            state.loadError != null -> ErrorState(message = state.loadError.asString(), modifier = Modifier.padding(padding))

            state.isLoading -> LoadingState(Modifier.padding(padding))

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
                Purpose(state, actions, onChooseCategory = { choosingCategory = true })
                AmountField(
                    value = state.amount,
                    onValueChange = actions.onAmountChanged,
                    label = stringResource(state.period.limitLabelRes()),
                    currencySymbol = state.currencySymbol,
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
                SubmitButton(
                    text = stringResource(if (state.isEditMode) R.string.action_save_changes else R.string.budget_add),
                    onClick = actions.onSave,
                    busy = state.isSaving || state.isDone
                )
            }
        }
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
    if (confirmingDelete) {
        ConfirmDialog(
            title = stringResource(R.string.budget_delete_title),
            message = stringResource(R.string.budget_delete_message),
            confirmLabel = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = {
                confirmingDelete = false
                actions.onDelete()
            },
            onDismiss = { confirmingDelete = false }
        )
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
            trailingIcon = Icons.Default.CalendarToday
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
