package com.youssefsolh.personalwallet.presentation.importing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.importing.WalletChoice
import com.youssefsolh.personalwallet.domain.importing.WalletPlan
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.util.Limits
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.cutTo
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.FormTextField
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import java.math.BigDecimal

/** For the answer in [WalletDialog]: the id of a wallet, or one of these. */
private const val NEW = "new"
private const val LEAVE_OUT = "leave_out"

/** Which wallet a wallet of the file is, and what happens to the balance. */
@Composable
internal fun WalletDialog(plan: WalletPlan, currencies: List<Currency>, onChosen: (WalletChoice) -> Unit, onDismiss: () -> Unit) {
    val unit = currencies.unitOf(plan.file.currency)
    val before = plan.choice
    var answer by rememberSaveable {
        mutableStateOf(
            when (before) {
                is WalletChoice.Create -> NEW
                is WalletChoice.Existing -> before.walletId
                WalletChoice.LeaveOut -> LEAVE_OUT
                null -> null
            }
        )
    }
    var name by rememberSaveable { mutableStateOf((before as? WalletChoice.Create)?.name ?: plan.file.name) }
    var balance by rememberSaveable {
        mutableStateOf((before as? WalletChoice.Create)?.balanceToday?.let { MoneyFormatter.plain(it, unit.decimals) }.orEmpty())
    }
    var keepsBalance by rememberSaveable { mutableStateOf(before !is WalletChoice.Existing || plan.keepsBalance) }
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
        onDismissRequest = onDismiss,
        title = { Text(plan.file.name.ifEmpty { stringResource(R.string.import_wallet_which) }) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(modifier = Modifier.selectableGroup()) {
                    RadioRow(label = stringResource(R.string.import_wallet_create), selected = answer == NEW, onClick = { answer = NEW })
                    plan.candidates.forEach { wallet ->
                        RadioRow(
                            label = wallet.name,
                            detail = stringResource(R.string.wallet_balance_value, formatMoney(wallet.balance, wallet.unit)),
                            selected = answer == wallet.id,
                            onClick = { answer = wallet.id }
                        )
                    }
                    RadioRow(
                        label = stringResource(R.string.import_leave_out_transactions),
                        selected = answer == LEAVE_OUT,
                        onClick = { answer = LEAVE_OUT }
                    )
                }
                when (answer) {
                    NEW -> {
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
                    null, LEAVE_OUT -> Unit
                    else -> plan.candidates.firstOrNull { it.id == answer }?.let { wallet ->
                        BalanceQuestion(wallet, plan.change, keepsBalance, onAnswered = { keepsBalance = it })
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = ::confirm, enabled = answer != null) { Text(stringResource(R.string.action_ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

/** An empty field is an answer too: null, so that the balance is what the transactions add up to. */
private fun readBalance(text: String, decimals: Int): MoneyParser.Result? =
    if (text.isBlank()) null else MoneyParser.parsePlain(text, decimals, allowZero = true, allowNegative = true)

/** Whether the balance of the wallet is right already, or the transactions are missing in it. */
@Composable
private fun BalanceQuestion(wallet: Wallet, change: BigDecimal, keepsBalance: Boolean, onAnswered: (Boolean) -> Unit) {
    Column(modifier = Modifier.padding(top = 4.dp).selectableGroup()) {
        SectionHeading(stringResource(R.string.import_balance_title))
        RadioRow(
            label = stringResource(R.string.import_balance_stays, formatMoney(wallet.balance, wallet.unit)),
            detail = stringResource(R.string.import_balance_stays_hint),
            selected = keepsBalance,
            onClick = { onAnswered(true) }
        )
        RadioRow(
            label = stringResource(R.string.import_balance_becomes, formatMoney(wallet.balance + change, wallet.unit)),
            detail = stringResource(R.string.import_balance_becomes_hint),
            selected = !keepsBalance,
            onClick = { onAnswered(false) }
        )
    }
}
