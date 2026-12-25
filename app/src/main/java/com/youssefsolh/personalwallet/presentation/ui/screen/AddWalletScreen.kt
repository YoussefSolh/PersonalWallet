package com.youssefsolh.personalwallet.presentation.ui.screen

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.cards.CardChoice
import com.youssefsolh.personalwallet.presentation.cards.CardFields
import com.youssefsolh.personalwallet.presentation.cards.CardForm
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.CurrencySection
import com.youssefsolh.personalwallet.presentation.ui.common.FormButton
import com.youssefsolh.personalwallet.presentation.ui.common.FormPage
import com.youssefsolh.personalwallet.presentation.ui.common.FormTextField
import com.youssefsolh.personalwallet.presentation.ui.common.GoOnWhenSaved
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.SwitchRow
import com.youssefsolh.personalwallet.presentation.ui.common.WithCurrencyPicker
import com.youssefsolh.personalwallet.presentation.ui.common.askBeforeLeaving
import com.youssefsolh.personalwallet.presentation.viewmodel.AddWalletUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.AddWalletViewModel

/** Creates a wallet, or edits [walletId] when one is given. */
@Composable
fun AddWalletScreen(
    walletId: String? = null,
    onNavigateBack: () -> Unit,
    onAddOwnCurrency: () -> Unit = {},
    /** A currency that was added on the way, to be chosen now. */
    newCurrencyCode: String? = null,
    onNewCurrencyUsed: () -> Unit = {},
    viewModel: AddWalletViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val hasChanges by viewModel.hasChanges.collectAsStateWithLifecycle(initialValue = false)
    val currentOnNewCurrencyUsed by rememberUpdatedState(onNewCurrencyUsed)
    LaunchedEffect(walletId) { viewModel.start(walletId) }
    LaunchedEffect(newCurrencyCode) {
        if (newCurrencyCode != null) {
            viewModel.onCurrencyAdded(newCurrencyCode)
            currentOnNewCurrencyUsed()
        }
    }
    GoOnWhenSaved(state.isSaved, onNavigateBack)

    // Until start() has run the state does not know it is an edit; show the right title from the first frame
    val shown = if (walletId != null && !state.isEditMode) state.copy(isEditMode = true, isLoading = true) else state
    val leave = askBeforeLeaving(hasChanges, onNavigateBack)
    WithCurrencyPicker(
        inApp = state.currencies,
        selectedCode = state.currencyCode,
        onSelected = viewModel::onCurrencyChosen,
        onAddOwn = onAddOwnCurrency
    ) { openPicker ->
        AddWalletContent(
            state = shown,
            onNavigateBack = leave,
            onNameChanged = viewModel::onNameChanged,
            onBalanceChanged = viewModel::onBalanceChanged,
            onChooseCurrency = openPicker,
            onRateChanged = viewModel::onRateChanged,
            onFetchRate = viewModel::fetchRate,
            onInTotalChanged = viewModel::onInTotalChanged,
            onCardChosen = viewModel::onCardChosen,
            onCardChanged = viewModel::onCardChanged,
            onSave = viewModel::save,
            onMessageShown = viewModel::clearMessage
        )
    }
}

@Composable
fun AddWalletContent(
    state: AddWalletUiState,
    onNavigateBack: () -> Unit,
    onNameChanged: (String) -> Unit,
    onBalanceChanged: (String) -> Unit,
    onChooseCurrency: () -> Unit,
    onRateChanged: (String) -> Unit,
    onFetchRate: () -> Unit,
    onInTotalChanged: (Boolean) -> Unit,
    onSave: () -> Unit,
    onMessageShown: () -> Unit,
    onCardChosen: (isCard: Boolean) -> Unit = {},
    onCardChanged: (CardForm) -> Unit = {}
) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, onMessageShown)

    FormPage(
        title = stringResource(if (state.isEditMode) R.string.edit_wallet_title else R.string.add_wallet_title),
        onNavigateBack = onNavigateBack,
        button = FormButton(
            text = stringResource(if (state.isEditMode) R.string.action_save_changes else R.string.add_wallet_submit),
            onClick = onSave,
            isBusy = state.isSaving || state.isSaved
        ),
        messages = snackbarHostState,
        isLoading = state.isLoading,
        loadError = state.loadError
    ) {
        FormTextField(
            value = state.name,
            onValueChange = onNameChanged,
            label = stringResource(R.string.wallet_name_label),
            placeholder = stringResource(R.string.wallet_name_hint),
            error = state.nameError
        )
        CardChoice(state.card.isCard, onCardChosen)
        AmountField(
            value = state.balance,
            onValueChange = onBalanceChanged,
            label = stringResource(
                when {
                    state.card.isCard -> R.string.card_owed_now_label
                    state.isEditMode -> R.string.wallet_current_balance_label
                    else -> R.string.wallet_starting_balance_label
                }
            ),
            unit = state.selectedCurrency?.unit,
            error = state.balanceError,
            allowNegative = true,
            // Locked is what has transactions. Without them this is simply what the wallet starts with
            hint = if (state.currencyLocked) stringResource(R.string.wallet_balance_adjust_hint) else null,
            imeAction = if (state.card.isCard) ImeAction.Next else ImeAction.Done
        )
        if (state.card.isCard) CardFields(state.card, state.selectedCurrency?.unit, onCardChanged)
        CurrencySection(
            selected = state.selectedCurrency,
            onChoose = onChooseCurrency,
            new = state.newCurrency,
            defaultCode = state.defaultCurrencyCode,
            onRateChanged = onRateChanged,
            onFetchRate = onFetchRate,
            error = state.currencyError,
            hint = when {
                state.currencyLocked -> stringResource(R.string.wallet_currency_locked_hint)
                state.newCurrency == null && state.selectedCurrency?.hasRate == false ->
                    stringResource(R.string.currency_rate_missing)
                else -> null
            },
            enabled = !state.currencyLocked,
            currencies = state.currencies
        )
        SwitchRow(
            title = stringResource(R.string.wallet_in_total_title),
            subtitle = stringResource(R.string.wallet_in_total_message),
            checked = state.isInTotal,
            onCheckedChange = onInTotalChanged
        )
    }
}
