package com.youssefsolh.personalwallet.presentation.circles

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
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
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.DayPickerDialog
import com.youssefsolh.personalwallet.presentation.ui.common.FormButton
import com.youssefsolh.personalwallet.presentation.ui.common.FormPage
import com.youssefsolh.personalwallet.presentation.ui.common.GoOnWhenSaved
import com.youssefsolh.personalwallet.presentation.ui.common.PickerField
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.SwitchRow
import com.youssefsolh.personalwallet.presentation.ui.common.WalletDropdown
import com.youssefsolh.personalwallet.presentation.ui.common.askBeforeLeaving
import com.youssefsolh.personalwallet.presentation.ui.common.formatCount
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney

/** What the form for the user's own money can ask for. */
class CirclePaymentActions(
    val onAmountChanged: (String) -> Unit = {},
    val onWalletSelected: (Wallet?) -> Unit = {},
    val onDatePicked: (pickerMillis: Long) -> Unit = {},
    val onKeptBackChanged: (Boolean) -> Unit = {},
    val onSave: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

@Composable
fun CirclePaymentScreen(
    circleId: String,
    money: CircleMoney,
    round: Int,
    onNavigateBack: () -> Unit,
    viewModel: CirclePaymentViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val hasChanges by viewModel.hasChanges.collectAsStateWithLifecycle(initialValue = false)
    LaunchedEffect(circleId, money, round) { viewModel.start(circleId, money, round) }
    GoOnWhenSaved(state.isSaved, onNavigateBack)
    val actions = remember(viewModel) {
        CirclePaymentActions(
            onAmountChanged = viewModel::onAmountChanged,
            onWalletSelected = viewModel::onWalletSelected,
            onDatePicked = viewModel::onDatePicked,
            onKeptBackChanged = viewModel::onKeptBackChanged,
            onSave = viewModel::save,
            onMessageShown = viewModel::clearMessage
        )
    }
    CirclePaymentContent(state, actions, onNavigateBack = askBeforeLeaving(hasChanges, onNavigateBack))
}

/** The form, drawn from state alone so it can be previewed and screenshot-tested. */
@Composable
fun CirclePaymentContent(state: CirclePaymentUiState, actions: CirclePaymentActions, onNavigateBack: () -> Unit) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    var isChoosingDate by rememberSaveable { mutableStateOf(false) }
    val book = state.book

    FormPage(
        title = stringResource(if (state.isIncoming) R.string.circle_got else R.string.circle_paid),
        onNavigateBack = onNavigateBack,
        button = FormButton(stringResource(R.string.action_save), onClick = actions.onSave, isBusy = state.isSaving || state.isSaved),
        messages = snackbarHostState,
        isLoading = state.isLoading,
        loadError = state.loadError
    ) {
        if (book != null) {
            Text(book.circle.name, style = MaterialTheme.typography.titleMedium)
            if (state.money != CircleMoney.OPEN) {
                Text(
                    text = stringResource(R.string.circle_round, formatCount(state.round), formatCount(book.circle.rounds)) +
                        " · " + dayText(book.dayOf(state.round)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }
        }
        AmountField(
            value = state.amount,
            onValueChange = actions.onAmountChanged,
            label = stringResource(R.string.transaction_amount_label),
            unit = state.unit,
            error = state.amountError,
            hint = stringResource(R.string.circle_payment_hint, formatMoney(state.open, state.unit)),
            imeAction = ImeAction.Done
        )
        if (state.canBeKeptBack) {
            SwitchRow(
                title = stringResource(R.string.circle_kept_back_title),
                subtitle = stringResource(R.string.circle_kept_back_text, formatMoney(state.ownPayment, state.unit)),
                checked = state.isKeptBack,
                onCheckedChange = actions.onKeptBackChanged
            )
        }
        WalletDropdown(
            label = stringResource(if (state.isIncoming) R.string.transfer_to_label else R.string.transfer_from_label),
            selected = state.wallet,
            wallets = state.wallets,
            onSelected = { actions.onWalletSelected(it) },
            modifier = Modifier.fillMaxWidth(),
            noneLabel = stringResource(R.string.debt_no_wallet),
            onNoneSelected = { actions.onWalletSelected(null) }
        )
        PickerField(
            label = stringResource(R.string.transaction_date_label),
            value = dayText(state.day),
            placeholder = "",
            onClick = { isChoosingDate = true },
            trailingIcon = R.drawable.symbol_calendar_today
        )
        Text(
            text = stringResource(R.string.circle_no_expense),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    if (isChoosingDate) {
        DayPickerDialog(LocalDays.start(state.day), onPicked = actions.onDatePicked, onDismiss = { isChoosingDate = false })
    }
}
