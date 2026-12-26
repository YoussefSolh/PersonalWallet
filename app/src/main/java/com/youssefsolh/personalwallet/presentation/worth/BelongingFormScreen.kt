package com.youssefsolh.personalwallet.presentation.worth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.BelongingKind
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.ChoiceChip
import com.youssefsolh.personalwallet.presentation.ui.common.CurrencySection
import com.youssefsolh.personalwallet.presentation.ui.common.FormButton
import com.youssefsolh.personalwallet.presentation.ui.common.FormPage
import com.youssefsolh.personalwallet.presentation.ui.common.FormTextField
import com.youssefsolh.personalwallet.presentation.ui.common.GoOnWhenSaved
import com.youssefsolh.personalwallet.presentation.ui.common.NumberField
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.WithCurrencyPicker
import com.youssefsolh.personalwallet.presentation.ui.common.askBeforeLeaving

/** What the form of a thing can ask for. */
class BelongingFormActions(
    val onNameChanged: (String) -> Unit = {},
    val onKindChanged: (BelongingKind) -> Unit = {},
    val onValueChanged: (String) -> Unit = {},
    val onQuantityChanged: (String) -> Unit = {},
    val onUnitChanged: (String) -> Unit = {},
    val onNoteChanged: (String) -> Unit = {},
    val onExchangeRateChanged: (String) -> Unit = {},
    val onFetchExchangeRate: () -> Unit = {},
    val onSave: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

/** Adds something the user owns, or edits [belongingId] when one is given. */
@Composable
fun BelongingFormScreen(
    onNavigateBack: () -> Unit,
    belongingId: String? = null,
    /** What a new one is called and which currency it is in, as far as that is known. */
    name: String? = null,
    currency: String? = null,
    onAddOwnCurrency: () -> Unit = {},
    /** A currency that was added on the way, to be chosen now. */
    newCurrencyCode: String? = null,
    onNewCurrencyUsed: () -> Unit = {},
    viewModel: BelongingFormViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val hasChanges by viewModel.hasChanges.collectAsStateWithLifecycle(initialValue = false)
    val currentOnNewCurrencyUsed by rememberUpdatedState(onNewCurrencyUsed)
    LaunchedEffect(belongingId) { viewModel.start(belongingId, name, currency) }
    LaunchedEffect(newCurrencyCode, state.isLoading) {
        if (newCurrencyCode != null && !state.isLoading) {
            viewModel.onCurrencyAdded(newCurrencyCode)
            currentOnNewCurrencyUsed()
        }
    }
    GoOnWhenSaved(state.isSaved, onNavigateBack)
    val actions = remember(viewModel) {
        BelongingFormActions(
            onNameChanged = viewModel::onNameChanged,
            onKindChanged = viewModel::onKindChanged,
            onValueChanged = viewModel::onValueChanged,
            onQuantityChanged = viewModel::onQuantityChanged,
            onUnitChanged = viewModel::onUnitChanged,
            onNoteChanged = viewModel::onNoteChanged,
            onExchangeRateChanged = viewModel::onExchangeRateChanged,
            onFetchExchangeRate = viewModel::fetchExchangeRate,
            onSave = viewModel::save,
            onMessageShown = viewModel::clearMessage
        )
    }
    val leave = askBeforeLeaving(hasChanges, onNavigateBack)
    WithCurrencyPicker(
        inApp = state.currency.currencies,
        selectedCode = state.currency.code,
        onSelected = viewModel::onCurrencyChosen,
        onAddOwn = onAddOwnCurrency
    ) { openPicker ->
        BelongingFormContent(if (belongingId != null) state.copy(isEditMode = true) else state, actions, onChooseCurrency = openPicker, onNavigateBack = leave)
    }
}

/** The form, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BelongingFormContent(state: BelongingFormUiState, actions: BelongingFormActions, onChooseCurrency: () -> Unit, onNavigateBack: () -> Unit) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    FormPage(
        title = stringResource(if (state.isEditMode) R.string.worth_edit else R.string.worth_add),
        onNavigateBack = onNavigateBack,
        button = FormButton(
            text = stringResource(if (state.isEditMode) R.string.action_save_changes else R.string.action_save),
            onClick = actions.onSave,
            isBusy = state.isSaving || state.isSaved
        ),
        messages = snackbarHostState,
        isLoading = state.isLoading,
        loadError = state.loadError
    ) {
        FormTextField(
            value = state.name,
            onValueChange = actions.onNameChanged,
            label = stringResource(R.string.worth_name_label),
            placeholder = stringResource(R.string.worth_name_hint),
            error = state.nameError
        )
        FlowRow(modifier = Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BelongingKind.entries.forEach { kind ->
                ChoiceChip(selected = kind == state.kind, onClick = { actions.onKindChanged(kind) }, label = stringResource(kind.labelRes))
            }
        }
        if (!state.isEditMode) {
            AmountField(
                value = state.value,
                onValueChange = actions.onValueChanged,
                label = stringResource(R.string.worth_value_label),
                unit = state.currency.currency?.unit,
                error = state.valueError,
                hint = stringResource(R.string.worth_value_hint)
            )
            CurrencySection(
                selected = state.currency.currency,
                onChoose = onChooseCurrency,
                new = state.currency.new,
                defaultCode = state.currency.defaultCode,
                onRateChanged = actions.onExchangeRateChanged,
                onFetchRate = actions.onFetchExchangeRate,
                error = state.currency.error,
                currencies = state.currency.currencies
            )
        }
        NumberField(
            value = state.quantity,
            onValueChange = actions.onQuantityChanged,
            label = stringResource(R.string.worth_quantity_label),
            error = state.quantityError
        )
        if (state.quantity.isNotBlank()) {
            FormTextField(
                value = state.unitName,
                onValueChange = actions.onUnitChanged,
                label = stringResource(R.string.worth_unit_label),
                placeholder = stringResource(R.string.worth_unit_hint)
            )
        }
        FormTextField(value = state.note, onValueChange = actions.onNoteChanged, label = stringResource(R.string.worth_note_label), onDone = onSave)
    }
}

internal val BelongingKind.labelRes: Int
    get() = when (this) {
        BelongingKind.GOLD -> R.string.worth_thing_gold
        BelongingKind.CAR -> R.string.worth_thing_car
        BelongingKind.PROPERTY -> R.string.worth_thing_property
        BelongingKind.INVESTMENT -> R.string.worth_thing_investment
        BelongingKind.OTHER -> R.string.worth_thing_other
    }
