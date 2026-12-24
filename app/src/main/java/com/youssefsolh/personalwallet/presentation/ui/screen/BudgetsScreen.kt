package com.youssefsolh.personalwallet.presentation.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.BudgetStatus
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.presentation.ui.common.AddButton
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.CategoryAvatar
import com.youssefsolh.personalwallet.presentation.ui.common.CategoryDialog
import com.youssefsolh.personalwallet.presentation.ui.common.EmptyState
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.InlineError
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.PickerField
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.WithoutRateNote
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.categoryDisplayName
import com.youssefsolh.personalwallet.presentation.ui.common.displayName
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.common.formatPeriod
import com.youssefsolh.personalwallet.presentation.viewmodel.BudgetForm
import com.youssefsolh.personalwallet.presentation.viewmodel.BudgetsUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.BudgetsViewModel

/** What the budgets screen can ask for. */
class BudgetsActions(
    val onAdd: () -> Unit = {},
    val onEdit: (BudgetStatus) -> Unit = {},
    val onCategorySelected: (Category) -> Unit = {},
    val onAmountChanged: (String) -> Unit = {},
    val onSave: () -> Unit = {},
    val onDelete: () -> Unit = {},
    val onCloseForm: () -> Unit = {},
    val onRetry: () -> Unit = {}
)

@Composable
fun BudgetsScreen(onNavigateBack: () -> Unit, viewModel: BudgetsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }

    val actions = remember(viewModel) {
        BudgetsActions(
            onAdd = viewModel::startNew,
            onEdit = viewModel::startEdit,
            onCategorySelected = viewModel::onCategorySelected,
            onAmountChanged = viewModel::onAmountChanged,
            onSave = viewModel::save,
            onDelete = viewModel::delete,
            onCloseForm = viewModel::closeForm,
            onRetry = viewModel::refresh
        )
    }
    BudgetsContent(state = state, actions = actions, onNavigateBack = onNavigateBack)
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

            overview.budgets.isEmpty() -> EmptyState(
                icon = Icons.Default.Savings,
                title = stringResource(R.string.budgets_empty_title),
                message = stringResource(R.string.budgets_empty_message),
                modifier = Modifier.padding(padding)
            )

            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "month") {
                    val first = overview.budgets.first()
                    SectionHeading(formatPeriod(LocalContext.current, first.start, first.end))
                }
                items(overview.budgets, key = { it.budget.id }) { status ->
                    BudgetRow(status, overview.unit, onClick = { actions.onEdit(status) })
                }
                item(key = "without_rate") { WithoutRateNote(overview.withoutRate) }
            }
        }
    }

    state.form?.let { form ->
        BudgetFormDialog(
            form = form,
            categories = state.freeCategories,
            unit = overview?.unit,
            actions = actions
        )
    }
}

@Composable
private fun BudgetRow(status: BudgetStatus, unit: MoneyUnit, onClick: () -> Unit) {
    val color = if (status.isOver) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CategoryAvatar(icon = status.category?.icon ?: "💰", colorHex = status.category?.color, size = 40.dp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = categoryDisplayName(status.budget.categoryId, status.category?.name),
                    style = MaterialTheme.typography.bodyLarge
                )
                LinearProgressIndicator(
                    progress = { status.fraction.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        // The text below says the same in words
                        .clearAndSetSemantics { },
                    color = color,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    drawStopIndicator = {}
                )
                Text(
                    text = stringResource(
                        R.string.budget_spent_of,
                        formatMoney(status.spent, unit),
                        formatMoney(status.limit, unit)
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = if (status.isOver) {
                        stringResource(R.string.budget_over, formatMoney(status.remaining.negate(), unit))
                    } else {
                        stringResource(R.string.budget_left, formatMoney(status.remaining, unit))
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (status.isOver) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun BudgetFormDialog(
    form: BudgetForm,
    categories: List<Category>,
    unit: MoneyUnit?,
    actions: BudgetsActions
) {
    var choosingCategory by rememberSaveable { mutableStateOf(false) }
    val isNew = form.existing == null
    val category = form.category

    AlertDialog(
        onDismissRequest = { if (!form.isSaving) actions.onCloseForm() },
        title = { Text(stringResource(if (isNew) R.string.budget_add else R.string.budget_edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PickerField(
                    label = stringResource(R.string.transaction_category_label),
                    value = category?.displayName()
                        ?: form.existing?.let { categoryDisplayName(it.categoryId, null) },
                    placeholder = stringResource(R.string.transaction_category_select),
                    onClick = { choosingCategory = true },
                    // A budget is for one category; another category gets a budget of its own
                    enabled = isNew,
                    error = form.categoryError
                )
                AmountField(
                    value = form.amount,
                    onValueChange = actions.onAmountChanged,
                    label = stringResource(R.string.budget_amount_label),
                    unit = unit,
                    error = form.amountError,
                    imeAction = ImeAction.Done
                )
                form.saveError?.let { InlineError(it) }
            }
        },
        confirmButton = {
            TextButton(onClick = actions.onSave, enabled = !form.isSaving) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            Row {
                if (!isNew) {
                    TextButton(onClick = actions.onDelete, enabled = !form.isSaving) {
                        Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = actions.onCloseForm, enabled = !form.isSaving) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        }
    )

    if (choosingCategory) {
        CategoryDialog(
            categories = categories,
            selectedId = category?.id,
            onSelected = {
                choosingCategory = false
                actions.onCategorySelected(it)
            },
            onDismiss = { choosingCategory = false }
        )
    }
}
