package com.youssefsolh.personalwallet.presentation.cards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.CardTerms
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.isCard
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.ChoiceChip
import com.youssefsolh.personalwallet.presentation.ui.common.NumberField
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.readAmount
import java.math.BigDecimal

/** What the form of a wallet asks about a credit card, as plain texts. They are kept while it is an everyday wallet. */
data class CardForm(
    val isCard: Boolean = false,
    val limit: String = "",
    val statementDay: String = "",
    val dueDay: String = "",
    val limitError: UiText? = null,
    val statementDayError: UiText? = null,
    val dueDayError: UiText? = null
) {
    val hasErrors: Boolean get() = isCard && listOfNotNull(limitError, statementDayError, dueDayError).isNotEmpty()

    /** For FormMemory. */
    fun toFields(): Map<String, String?> =
        mapOf("card" to isCard.toString(), "limit" to limit, "statement" to statementDay, "due" to dueDay)

    /** With what is wrong next to each field. All of them may be empty. */
    fun checked(decimals: Int, storedLimit: BigDecimal? = null): CardForm {
        val statement = dayIn(statementDay)
        val due = dayIn(dueDay)
        return copy(
            limitError = if (limit.isBlank()) null else (readAmount(limit, decimals, storedLimit) as? MoneyParser.Result.Error)?.toUiText(decimals),
            statementDayError = when {
                statementDay.isBlank() -> uiText(R.string.error_card_statement_missing).takeIf { dueDay.isNotBlank() }
                statement == null -> uiText(R.string.error_card_day)
                else -> null
            },
            dueDayError = if (dueDay.isNotBlank() && due == null) uiText(R.string.error_card_day) else null
        )
    }

    /** What a form without errors says. */
    fun toTerms(decimals: Int, storedLimit: BigDecimal? = null): CardTerms = CardTerms(
        limit = (readAmount(limit, decimals, storedLimit) as? MoneyParser.Result.Ok)?.value,
        statementDay = dayIn(statementDay),
        dueDay = dayIn(dueDay)
    )

    private fun dayIn(text: String): Int? = text.trim().toIntOrNull()?.takeIf { it in CardTerms.DAYS }

    companion object {
        fun of(wallet: Wallet) = CardForm(
            isCard = wallet.isCard,
            limit = wallet.creditLimit?.let { MoneyFormatter.plain(it, wallet.unit.decimals) }.orEmpty(),
            statementDay = wallet.statementDay?.toString().orEmpty(),
            dueDay = wallet.dueDay?.toString().orEmpty()
        )

        fun restored(kept: Map<String, String?>) = CardForm(
            isCard = kept["card"].toBoolean(),
            limit = kept["limit"].orEmpty(),
            statementDay = kept["statement"].orEmpty(),
            dueDay = kept["due"].orEmpty()
        )
    }
}

/**
 * A balance as the other kind of wallet puts it: what is owed on a card is a balance below zero. It is done with
 * the text, which may be half typed or larger than what can be typed.
 */
internal fun withOtherSign(balance: String): String {
    val text = balance.trim()
    return when {
        text.isEmpty() || text.none { it in '1'..'9' } -> balance
        text.startsWith('-') -> text.drop(1)
        else -> "-$text"
    }
}

/** Whether the wallet is a credit card. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CardChoice(isCard: Boolean, onChosen: (isCard: Boolean) -> Unit) {
    FlowRow(modifier = Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ChoiceChip(
            selected = !isCard,
            onClick = { onChosen(false) },
            label = stringResource(R.string.wallet_title_fallback),
            icon = Icons.Default.AccountBalanceWallet
        )
        ChoiceChip(
            selected = isCard,
            onClick = { onChosen(true) },
            label = stringResource(R.string.card_title),
            icon = Icons.Default.CreditCard
        )
    }
}

/** The limit and the two days. */
@Composable
fun CardFields(form: CardForm, unit: MoneyUnit?, onChanged: (CardForm) -> Unit) {
    AmountField(
        value = form.limit,
        onValueChange = { onChanged(form.copy(limit = MoneyParser.shorten(it), limitError = null)) },
        label = stringResource(R.string.card_limit_label),
        unit = unit,
        error = form.limitError
    )
    NumberField(
        value = form.statementDay,
        onValueChange = { onChanged(form.copy(statementDay = MoneyParser.shorten(it), statementDayError = null)) },
        label = stringResource(R.string.card_statement_day_label),
        decimals = 0,
        error = form.statementDayError,
        hint = stringResource(R.string.card_statement_day_hint)
    )
    NumberField(
        value = form.dueDay,
        onValueChange = { onChanged(form.copy(dueDay = MoneyParser.shorten(it), dueDayError = null)) },
        label = stringResource(R.string.card_due_day_label),
        decimals = 0,
        error = form.dueDayError,
        hint = stringResource(R.string.card_due_day_hint),
        imeAction = ImeAction.Done
    )
}
