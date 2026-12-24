package com.youssefsolh.personalwallet.presentation.goals

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.CategoryAvatar
import com.youssefsolh.personalwallet.presentation.ui.common.CurrencySection
import com.youssefsolh.personalwallet.presentation.ui.common.DayPickerDialog
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.FormTextField
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.PickerField
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.SubmitButton
import com.youssefsolh.personalwallet.presentation.ui.common.WithCurrencyPicker
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatOpenly

/** What the form of a goal can ask for. */
class GoalFormActions(
    val onSymbolChosen: (String) -> Unit = {},
    val onSymbolTyped: (String) -> Unit = {},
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
    val currentOnSaved by rememberUpdatedState(onSaved)
    val currentOnNewCurrencyUsed by rememberUpdatedState(onNewCurrencyUsed)
    LaunchedEffect(goalId) { viewModel.start(goalId) }
    LaunchedEffect(newCurrencyCode) {
        if (newCurrencyCode != null) {
            viewModel.onCurrencyAdded(newCurrencyCode)
            currentOnNewCurrencyUsed()
        }
    }
    LaunchedEffect(state.savedId) { state.savedId?.let(currentOnSaved) }

    val actions = remember(viewModel) {
        GoalFormActions(
            onSymbolChosen = viewModel::onSymbolChosen,
            onSymbolTyped = viewModel::onSymbolTyped,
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
    WithCurrencyPicker(
        inApp = state.currencies,
        selectedCode = state.currencyCode,
        onSelected = viewModel::onCurrencyChosen,
        onAddOwn = onAddOwnCurrency
    ) { openPicker ->
        GoalFormContent(state = shown, actions = actions, onChooseCurrency = openPicker, onNavigateBack = onNavigateBack)
    }
}

/** The form, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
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

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (state.isEditMode) R.string.goal_edit else R.string.goal_add)) },
                navigationIcon = { BackButton(onNavigateBack) }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        when {
            state.loadError != null -> ErrorState(
                message = state.loadError.asString(),
                modifier = Modifier.padding(padding)
            )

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
                SymbolButton(
                    symbol = state.symbol,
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
                    enabled = !state.isCurrencyLocked
                )
                PickerField(
                    label = stringResource(R.string.goal_date_label),
                    value = state.date?.let { formatDate(it) },
                    placeholder = stringResource(R.string.goal_date_none),
                    onClick = { isChoosingDate = true },
                    error = state.dateError,
                    trailingIcon = Icons.Default.CalendarToday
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
                    imeAction = ImeAction.Done
                )
                SubmitButton(
                    text = stringResource(if (state.isEditMode) R.string.action_save_changes else R.string.goal_submit),
                    onClick = actions.onSave,
                    busy = state.isSaving || state.savedId != null
                )
            }
        }
    }

    if (isChoosingSymbol) {
        SymbolDialog(state.symbol, actions, onDismiss = { isChoosingSymbol = false })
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

/** The symbol as it will show in lists. A tap opens the choice. */
@Composable
private fun SymbolButton(symbol: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        CategoryAvatar(icon = symbol, colorHex = null, size = 72.dp)
        Text(
            text = stringResource(R.string.goal_symbol_choose),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun SymbolDialog(selected: String, actions: GoalFormActions, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.goal_symbol_choose)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FormTextField(
                    // The field always holds the one that is chosen, so typing another one replaces it
                    value = selected,
                    onValueChange = actions.onSymbolTyped,
                    label = stringResource(R.string.goal_symbol_own),
                    imeAction = ImeAction.Done
                )
                LazyVerticalGrid(columns = GridCells.Adaptive(48.dp), modifier = Modifier.heightIn(max = 320.dp)) {
                    items(SYMBOLS) { symbol ->
                        val isSelected = symbol == selected
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(MaterialTheme.shapes.small)
                                .background(if (isSelected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                                .selectable(selected = isSelected, role = Role.RadioButton) {
                                    actions.onSymbolChosen(symbol)
                                    onDismiss()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            // Sized like the box around it, so that a large font setting does not cut it off
                            Text(text = symbol, fontSize = with(LocalDensity.current) { 24.dp.toSp() })
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_done)) }
        }
    )
}

/** What people save for. All of them are known to the oldest Android the app runs on. */
private val SYMBOLS = listOf(
    "🎯", "🏖️", "✈️", "🏕️", "🗺️", "🎉", "🎁", "🎄", "🕋", "🐑", "🎓", "📚",
    "🏠", "🔑", "🛋️", "🔧", "🚗", "🏍️", "🚲", "⛽", "💻", "📱", "📷", "🎮",
    "🎸", "⚽", "👗", "💍", "👶", "🐶", "🏥", "☔", "🏦", "💰", "🌱", "⭐"
)
