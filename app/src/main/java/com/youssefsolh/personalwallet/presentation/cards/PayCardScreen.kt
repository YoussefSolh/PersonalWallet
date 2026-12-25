package com.youssefsolh.personalwallet.presentation.cards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material3.Button
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.util.isCard
import com.youssefsolh.personalwallet.presentation.goals.GoalReceivedField
import com.youssefsolh.personalwallet.presentation.goals.money
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.ChoiceChip
import com.youssefsolh.personalwallet.presentation.ui.common.DayPickerDialog
import com.youssefsolh.personalwallet.presentation.ui.common.EmptyState
import com.youssefsolh.personalwallet.presentation.ui.common.FormButton
import com.youssefsolh.personalwallet.presentation.ui.common.FormPage
import com.youssefsolh.personalwallet.presentation.ui.common.GoOnWhenSaved
import com.youssefsolh.personalwallet.presentation.ui.common.PickerField
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.WalletDropdown
import com.youssefsolh.personalwallet.presentation.ui.common.WarningText
import com.youssefsolh.personalwallet.presentation.ui.common.askBeforeLeaving
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate

/** What the form for paying a card can ask for. */
class PayCardActions(
    val onPaymentChosen: (CardPayment) -> Unit = {},
    val onWalletSelected: (Wallet) -> Unit = {},
    val onAmountChanged: (String) -> Unit = {},
    val onReceivedChanged: (String) -> Unit = {},
    val onDatePicked: (pickerMillis: Long) -> Unit = {},
    val onSave: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

@Composable
fun PayCardScreen(
    cardId: String,
    onNavigateBack: () -> Unit,
    onAddWallet: () -> Unit,
    closingDay: Long? = null,
    viewModel: PayCardViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val hasChanges by viewModel.hasChanges.collectAsStateWithLifecycle(initialValue = false)
    LaunchedEffect(cardId) { viewModel.start(cardId, closingDay) }
    GoOnWhenSaved(state.isSaved, onNavigateBack)
    val actions = remember(viewModel) {
        PayCardActions(
            onPaymentChosen = viewModel::onPaymentChosen,
            onWalletSelected = viewModel::onWalletSelected,
            onAmountChanged = viewModel::onAmountChanged,
            onReceivedChanged = viewModel::onReceivedChanged,
            onDatePicked = viewModel::onDatePicked,
            onSave = viewModel::save,
            onMessageShown = viewModel::clearMessage
        )
    }
    PayCardContent(state, actions, askBeforeLeaving(hasChanges, onNavigateBack), onAddWallet)
}

/** The form, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PayCardContent(state: PayCardUiState, actions: PayCardActions, onNavigateBack: () -> Unit, onAddWallet: () -> Unit) {
    val snackbarHostState = remember { SnackbarHostState() }
    val transfer = state.transfer
    val card = state.overview?.card
    SnackbarMessageEffect(transfer.message, snackbarHostState, actions.onMessageShown)
    var choosingDay by rememberSaveable { mutableStateOf(false) }

    FormPage(
        title = card?.name ?: stringResource(R.string.card_pay),
        onNavigateBack = onNavigateBack,
        button = FormButton(
            text = stringResource(R.string.card_pay),
            onClick = actions.onSave,
            isBusy = transfer.isSaving || state.isSaved
        ),
        messages = snackbarHostState,
        isLoading = transfer.isLoading,
        loadError = transfer.loadError,
        insteadOfForm = if (!transfer.isLoading && state.wallets.isEmpty()) {
            { modifier ->
                EmptyState(
                    icon = Icons.Default.AccountBalanceWallet,
                    title = stringResource(R.string.goal_need_wallet_title),
                    message = stringResource(R.string.card_need_wallet_message),
                    modifier = modifier,
                    action = { Button(onClick = onAddWallet) { Text(stringResource(R.string.add_wallet_title)) } }
                )
            }
        } else {
            null
        }
    ) {
        if (card != null && state.payments.isNotEmpty()) {
            FlowRow(modifier = Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                state.payments.forEach { payment ->
                    ChoiceChip(
                        selected = payment == state.payment,
                        onClick = { actions.onPaymentChosen(payment) },
                        label = stringResource(
                            if (payment == CardPayment.BILL) R.string.card_pay_due else R.string.card_pay_all,
                            state.amountOf(payment)?.let(card::money).orEmpty()
                        )
                    )
                }
            }
        }
        WalletDropdown(
            label = stringResource(R.string.transfer_from_label),
            selected = transfer.fromWallet,
            wallets = state.wallets,
            onSelected = actions.onWalletSelected,
            modifier = Modifier.fillMaxWidth(),
            error = state.walletError
        )
        AmountField(
            value = transfer.amount,
            onValueChange = actions.onAmountChanged,
            label = stringResource(R.string.transaction_amount_label),
            unit = transfer.fromWallet?.unit,
            error = transfer.amountError,
            imeAction = if (transfer.isCrossCurrency) ImeAction.Next else ImeAction.Done,
            onDone = onSave.takeIf { !transfer.isCrossCurrency }
        )
        val from = transfer.fromWallet
        // With a card it is the rule
        if (from != null && !from.isCard && transfer.overdraws) {
            WarningText(stringResource(R.string.transfer_overdraw_warning, from.money(from.balance)))
        }
        if (transfer.isCrossCurrency) GoalReceivedField(transfer, actions.onReceivedChanged, onDone = onSave)
        PickerField(
            label = stringResource(R.string.transaction_date_label),
            value = state.date?.let { formatDate(it) } ?: stringResource(R.string.day_today),
            placeholder = "",
            onClick = { choosingDay = true },
            trailingIcon = Icons.Default.CalendarToday
        )
    }
    if (choosingDay) {
        DayPickerDialog(
            initial = state.date ?: System.currentTimeMillis(),
            onPicked = actions.onDatePicked,
            onDismiss = { choosingDay = false }
        )
    }
}
