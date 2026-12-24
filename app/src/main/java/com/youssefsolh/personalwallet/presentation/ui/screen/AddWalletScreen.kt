package com.youssefsolh.personalwallet.presentation.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.CurrencyDropdown
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.FormTextField
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.SubmitButton
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.viewmodel.AddWalletUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.AddWalletViewModel

/** Creates a wallet, or edits [walletId] when one is given. */
@Composable
fun AddWalletScreen(
    walletId: String? = null,
    onNavigateBack: () -> Unit,
    viewModel: AddWalletViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnNavigateBack by rememberUpdatedState(onNavigateBack)

    LaunchedEffect(walletId) { viewModel.start(walletId) }
    LaunchedEffect(state.isSaved) {
        if (state.isSaved) currentOnNavigateBack()
    }

    // Until start() has run the state does not know it is an edit; show the right title from the first frame
    val shown = if (walletId != null && !state.isEditMode) state.copy(isEditMode = true, isLoading = true) else state
    AddWalletContent(
        state = shown,
        onNavigateBack = onNavigateBack,
        onNameChanged = viewModel::onNameChanged,
        onBalanceChanged = viewModel::onBalanceChanged,
        onCurrencySelected = viewModel::onCurrencySelected,
        onSave = viewModel::save,
        onMessageShown = viewModel::clearMessage
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddWalletContent(
    state: AddWalletUiState,
    onNavigateBack: () -> Unit,
    onNameChanged: (String) -> Unit,
    onBalanceChanged: (String) -> Unit,
    onCurrencySelected: (Currency) -> Unit,
    onSave: () -> Unit,
    onMessageShown: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, onMessageShown)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(stringResource(if (state.isEditMode) R.string.edit_wallet_title else R.string.add_wallet_title))
                },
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
                FormTextField(
                    value = state.name,
                    onValueChange = onNameChanged,
                    label = stringResource(R.string.wallet_name_label),
                    placeholder = stringResource(R.string.wallet_name_hint),
                    error = state.nameError
                )
                AmountField(
                    value = state.balance,
                    onValueChange = onBalanceChanged,
                    label = stringResource(
                        if (state.isEditMode) R.string.wallet_current_balance_label else R.string.wallet_starting_balance_label
                    ),
                    currencySymbol = state.selectedCurrency?.symbol.orEmpty(),
                    error = state.balanceError,
                    allowNegative = true,
                    hint = if (state.isEditMode) stringResource(R.string.wallet_balance_adjust_hint) else null,
                    imeAction = ImeAction.Done
                )
                CurrencyDropdown(
                    selectedCurrency = state.selectedCurrency,
                    currencies = state.currencies,
                    onCurrencySelected = onCurrencySelected,
                    label = stringResource(R.string.wallet_currency_label),
                    modifier = Modifier.fillMaxWidth(),
                    error = state.currencyError,
                    hint = if (state.currencyLocked) stringResource(R.string.wallet_currency_locked_hint) else null,
                    enabled = !state.currencyLocked
                )
                Spacer(Modifier.height(8.dp))
                SubmitButton(
                    text = stringResource(if (state.isEditMode) R.string.action_save_changes else R.string.add_wallet_submit),
                    onClick = onSave,
                    busy = state.isSaving || state.isSaved
                )
            }
        }
    }
}
