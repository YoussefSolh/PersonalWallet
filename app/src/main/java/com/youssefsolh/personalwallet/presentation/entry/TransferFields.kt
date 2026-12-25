package com.youssefsolh.personalwallet.presentation.entry

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.fee.FeeField
import com.youssefsolh.personalwallet.presentation.ui.common.SwitchRow
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.WalletDropdown
import com.youssefsolh.personalwallet.presentation.ui.common.WarningText
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.common.showsProblem
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionActions
import com.youssefsolh.personalwallet.presentation.viewmodel.AddTransactionUiState

/** What only a transfer has: both wallets, what arrives in the other one, and what it costs. */
@Composable
internal fun TransferFields(
    state: AddTransactionUiState,
    actions: AddTransactionActions,
    onAddWallet: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (state.otherWallets.isEmpty()) {
        SecondWalletMissing(state.destinationError, onAddWallet, modifier)
        return
    }
    val source = state.sourceWallet
    WalletDropdown(
        label = stringResource(R.string.transfer_from_label),
        selected = source,
        wallets = state.sourceWallets,
        onSelected = { actions.onWalletSelected(it, null) },
        modifier = modifier.fillMaxWidth(),
        selectedCard = state.debitCard,
        cards = state.debitCards,
        onCardSelected = actions.onWalletSelected
    )
    val available = state.available
    if (state.overdraws && source != null && available != null) {
        WarningText(stringResource(R.string.transfer_overdraw_warning, formatMoney(available, source.unit)))
    }
    WalletDropdown(
        label = stringResource(R.string.transfer_to_label),
        selected = state.destinationWallet,
        wallets = state.otherWallets,
        onSelected = actions.onDestinationSelected,
        modifier = modifier.fillMaxWidth(),
        error = state.destinationError
    )
    if (state.isBetweenCurrencies) {
        state.destinationWallet?.let { destination ->
            ReceivedField(
                text = state.received,
                onChanged = actions.onReceivedChanged,
                unit = destination.unit,
                expected = state.expectedToArrive,
                hasRate = state.hasRate,
                isTyped = state.receivedInput != null || state.receivedRate != null,
                modifier = modifier,
                keepsRecordedRate = state.keepsRecordedRate,
                error = state.receivedError,
                choices = state.arrivesAtBothRates,
                onDone = onSave
            )
        }
    }
    FeeField(state.fee, actions.onFeeChanged, wallet = source, modifier = modifier, error = state.feeError, onDone = onSave)
}

/** In place of the two wallets while there is only one. The form is as it was when the user comes back with another. */
@Composable
private fun SecondWalletMissing(error: UiText?, onAddWallet: () -> Unit, modifier: Modifier) {
    Column(modifier = modifier.showsProblem(error)) {
        Text(
            text = stringResource(R.string.transaction_no_other_wallets),
            // Red after trying to save without it
            color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
        )
        FilledTonalButton(onClick = onAddWallet, modifier = Modifier.padding(vertical = 8.dp)) {
            Text(stringResource(R.string.add_wallet_title))
        }
    }
}

/** Whether the money goes back one day. The last thing on the form, because it is seldom needed. */
@Composable
internal fun DebtSwitch(isDebt: Boolean, onToggled: (Boolean) -> Unit, modifier: Modifier = Modifier) = SwitchRow(
    title = stringResource(R.string.transfer_debt_title),
    subtitle = stringResource(R.string.transfer_debt_message),
    checked = isDebt,
    onCheckedChange = onToggled,
    modifier = modifier
)
