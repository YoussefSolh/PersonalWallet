package com.youssefsolh.personalwallet.presentation.accounts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.usecase.CardOfAccount
import com.youssefsolh.personalwallet.presentation.guide.GuideTarget
import com.youssefsolh.personalwallet.presentation.ui.common.FormButton
import com.youssefsolh.personalwallet.presentation.ui.common.FormPage
import com.youssefsolh.personalwallet.presentation.ui.common.FormTextField
import com.youssefsolh.personalwallet.presentation.ui.common.GoOnWhenSaved
import com.youssefsolh.personalwallet.presentation.ui.common.QuietButton
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.SwitchRow
import com.youssefsolh.personalwallet.presentation.ui.common.WalletDropdown
import com.youssefsolh.personalwallet.presentation.ui.common.askBeforeLeaving
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney

class DebitCardActions(
    val onNameChanged: (String) -> Unit = {},
    val onAccountSelected: (Wallet) -> Unit = {},
    val onExpiryChanged: (String) -> Unit = {},
    val onActiveChanged: (Boolean) -> Unit = {},
    val onSave: () -> Unit = {},
    val onDelete: () -> Unit = {},
    val onMessageShown: () -> Unit = {},
    val onAddAccount: () -> Unit = {},
    /** Shows what was paid with it this month. */
    val onOpenMonth: (CardOfAccount) -> Unit = {},
    /** Money taken out at a machine: it goes from the account to the cash. */
    val onTakeOutCash: (CardOfAccount, cashWalletId: String?) -> Unit = { _, _ -> }
)

/** The page of a debit card, which is its form as well: there is little to say about one. */
@Composable
fun DebitCardScreen(
    onNavigateBack: () -> Unit,
    onAddAccount: () -> Unit,
    onOpenMonth: (CardOfAccount) -> Unit,
    onTakeOutCash: (CardOfAccount, cashWalletId: String?) -> Unit,
    cardId: String? = null,
    walletId: String? = null,
    insteadOf: String? = null,
    viewModel: DebitCardViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val hasChanges by viewModel.hasChanges.collectAsStateWithLifecycle(initialValue = false)
    LaunchedEffect(viewModel) { viewModel.start(cardId, walletId, insteadOf) }
    GoOnWhenSaved(state.isSaved, onNavigateBack)
    DebitCardContent(
        state = if (cardId != null && !state.isEditMode) state.copy(isEditMode = true) else state,
        actions = DebitCardActions(
            onNameChanged = viewModel::onNameChanged,
            onAccountSelected = viewModel::onAccountSelected,
            onExpiryChanged = viewModel::onExpiryChanged,
            onActiveChanged = viewModel::onActiveChanged,
            onSave = viewModel::save,
            onDelete = viewModel::delete,
            onMessageShown = viewModel::clearMessage,
            onAddAccount = onAddAccount,
            onOpenMonth = onOpenMonth,
            onTakeOutCash = onTakeOutCash
        ),
        onNavigateBack = askBeforeLeaving(hasChanges, onNavigateBack)
    )
}

@Composable
fun DebitCardContent(state: DebitCardUiState, actions: DebitCardActions, onNavigateBack: () -> Unit) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    FormPage(
        title = stringResource(if (state.isEditMode) R.string.debit_card_title else R.string.debit_card_add),
        onNavigateBack = onNavigateBack,
        button = FormButton(
            text = stringResource(if (state.isEditMode) R.string.action_save_changes else R.string.debit_card_add),
            onClick = actions.onSave,
            isBusy = state.isSaving || state.isSaved,
            shortText = stringResource(R.string.action_save),
            isSaved = state.isSaved,
            // A tour that asks for another wallet is content with a card, too
            target = GuideTarget.SAVE_WALLET
        ),
        messages = snackbarHostState,
        isLoading = state.isLoading,
        loadError = state.loadError,
        insteadOfForm = if (state.isLoading || state.accounts.isNotEmpty()) null else { modifier -> NoAccount(actions.onAddAccount, modifier) },
        belowButton = { if (state.isEditMode) DeleteButton(actions.onDelete) }
    ) {
        if (!state.isEditMode) {
            QuietLine(
                state.insteadOf?.let { stringResource(R.string.debit_card_instead_of, it.name) } ?: stringResource(R.string.debit_card_explained)
            )
        }
        FormTextField(
            value = state.name,
            onValueChange = actions.onNameChanged,
            label = stringResource(R.string.debit_card_name_label),
            placeholder = stringResource(R.string.debit_card_name_hint),
            error = state.nameError,
            hint = stringResource(R.string.debit_card_no_number)
        )
        // Its transactions are in this account, so another one would not be right for them
        WalletDropdown(
            label = stringResource(R.string.debit_card_account_label),
            selected = state.account,
            wallets = state.accounts,
            onSelected = actions.onAccountSelected,
            modifier = Modifier.fillMaxWidth(),
            error = state.accountError,
            enabled = !state.isEditMode
        )
        FormTextField(
            value = state.expiry,
            onValueChange = actions.onExpiryChanged,
            label = stringResource(R.string.debit_card_expiry_label),
            placeholder = "11/28",
            error = state.expiryError,
            hint = stringResource(R.string.debit_card_expiry_hint),
            onDone = actions.onSave
        )
        if (state.isEditMode) {
            SwitchRow(
                title = stringResource(R.string.debit_card_active_title),
                subtitle = stringResource(R.string.debit_card_active_message),
                checked = state.isActive,
                onCheckedChange = actions.onActiveChanged
            )
            state.month?.let { month ->
                QuietButton(
                    onClick = { actions.onOpenMonth(month) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Text(
                        text = stringResource(R.string.debit_card_month, formatMoney(month.spent, state.account?.unit ?: MoneyUnit(symbol = ""))),
                        textAlign = TextAlign.Center
                    )
                }
                QuietButton(
                    onClick = { actions.onTakeOutCash(month, state.cashWalletId) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) { Text(stringResource(R.string.debit_card_take_out)) }
            }
        }
    }
}

@Composable
private fun DeleteButton(onDelete: () -> Unit) = QuietButton(
    onClick = onDelete,
    modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 48.dp),
    isDestructive = true
) {
    Icon(painterResource(R.drawable.symbol_delete), contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(18.dp))
    Text(stringResource(R.string.debit_card_delete))
}

/** A debit card without an account would have nothing to pay from. */
@Composable
private fun NoAccount(onAddAccount: () -> Unit, modifier: Modifier) = Column(
    modifier = modifier.padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp)
) {
    Text(stringResource(R.string.debit_card_needs_account))
    Button(onClick = onAddAccount, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.add_wallet_title)) }
}
