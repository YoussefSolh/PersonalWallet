package com.youssefsolh.personalwallet.presentation.importing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.importing.WalletChoice
import com.youssefsolh.personalwallet.domain.importing.WalletPlan
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.util.Limits
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.cutTo
import com.youssefsolh.personalwallet.presentation.amounts.SpokenAmounts
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.DiscardDialog
import com.youssefsolh.personalwallet.presentation.ui.common.FormTextField
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.ui.window.AlertDialog

/** For the answer in [WalletDialog]: the id of a wallet, or one of these. */
private const val NEW = "new"
private const val LEAVE_OUT = "leave_out"

/**
 * Which wallet a wallet of the file is, and what happens to the balance. [onTry] tells what choosing
 * a wallet would mean.
 */
@Composable
internal fun WalletDialog(
    plan: WalletPlan,
    currencies: List<Currency>,
    onTry: suspend (Wallet) -> WalletPlan?,
    onChosen: (WalletChoice) -> Unit,
    onDismiss: () -> Unit
) {
    val unit = currencies.unitOf(plan.file.currency)
    val before = plan.choice
    val firstAnswer = when (before) {
        is WalletChoice.Create -> NEW
        is WalletChoice.Existing -> before.walletId
        WalletChoice.LeaveOut -> LEAVE_OUT
        null -> null
    }
    var answer by rememberSaveable { mutableStateOf(firstAnswer) }
    val new = before as? WalletChoice.Create ?: plan.asNew
    var name by rememberSaveable { mutableStateOf(new.name) }
    val firstBalance = new.balanceToday?.let { MoneyFormatter.plain(it, unit.decimals) }.orEmpty()
    var balance by rememberSaveable { mutableStateOf(firstBalance) }
    // Null as long as the user has not said it about the wallet they chose, so that the app suggests it
    val firstKeepsBalance = (before as? WalletChoice.Existing)?.keepsBalance
    var keepsBalance by rememberSaveable { mutableStateOf(firstKeepsBalance) }
    val hasChanges = answer != firstAnswer || name != new.name || balance != firstBalance || keepsBalance != firstKeepsBalance
    var isAsking by rememberSaveable { mutableStateOf(false) }
    val tried by produceState(if (before is WalletChoice.Existing) plan else null, answer) {
        value = plan.candidates.firstOrNull { it.id == answer }?.let { if (it.id == plan.wallet?.id) plan else onTry(it) }
    }
    var nameError by remember { mutableStateOf<UiText?>(null) }
    var balanceError by remember { mutableStateOf<UiText?>(null) }

    fun confirm() {
        when (val chosen = answer) {
            null -> Unit
            LEAVE_OUT -> onChosen(WalletChoice.LeaveOut)
            NEW -> {
                val typed = readBalance(balance, unit.decimals)
                nameError = if (name.isBlank()) uiText(R.string.error_wallet_name_required) else null
                balanceError = (typed as? MoneyParser.Result.Error)?.toUiText()
                if (nameError == null && balanceError == null) {
                    onChosen(WalletChoice.Create(name.trim(), (typed as? MoneyParser.Result.Ok)?.value))
                }
            }
            else -> onChosen(WalletChoice.Existing(chosen, keepsBalance))
        }
    }

    AlertDialog(
        onDismissRequest = { if (hasChanges) isAsking = true else onDismiss() },
        properties = DialogProperties(dismissOnClickOutside = !hasChanges),
        title = { Text(plan.file.name.ifEmpty { stringResource(R.string.import_wallet_which) }) },
        text = {
            SpokenAmounts()
            // What more there is to say about an answer comes right below it
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                RadioRow(label = stringResource(R.string.import_wallet_create), selected = answer == NEW, onClick = { answer = NEW })
                if (answer == NEW) {
                    Column(modifier = Modifier.padding(start = 32.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FormTextField(
                            value = name,
                            onValueChange = {
                                name = it.cutTo(Limits.NAME_LENGTH)
                                nameError = null
                            },
                            label = stringResource(R.string.wallet_name_label),
                            error = nameError
                        )
                        AmountField(
                            value = balance,
                            onValueChange = {
                                balance = it
                                balanceError = null
                            },
                            label = stringResource(R.string.import_balance_today),
                            unit = unit,
                            error = balanceError,
                            hint = stringResource(R.string.import_balance_today_hint),
                            allowNegative = true,
                            imeAction = ImeAction.Done
                        )
                    }
                }
                plan.candidates.forEach { wallet ->
                    RadioRow(
                        label = wallet.name,
                        detail = stringResource(R.string.wallet_balance_value, formatMoney(wallet.balance, wallet.unit)),
                        selected = answer == wallet.id,
                        onClick = {
                            if (answer != wallet.id) keepsBalance = null
                            answer = wallet.id
                        }
                    )
                    if (answer == wallet.id) {
                        tried?.takeIf { it.wallet?.id == wallet.id }?.let { meaning ->
                            BalanceQuestion(wallet, meaning, keepsBalance ?: meaning.keepsBalance, onAnswered = { keepsBalance = it })
                        }
                    }
                }
                RadioRow(
                    label = stringResource(R.string.import_leave_out_transactions),
                    selected = answer == LEAVE_OUT,
                    onClick = { answer = LEAVE_OUT }
                )
            }
        },
        confirmButton = { TextButton(onClick = ::confirm, enabled = answer != null) { Text(stringResource(R.string.action_ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
    if (isAsking) DiscardDialog(onDiscard = onDismiss, onKeep = { isAsking = false })
}

/** An empty field is an answer too: null, so that the balance is what the transactions add up to. */
private fun readBalance(text: String, decimals: Int): MoneyParser.Result? =
    if (text.isBlank()) null else MoneyParser.parsePlain(text, decimals, allowZero = true, allowNegative = true)

/** Whether the balance of the wallet is right already, or the transactions are missing in it. */
@Composable
private fun BalanceQuestion(wallet: Wallet, plan: WalletPlan, keepsBalance: Boolean, onAnswered: (Boolean) -> Unit) {
    // Nothing to ask when both come to the same, for example because the wallet has all of the transactions
    if (plan.changeUntilToday.signum() == 0) return
    Column(modifier = Modifier.padding(start = 32.dp, bottom = 8.dp).selectableGroup()) {
        Text(stringResource(R.string.import_balance_title), style = MaterialTheme.typography.titleSmall)
        plan.statedBalance?.let {
            Text(stringResource(R.string.import_balance_in_file, formatMoney(it, wallet.unit)), style = MaterialTheme.typography.bodyMedium)
        }
        RadioRow(
            label = stringResource(R.string.import_balance_stays, formatMoney(plan.balanceIf(keeps = true) ?: wallet.balance, wallet.unit)),
            detail = stringResource(R.string.import_balance_stays_hint),
            selected = keepsBalance,
            onClick = { onAnswered(true) }
        )
        RadioRow(
            label = stringResource(R.string.import_balance_becomes, formatMoney(plan.balanceIf(keeps = false) ?: wallet.balance, wallet.unit)),
            detail = stringResource(R.string.import_balance_becomes_hint),
            selected = !keepsBalance,
            onClick = { onAnswered(false) }
        )
    }
}
