package com.youssefsolh.personalwallet.presentation.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.accounts.AccountFields
import com.youssefsolh.personalwallet.presentation.accounts.AccountForm
import com.youssefsolh.personalwallet.presentation.accounts.AccountKind
import com.youssefsolh.personalwallet.presentation.accounts.EverydaySwitch
import com.youssefsolh.personalwallet.presentation.accounts.KindChoice
import com.youssefsolh.personalwallet.presentation.accounts.QuietLine
import com.youssefsolh.personalwallet.presentation.cards.CardFields
import com.youssefsolh.personalwallet.presentation.cards.CardForm
import com.youssefsolh.personalwallet.presentation.cards.OnBillQuestion
import com.youssefsolh.personalwallet.presentation.guide.GuideTarget
import com.youssefsolh.personalwallet.presentation.guide.guideTarget
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.CurrencySection
import com.youssefsolh.personalwallet.presentation.ui.common.FORM_WIDTH
import com.youssefsolh.personalwallet.presentation.ui.common.FormButton
import com.youssefsolh.personalwallet.presentation.ui.common.FormPage
import com.youssefsolh.personalwallet.presentation.ui.common.FormTextField
import com.youssefsolh.personalwallet.presentation.ui.common.GoOnWhenSaved
import com.youssefsolh.personalwallet.presentation.ui.common.PickerField
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.SwitchRow
import com.youssefsolh.personalwallet.presentation.ui.common.WithCurrencyPicker
import com.youssefsolh.personalwallet.presentation.ui.common.askBeforeLeaving
import com.youssefsolh.personalwallet.presentation.ui.common.inTheMiddle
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
    /** A debit card is no wallet, so it has a form of its own. With the wallet that was one until now. */
    onAddDebitCard: (insteadOf: String?) -> Unit = {},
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
            onCardChanged = viewModel::onCardChanged,
            onAccountChanged = viewModel::onAccountChanged,
            onChooseKind = viewModel::onChooseKind,
            onKindChosen = { if (it == AccountKind.DEBIT_CARD) onAddDebitCard(walletId) else viewModel.onKindChosen(it) },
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
    onCardChanged: (CardForm) -> Unit = {},
    onAccountChanged: (AccountForm) -> Unit = {},
    onChooseKind: (isChoosing: Boolean) -> Unit = {},
    onKindChosen: (AccountKind) -> Unit = {}
) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, onMessageShown)

    // A new wallet has no form before its kind is known, so from there it goes back to where it came from
    val hasForm = state.isEditMode || state.kind != null
    val closesKinds = state.isChoosingKind && hasForm
    BackHandler(enabled = closesKinds) { onChooseKind(false) }
    FormPage(
        title = stringResource(
            when {
                state.isChoosingKind -> R.string.account_kind_title
                state.isEditMode -> R.string.edit_wallet_title
                else -> R.string.add_wallet_title
            }
        ),
        onNavigateBack = { if (closesKinds) onChooseKind(false) else onNavigateBack() },
        button = FormButton(
            text = stringResource(if (state.isEditMode) R.string.action_save_changes else R.string.add_wallet_submit),
            onClick = onSave,
            isBusy = state.isSaving || state.isSaved,
            isSaved = state.isSaved,
            target = GuideTarget.SAVE_WALLET
        ),
        messages = snackbarHostState,
        isLoading = state.isLoading,
        loadError = state.loadError,
        insteadOfForm = if (!state.isChoosingKind || state.isLoading) null else { modifier ->
            Box(
                modifier
                    .inTheMiddle(FORM_WIDTH)
                    .padding(16.dp)
                    .guideTarget(GuideTarget.WALLET_KIND)
            ) { KindChoice(state.kind, onKindChosen) }
        }
    ) {
        PickerField(
            label = stringResource(R.string.account_kind_label),
            value = state.kind?.let { stringResource(it.title) },
            placeholder = stringResource(R.string.account_kind_unknown),
            onClick = { onChooseKind(true) }
        )
        // Many call their debit card one
        if (state.kind == AccountKind.PREPAID_CARD) QuietLine(stringResource(R.string.account_prepaid_about))
        FormTextField(
            value = state.name,
            onValueChange = onNameChanged,
            label = stringResource(R.string.wallet_name_label),
            modifier = Modifier.guideTarget(GuideTarget.WALLET_NAME, done = state.name.ifBlank { null }),
            placeholder = stringResource(R.string.wallet_name_hint),
            error = state.nameError
        )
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
            modifier = Modifier.guideTarget(GuideTarget.WALLET_BALANCE, done = state.balance.ifBlank { null }),
            error = state.balanceError,
            allowNegative = true,
            // Locked is what has transactions. Without them this is simply what the wallet starts with
            hint = if (state.currencyLocked) stringResource(R.string.wallet_balance_adjust_hint) else null,
            imeAction = if (state.card.isCard || state.account.asksForLowBalance) ImeAction.Next else ImeAction.Done
        )
        if (state.card.isCard) {
            CardFields(state.card, state.selectedCurrency?.unit, onCardChanged)
            state.billBefore?.let { OnBillQuestion(state.card, it, state.selectedCurrency?.unit, onCardChanged) }
        } else {
            AccountFields(state.account, state.selectedCurrency?.unit, onAccountChanged)
        }
        CurrencySection(
            selected = state.selectedCurrency,
            onChoose = onChooseCurrency,
            new = state.newCurrency,
            defaultCode = state.defaultCurrencyCode,
            onRateChanged = onRateChanged,
            onFetchRate = onFetchRate,
            modifier = Modifier.guideTarget(GuideTarget.WALLET_CURRENCY),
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
        if (!state.card.isCard) EverydaySwitch(state.account, onAccountChanged)
    }
}
