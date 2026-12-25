package com.youssefsolh.personalwallet.presentation.cards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.util.Instalments
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.isCard
import com.youssefsolh.personalwallet.presentation.entry.decimals
import com.youssefsolh.personalwallet.presentation.entry.isSplit
import com.youssefsolh.personalwallet.presentation.entry.readAmount
import com.youssefsolh.personalwallet.presentation.times.timesLines
import com.youssefsolh.personalwallet.presentation.ui.common.NumberField
import com.youssefsolh.personalwallet.presentation.ui.common.SwitchRow
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.common.formatOpenly
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.AddTransactionUiState

/** Whether a new expense can be paid in instalments: that is something credit cards do, and each part is in one category. */
val AddTransactionUiState.offersInstalments: Boolean
    get() = !isEditMode && !isSplit && type == TransactionType.EXPENSE && sourceWallet?.isCard == true

/** The same, but it is in several categories. */
private val AddTransactionUiState.isSplitWithCard: Boolean
    get() = !isEditMode && isSplit && type == TransactionType.EXPENSE && sourceWallet?.isCard == true

/** The number of months, when the user wants instalments and has typed a number that is possible. */
val AddTransactionUiState.instalmentMonths: Int?
    get() = instalments?.toIntOrNull()?.takeIf { offersInstalments && it in Instalments.MONTHS }

private val AddTransactionUiState.plannedInstalments: Instalments?
    get() {
        val price = (readAmount() as? MoneyParser.Result.Ok)?.value ?: return null
        return instalmentMonths?.let { Instalments.of(price, it, sourceWallet.decimals) }
    }

/** What is wrong with the number of months. An amount that is missing has a message of its own. */
internal fun AddTransactionUiState.checkInstalments(): UiText? = when {
    !offersInstalments || instalments == null -> null
    instalmentMonths == null -> uiText(R.string.error_card_months, Instalments.MONTHS.first, Instalments.MONTHS.last)
    readAmount() is MoneyParser.Result.Ok && plannedInstalments == null -> uiText(R.string.error_card_too_little)
    else -> null
}

/** Below an expense with a credit card: pays it in parts, one a month. [onChanged] gets null when it is switched off. */
@Composable
fun InstalmentOption(state: AddTransactionUiState, onChanged: (months: String?) -> Unit, onSave: () -> Unit, modifier: Modifier = Modifier) {
    if (state.isSplitWithCard) {
        Text(
            text = stringResource(R.string.card_instalments_not_split),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier
        )
    }
    if (!state.offersInstalments) return
    Column(modifier = modifier) {
        SwitchRow(
            title = stringResource(R.string.card_instalments_title),
            subtitle = stringResource(R.string.card_instalments_message),
            checked = state.instalments != null,
            onCheckedChange = { onChanged(if (it) "" else null) }
        )
        state.instalments?.let { months ->
            NumberField(
                value = months,
                onValueChange = { onChanged(MoneyParser.shorten(it)) },
                label = stringResource(R.string.card_months_label),
                decimals = 0,
                error = state.instalmentsError,
                hint = hint(state),
                imeAction = ImeAction.Done,
                onDone = onSave
            )
        }
    }
}

/** What each month costs. It comes of the amount on the form, which can be seen as well. */
@Composable
private fun hint(state: AddTransactionUiState): String? {
    val parts = state.plannedInstalments ?: return null
    val unit = state.sourceWallet?.unit ?: return null
    val each = formatOpenly(parts.each, unit)
    return if (parts.isEven) {
        stringResource(R.string.card_each_month, each)
    } else {
        stringResource(R.string.card_each_month_last, each, formatOpenly(parts.last, unit))
    }
}

/**
 * In the form of a recurring transaction, in place of the amount and the dates of a purchase in instalments: they
 * were agreed on when it was bought.
 */
@Composable
fun InstalmentFacts(rule: RecurringTransaction, wallet: Wallet?) {
    val unit = wallet?.unit ?: MoneyUnit(symbol = "")
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.card_price_in_all, formatMoney(rule.instalmentTotal ?: rule.amount, unit)),
            style = MaterialTheme.typography.titleMedium
        )
        (timesLines(rule, unit) + stringResource(R.string.card_instalments_fixed)).forEach {
            Text(text = it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
