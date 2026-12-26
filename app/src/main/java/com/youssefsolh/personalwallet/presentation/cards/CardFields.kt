package com.youssefsolh.personalwallet.presentation.cards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.CardTerms
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.util.CardBills
import com.youssefsolh.personalwallet.domain.util.CardCalendar
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.isCard
import com.youssefsolh.personalwallet.presentation.guide.GuideTarget
import com.youssefsolh.personalwallet.presentation.guide.guideTarget
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.ChoiceChip
import com.youssefsolh.personalwallet.presentation.ui.common.InlineError
import com.youssefsolh.personalwallet.presentation.ui.common.NumberField
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.showsProblem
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
    val dueDayError: UiText? = null,
    /** How much of what is owed when the card is added is on the bill made before. Null until the user has said it. */
    val onBill: OnBill? = null,
    val billPart: String = "",
    val onBillError: UiText? = null
) {
    val hasErrors: Boolean get() = isCard && listOfNotNull(limitError, statementDayError, dueDayError, onBillError).isNotEmpty()

    /** The bill that somebody who adds the card on the day [today] has in front of them. Null without both days. */
    fun billBefore(today: Long): BillBefore? {
        val calendar = CardCalendar(dayIn(statementDay) ?: return null, dayIn(dueDay) ?: return null)
        val closing = CardBills.lastMadeBy(today, calendar)
        return calendar.dueOf(closing)?.let { BillBefore(closing, it) }
    }

    /** With what is wrong with the answer about the bill, when [owed] is what was typed. [isRequired] for a new card. */
    fun withBillChecked(owed: BigDecimal, decimals: Int, isRequired: Boolean): CardForm = copy(
        onBillError = when (onBill) {
            null -> uiText(R.string.error_card_on_bill).takeIf { isRequired }
            OnBill.PART -> when (val part = MoneyParser.parsePlain(billPart, decimals)) {
                is MoneyParser.Result.Error -> part.toUiText(decimals)
                is MoneyParser.Result.Ok -> uiText(R.string.error_card_on_bill_too_much).takeIf { part.value > owed }
            }
            else -> null
        }
    )

    /** What a form without errors says about it. */
    fun amountOnBill(owed: BigDecimal, decimals: Int): BigDecimal? = when (onBill) {
        null -> null
        OnBill.ALL -> owed
        OnBill.PART -> MoneyParser.parsePlainOrNull(billPart, decimals)
        OnBill.NOTHING -> BigDecimal.ZERO
    }

    /** For FormMemory. */
    fun toFields(): Map<String, String?> =
        mapOf("card" to isCard.toString(), "limit" to limit, "statement" to statementDay, "due" to dueDay, "on_bill" to onBill?.name, "bill_part" to billPart)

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
            dueDay = wallet.dueDay?.toString().orEmpty(),
            onBill = wallet.openingOnBill?.let { OnBill.of(it, wallet.openingBalance.negate()) },
            billPart = wallet.openingOnBill?.takeIf { OnBill.of(it, wallet.openingBalance.negate()) == OnBill.PART }
                ?.let { MoneyFormatter.plain(it, wallet.unit.decimals) }.orEmpty()
        )

        fun restored(kept: Map<String, String?>) = CardForm(
            isCard = kept["card"].toBoolean(),
            limit = kept["limit"].orEmpty(),
            statementDay = kept["statement"].orEmpty(),
            dueDay = kept["due"].orEmpty(),
            onBill = kept["on_bill"]?.let { OnBill.valueOf(it) },
            billPart = kept["bill_part"].orEmpty()
        )
    }
}

enum class OnBill {
    ALL, PART, NOTHING;

    companion object {
        fun of(amount: BigDecimal, owed: BigDecimal): OnBill = if (amount.signum() == 0) NOTHING else if (amount >= owed) ALL else PART
    }
}

/** When a bill was made and when it has to be paid, as days. */
data class BillBefore(val closingDay: Long, val dueDay: Long)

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
    Column(
        modifier = Modifier.guideTarget(GuideTarget.CARD_DAYS, done = (form.statementDay + form.dueDay).ifBlank { null }),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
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
}

/**
 * Asked when a card is added on which something is owed. Otherwise all of it would be on the next bill, and the
 * reminder of the one that has been made already would never come.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnBillQuestion(form: CardForm, bill: BillBefore, unit: MoneyUnit?, onChanged: (CardForm) -> Unit) {
    val hasPart = form.onBill == OnBill.PART
    Column(modifier = Modifier.showsProblem(form.onBillError.takeUnless { hasPart }), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionHeading(stringResource(R.string.card_on_bill_question))
        Text(
            text = stringResource(R.string.card_on_bill_dates, dayText(bill.closingDay), dayText(bill.dueDay)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(modifier = Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OnBill.entries.forEach { choice ->
                ChoiceChip(
                    selected = form.onBill == choice,
                    onClick = { onChanged(form.copy(onBill = choice, onBillError = null)) },
                    label = stringResource(
                        when (choice) {
                            OnBill.ALL -> R.string.card_on_bill_all
                            OnBill.PART -> R.string.card_on_bill_part
                            OnBill.NOTHING -> R.string.card_on_bill_nothing
                        }
                    )
                )
            }
        }
        if (!hasPart) form.onBillError?.let { InlineError(it) }
    }
    if (hasPart) {
        AmountField(
            value = form.billPart,
            onValueChange = { onChanged(form.copy(billPart = MoneyParser.shorten(it), onBillError = null)) },
            label = stringResource(R.string.card_on_bill_amount),
            unit = unit,
            error = form.onBillError
        )
    }
}
