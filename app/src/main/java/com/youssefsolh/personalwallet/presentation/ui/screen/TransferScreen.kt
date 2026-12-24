package com.youssefsolh.personalwallet.presentation.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.presentation.fee.FeeField
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.EmptyState
import com.youssefsolh.personalwallet.presentation.ui.common.FormButton
import com.youssefsolh.personalwallet.presentation.ui.common.FormPage
import com.youssefsolh.personalwallet.presentation.ui.common.FormTextField
import com.youssefsolh.personalwallet.presentation.ui.common.GoOnWhenSaved
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.WalletDropdown
import com.youssefsolh.personalwallet.presentation.ui.common.WarningText
import com.youssefsolh.personalwallet.presentation.ui.common.askBeforeLeaving
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.common.formatOpenly
import com.youssefsolh.personalwallet.presentation.viewmodel.TransferUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.TransferViewModel

/** What the transfer form can ask for. */
class TransferActions(
    val onFromSelected: (Wallet) -> Unit = {},
    val onToSelected: (Wallet) -> Unit = {},
    val onAmountChanged: (String) -> Unit = {},
    val onReceivedChanged: (String) -> Unit = {},
    val onFeeChanged: (String) -> Unit = {},
    val onDescriptionChanged: (String) -> Unit = {},
    val onDebtToggled: (Boolean) -> Unit = {},
    val onSave: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

/** Moves money between two wallets; [fromWalletId] is chosen as the source when given. */
@Composable
fun TransferScreen(
    fromWalletId: String? = null,
    onNavigateBack: () -> Unit,
    onAddWallet: () -> Unit,
    viewModel: TransferViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val hasChanges by viewModel.hasChanges.collectAsStateWithLifecycle(initialValue = false)

    LaunchedEffect(fromWalletId) { viewModel.start(fromWalletId) }
    GoOnWhenSaved(state.isSaved, onNavigateBack)

    val actions = remember(viewModel) {
        TransferActions(
            onFromSelected = viewModel::onFromWalletSelected,
            onToSelected = viewModel::onToWalletSelected,
            onAmountChanged = viewModel::onAmountChanged,
            onReceivedChanged = viewModel::onReceivedChanged,
            onFeeChanged = viewModel::onFeeChanged,
            onDescriptionChanged = viewModel::onDescriptionChanged,
            onDebtToggled = viewModel::onDebtToggled,
            onSave = viewModel::save,
            onMessageShown = viewModel::clearMessage
        )
    }
    TransferContent(
        state = state,
        actions = actions,
        onNavigateBack = askBeforeLeaving(hasChanges, onNavigateBack),
        onAddWallet = onAddWallet
    )
}

@Composable
fun TransferContent(
    state: TransferUiState,
    actions: TransferActions,
    onNavigateBack: () -> Unit,
    onAddWallet: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)

    FormPage(
        title = stringResource(R.string.transfer_title),
        onNavigateBack = onNavigateBack,
        button = FormButton(
            text = stringResource(R.string.transfer_submit),
            onClick = actions.onSave,
            isBusy = state.isSaving || state.isSaved
        ),
        messages = snackbarHostState,
        isLoading = state.isLoading,
        loadError = state.loadError,
        insteadOfForm = if (state.wallets.size < 2) {
            { modifier ->
                EmptyState(
                    icon = Icons.Default.SwapHoriz,
                    title = stringResource(R.string.transfer_need_two_wallets_title),
                    message = stringResource(R.string.transfer_need_two_wallets_message),
                    modifier = modifier,
                    action = { Button(onClick = onAddWallet) { Text(stringResource(R.string.add_wallet_title)) } }
                )
            }
        } else {
            null
        }
    ) { TransferForm(state, actions) }
}

@Composable
private fun TransferForm(state: TransferUiState, actions: TransferActions) {
    val from = state.fromWallet
    val to = state.toWallet
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        WalletDropdown(
            label = stringResource(R.string.transfer_from_label),
            selected = from,
            wallets = state.wallets,
            onSelected = actions.onFromSelected,
            modifier = Modifier.fillMaxWidth(),
            error = state.fromError
        )
        WalletDropdown(
            label = stringResource(R.string.transfer_to_label),
            selected = to,
            wallets = state.destinationChoices,
            onSelected = actions.onToSelected,
            modifier = Modifier.fillMaxWidth(),
            error = state.toError
        )

        AmountField(
            value = state.amount,
            onValueChange = actions.onAmountChanged,
            label = stringResource(R.string.transaction_amount_label),
            unit = from?.unit,
            error = state.amountError
        )
        if (state.overdraws && from != null) {
            WarningText(stringResource(R.string.transfer_overdraw_warning, formatMoney(from.balance, from.unit)))
        }

        // Between currencies: what arrived, which the user can correct when the real rate differed
        if (state.isCrossCurrency && to != null) {
            val converted = state.convertedAmount
            AmountField(
                value = state.received,
                onValueChange = actions.onReceivedChanged,
                label = stringResource(R.string.transfer_received_label),
                unit = to.unit,
                error = state.receivedError,
                hint = when {
                    converted == null -> stringResource(R.string.transfer_received_no_rate)
                    state.receivedInput != null ->
                        stringResource(R.string.transfer_received_rate, formatOpenly(converted, to.unit))
                    else -> stringResource(R.string.transfer_received_hint)
                }
            )
        }

        FeeField(state.fee, actions.onFeeChanged, wallet = from, error = state.feeError)

        FormTextField(
            value = state.description,
            onValueChange = actions.onDescriptionChanged,
            label = stringResource(
                if (state.isDebt) {
                    R.string.transaction_description_label
                } else {
                    R.string.transaction_description_optional_label
                }
            ),
            placeholder = stringResource(R.string.transfer_description_hint),
            error = state.descriptionError,
            imeAction = ImeAction.Done
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .toggleable(value = state.isDebt, role = Role.Switch, onValueChange = actions.onDebtToggled)
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.transfer_debt_title),
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text = stringResource(R.string.transfer_debt_message),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            // The whole row is the switch for screen readers and taps
            Switch(checked = state.isDebt, onCheckedChange = null)
        }
    }
}
