package com.youssefsolh.personalwallet.presentation.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.presentation.people.NameSuggestions
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.CurrencySection
import com.youssefsolh.personalwallet.presentation.ui.common.DayPickerDialog
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.FormTextField
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.PickerField
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.SubmitButton
import com.youssefsolh.personalwallet.presentation.ui.common.WalletDropdown
import com.youssefsolh.personalwallet.presentation.ui.common.WithCurrencyPicker
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.viewmodel.EditPersonDebtUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.EditPersonDebtViewModel

/** What the form for a debt with a person can ask for. */
class EditPersonDebtActions(
    val onDirectionSelected: (DebtDirection) -> Unit = {},
    val onPersonChanged: (String) -> Unit = {},
    val onAmountChanged: (String) -> Unit = {},
    val onWalletSelected: (Wallet?) -> Unit = {},
    val onRateChanged: (String) -> Unit = {},
    val onFetchRate: () -> Unit = {},
    val onDescriptionChanged: (String) -> Unit = {},
    val onDatePicked: (pickerMillis: Long) -> Unit = {},
    val onDueDatePicked: (pickerMillis: Long?) -> Unit = {},
    val onSave: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

/** Records a debt with a person, or edits [debtId] when one is given. */
@Composable
fun EditPersonDebtScreen(
    onNavigateBack: () -> Unit,
    debtId: String? = null,
    /** The name a new debt starts with. */
    person: String? = null,
    onAddOwnCurrency: () -> Unit = {},
    /** A currency that was added on the way, to be chosen now. */
    newCurrencyCode: String? = null,
    onNewCurrencyUsed: () -> Unit = {},
    viewModel: EditPersonDebtViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnNavigateBack by rememberUpdatedState(onNavigateBack)
    val currentOnNewCurrencyUsed by rememberUpdatedState(onNewCurrencyUsed)
    LaunchedEffect(debtId) { viewModel.start(debtId, person) }
    LaunchedEffect(newCurrencyCode) {
        if (newCurrencyCode != null) {
            viewModel.onCurrencyAdded(newCurrencyCode)
            currentOnNewCurrencyUsed()
        }
    }
    LaunchedEffect(state.isSaved) {
        if (state.isSaved) currentOnNavigateBack()
    }

    val actions = remember(viewModel) {
        EditPersonDebtActions(
            onDirectionSelected = viewModel::onDirectionSelected,
            onPersonChanged = viewModel::onPersonChanged,
            onAmountChanged = viewModel::onAmountChanged,
            onWalletSelected = viewModel::onWalletSelected,
            onRateChanged = viewModel::onRateChanged,
            onFetchRate = viewModel::fetchRate,
            onDescriptionChanged = viewModel::onDescriptionChanged,
            onDatePicked = viewModel::onDatePicked,
            onDueDatePicked = viewModel::onDueDatePicked,
            onSave = viewModel::save,
            onMessageShown = viewModel::clearMessage
        )
    }
    WithCurrencyPicker(
        inApp = state.currencies,
        selectedCode = state.currencyCode,
        onSelected = viewModel::onCurrencyChosen,
        onAddOwn = onAddOwnCurrency
    ) { openPicker ->
        EditPersonDebtContent(
            state = state.copy(isEditMode = debtId != null),
            actions = actions,
            onNavigateBack = onNavigateBack,
            onChooseCurrency = openPicker
        )
    }
}

/** The form, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditPersonDebtContent(
    state: EditPersonDebtUiState,
    actions: EditPersonDebtActions,
    onNavigateBack: () -> Unit,
    onChooseCurrency: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    var choosingDate by rememberSaveable { mutableStateOf(false) }
    var choosingDueDate by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (state.isEditMode) R.string.debt_edit else R.string.debt_add)) },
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
                if (!state.isEditMode) DirectionSelector(state.direction, actions.onDirectionSelected)
                FormTextField(
                    value = state.person,
                    onValueChange = actions.onPersonChanged,
                    label = stringResource(R.string.debt_person_label),
                    error = state.personError
                )
                NameSuggestions(known = state.knownPeople, typed = state.person, onChosen = actions.onPersonChanged)
                if (!state.isEditMode) MoneyFields(state, actions, onChooseCurrency)
                FormTextField(
                    value = state.description,
                    onValueChange = actions.onDescriptionChanged,
                    label = stringResource(R.string.transaction_description_optional_label),
                    placeholder = stringResource(R.string.debt_description_hint),
                    error = state.descriptionError,
                    imeAction = ImeAction.Done
                )
                if (!state.isEditMode) {
                    PickerField(
                        label = stringResource(R.string.transaction_date_label),
                        value = formatDate(state.date),
                        placeholder = "",
                        onClick = { choosingDate = true },
                        trailingIcon = Icons.Default.CalendarToday
                    )
                }
                PickerField(
                    label = stringResource(R.string.debt_due_label),
                    value = state.dueDate?.let { formatDate(it) },
                    placeholder = stringResource(R.string.debt_due_none),
                    onClick = { choosingDueDate = true },
                    trailingIcon = Icons.Default.CalendarToday
                )
                if (state.dueDate != null) {
                    TextButton(onClick = { actions.onDueDatePicked(null) }) {
                        Text(stringResource(R.string.debt_due_remove))
                    }
                }
                SubmitButton(
                    text = stringResource(if (state.isEditMode) R.string.action_save_changes else R.string.debt_submit),
                    onClick = actions.onSave,
                    busy = state.isSaving || state.isSaved
                )
            }
        }
    }

    if (choosingDate) {
        DayPickerDialog(initial = state.date, onPicked = actions.onDatePicked, onDismiss = { choosingDate = false })
    }
    if (choosingDueDate) {
        DayPickerDialog(
            initial = state.dueDate ?: state.date,
            onPicked = { actions.onDueDatePicked(it) },
            onDismiss = { choosingDueDate = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DirectionSelector(selected: DebtDirection, onSelected: (DebtDirection) -> Unit) {
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        DebtDirection.entries.forEachIndexed { index, direction ->
            SegmentedButton(
                selected = selected == direction,
                onClick = { onSelected(direction) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = DebtDirection.entries.size)
            ) {
                Text(
                    stringResource(
                        if (direction == DebtDirection.LENT) R.string.debt_direction_lent else R.string.debt_direction_borrowed
                    )
                )
            }
        }
    }
}

@Composable
private fun MoneyFields(state: EditPersonDebtUiState, actions: EditPersonDebtActions, onChooseCurrency: () -> Unit) {
    AmountField(
        value = state.amount,
        onValueChange = actions.onAmountChanged,
        label = stringResource(R.string.transaction_amount_label),
        unit = state.unit,
        error = state.amountError
    )
    WalletDropdown(
        label = stringResource(
            if (state.direction == DebtDirection.LENT) R.string.transfer_from_label else R.string.transfer_to_label
        ),
        selected = state.wallet,
        wallets = state.wallets,
        onSelected = { actions.onWalletSelected(it) },
        noneLabel = stringResource(R.string.debt_no_wallet),
        onNoneSelected = { actions.onWalletSelected(null) },
        modifier = Modifier.fillMaxWidth()
    )
    if (state.wallet == null) {
        CurrencySection(
            selected = state.currency,
            onChoose = onChooseCurrency,
            new = state.newCurrency,
            defaultCode = state.defaultCurrencyCode,
            onRateChanged = actions.onRateChanged,
            onFetchRate = actions.onFetchRate,
            error = state.currencyError
        )
    }
}
