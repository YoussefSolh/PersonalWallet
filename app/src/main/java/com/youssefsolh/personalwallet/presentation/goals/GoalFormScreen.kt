package com.youssefsolh.personalwallet.presentation.goals

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.CurrencySection
import com.youssefsolh.personalwallet.presentation.ui.common.DayPickerDialog
import com.youssefsolh.personalwallet.presentation.ui.common.FormButton
import com.youssefsolh.personalwallet.presentation.ui.common.FormPage
import com.youssefsolh.personalwallet.presentation.ui.common.FormTextField
import com.youssefsolh.personalwallet.presentation.ui.common.GoOnWhenSaved
import com.youssefsolh.personalwallet.presentation.ui.common.PickerField
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.WithCurrencyPicker
import com.youssefsolh.personalwallet.presentation.ui.common.askBeforeLeaving
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatOpenly
import com.youssefsolh.personalwallet.presentation.ui.icons.ChooseIconButton
import com.youssefsolh.personalwallet.presentation.ui.icons.IconPage

/** What the form of a goal can ask for. */
class GoalFormActions(
    val onSymbolChosen: (String) -> Unit = {},
    val onNameChanged: (String) -> Unit = {},
    val onTargetChanged: (String) -> Unit = {},
    val onRateChanged: (String) -> Unit = {},
    val onFetchRate: () -> Unit = {},
    val onDatePicked: (pickerMillis: Long?) -> Unit = {},
    val onAlreadySavedChanged: (String) -> Unit = {},
    val onSave: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

/** Creates a savings goal, or edits [goalId] when one is given. */
@Composable
fun GoalFormScreen(
    onNavigateBack: () -> Unit,
    onSaved: (goalId: String) -> Unit,
    goalId: String? = null,
    onAddOwnCurrency: () -> Unit = {},
    /** A currency that was added on the way, to be chosen now. */
    newCurrencyCode: String? = null,
    onNewCurrencyUsed: () -> Unit = {},
    viewModel: GoalFormViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val hasChanges by viewModel.hasChanges.collectAsStateWithLifecycle(initialValue = false)
    val currentOnNewCurrencyUsed by rememberUpdatedState(onNewCurrencyUsed)
    LaunchedEffect(goalId) { viewModel.start(goalId) }
    LaunchedEffect(newCurrencyCode) {
        if (newCurrencyCode != null) {
            viewModel.onCurrencyAdded(newCurrencyCode)
            currentOnNewCurrencyUsed()
        }
    }
    GoOnWhenSaved(state.savedId != null) { state.savedId?.let(onSaved) }

    val actions = remember(viewModel) {
        GoalFormActions(
            onSymbolChosen = viewModel::onSymbolChosen,
            onNameChanged = viewModel::onNameChanged,
            onTargetChanged = viewModel::onTargetChanged,
            onRateChanged = viewModel::onRateChanged,
            onFetchRate = viewModel::fetchRate,
            onDatePicked = viewModel::onDatePicked,
            onAlreadySavedChanged = viewModel::onAlreadySavedChanged,
            onSave = viewModel::save,
            onMessageShown = viewModel::clearMessage
        )
    }
    // Until start() has run the state does not know it is an edit; show the right title from the first frame
    val shown = if (goalId != null && !state.isEditMode) state.copy(isEditMode = true, isLoading = true) else state
    val leave = askBeforeLeaving(hasChanges, onNavigateBack)
    WithCurrencyPicker(
        inApp = state.currencies,
        selectedCode = state.currencyCode,
        onSelected = viewModel::onCurrencyChosen,
        onAddOwn = onAddOwnCurrency
    ) { openPicker ->
        GoalFormContent(state = shown, actions = actions, onChooseCurrency = openPicker, onNavigateBack = leave)
    }
}

/** The form, drawn from state alone so it can be previewed and screenshot-tested. */
@Composable
fun GoalFormContent(
    state: GoalFormUiState,
    actions: GoalFormActions,
    onChooseCurrency: () -> Unit,
    onNavigateBack: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    var isChoosingSymbol by rememberSaveable { mutableStateOf(false) }
    var isChoosingDate by rememberSaveable { mutableStateOf(false) }

    if (isChoosingSymbol) {
        IconPage(
            selected = state.symbol,
            onChosen = {
                isChoosingSymbol = false
                actions.onSymbolChosen(it)
            },
            onClose = { isChoosingSymbol = false }
        )
        return
    }

    FormPage(
        title = stringResource(if (state.isEditMode) R.string.goal_edit else R.string.goal_add),
        onNavigateBack = onNavigateBack,
        button = FormButton(
            text = stringResource(if (state.isEditMode) R.string.action_save_changes else R.string.goal_submit),
            onClick = actions.onSave,
            isBusy = state.isSaving || state.savedId != null
        ),
        messages = snackbarHostState,
        isLoading = state.isLoading,
        loadError = state.loadError
    ) {
        ChooseIconButton(
            icon = state.symbol,
            colorHex = null,
            onClick = { isChoosingSymbol = true },
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
        FormTextField(
            value = state.name,
            onValueChange = actions.onNameChanged,
            label = stringResource(R.string.goal_name_label),
            placeholder = stringResource(R.string.goal_name_hint),
            error = state.nameError
        )
        AmountField(
            value = state.target,
            onValueChange = actions.onTargetChanged,
            label = stringResource(R.string.goal_target_label),
            unit = state.currency?.unit,
            error = state.targetError
        )
        CurrencySection(
            selected = state.currency,
            onChoose = onChooseCurrency,
            new = state.newCurrency,
            defaultCode = state.defaultCurrencyCode,
            onRateChanged = actions.onRateChanged,
            onFetchRate = actions.onFetchRate,
            error = state.currencyError,
            hint = when {
                state.isCurrencyLocked -> stringResource(R.string.goal_currency_locked)
                state.newCurrency == null && state.currency?.hasRate == false ->
                    stringResource(R.string.goal_currency_no_rate)
                else -> null
            },
            enabled = !state.isCurrencyLocked,
            currencies = state.currencies
        )
        PickerField(
            label = stringResource(R.string.goal_date_label),
            value = state.date?.let { formatDate(it) },
            placeholder = stringResource(R.string.goal_date_none),
            onClick = { isChoosingDate = true },
            error = state.dateError,
            trailingIcon = R.drawable.symbol_calendar_today
        )
        PreviewText(state)
        if (state.date != null) {
            TextButton(onClick = { actions.onDatePicked(null) }) {
                Text(stringResource(R.string.goal_date_remove))
            }
        }
        AmountField(
            value = state.alreadySaved,
            onValueChange = actions.onAlreadySavedChanged,
            label = stringResource(R.string.goal_start_label),
            unit = state.currency?.unit,
            error = state.alreadySavedError,
            hint = stringResource(R.string.goal_start_hint),
            onDone = onSave
        )
    }

    if (isChoosingDate) {
        DayPickerDialog(
            initial = state.date ?: System.currentTimeMillis(),
            onPicked = { actions.onDatePicked(it) },
            onDismiss = { isChoosingDate = false }
        )
    }
}

/** What the amount and the date come to for each month, while they are being filled in. */
@Composable
private fun PreviewText(state: GoalFormUiState) {
    val plan = state.preview ?: return
    val currency = state.currency ?: return
    Text(
        text = planText(plan, missing = plan.part, date = state.date ?: return) { formatOpenly(it, currency.unit) },
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .semantics { liveRegion = LiveRegionMode.Polite }
    )
}
