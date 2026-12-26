package com.youssefsolh.personalwallet.presentation.entry

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.receipt.PictureContents
import com.youssefsolh.personalwallet.domain.receipt.ReadReceipt
import com.youssefsolh.personalwallet.domain.receipt.ReceiptContext
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatOpenly
import com.youssefsolh.personalwallet.presentation.viewmodel.AddTransactionUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.ByHand
import java.math.BigDecimal
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Locale

/*
 * What a receipt says, on the form of a transaction. It is offered in one line and taken over with one tap, and never
 * over something that the user has typed. As long as the form still has it, it can be undone.
 */

class ReceiptActions(
    val onPictureRead: (PictureContents) -> Unit = {},
    val onTake: () -> Unit = {},
    val onUndo: () -> Unit = {}
)

data class ReceiptOnForm(
    val read: ReadReceipt,
    /** Found on a photo. Otherwise it comes from a text. */
    val isPicture: Boolean,
    /** Null as long as it is only offered. */
    val taken: TakenFromReceipt? = null
)

/** What the form has got from a receipt, and what it had before. */
data class TakenFromReceipt(
    val offer: ReceiptOffer,
    val amountBefore: String,
    val timestampBefore: Long,
    val byHandBefore: ByHand,
    val amount: String,
    val timestamp: Long
) {
    fun canBeUndone(state: AddTransactionUiState): Boolean =
        (offer.amount == null || state.amount == amount) && (offer.day == null || state.timestamp == timestamp)
}

/** What of a receipt can still go into the form. */
data class ReceiptOffer(val amount: BigDecimal?, val day: Long?, val isProven: Boolean)

/** Null for a form that has nothing to do with a receipt, or while it isn't known which currency it is about. */
internal fun AddTransactionUiState.receiptContext(now: Long = System.currentTimeMillis()): ReceiptContext? {
    val wallet = sourceWallet ?: return null
    if (isEditMode || type != TransactionType.EXPENSE) return null
    return ReceiptContext(today = LocalDays.number(now), currency = wallet.currency, decimals = wallet.currencyDecimals, mayBeMonthFirst = isMonthFirst())
}

/** Whether days are written like 12/24 where the user is. */
private fun isMonthFirst(): Boolean =
    (DateFormat.getDateInstance(DateFormat.SHORT, Locale.getDefault(Locale.Category.FORMAT)) as? SimpleDateFormat)?.toPattern()?.startsWith('M') == true

/** What the receipt has that the user has not set. In another currency the same number is another amount. */
internal val AddTransactionUiState.receiptOffer: ReceiptOffer?
    get() {
        val read = receipt?.takeIf { it.taken == null }?.read ?: return null
        if (isEditMode || isSplit || type != TransactionType.EXPENSE) return null
        val amount = read.amount?.takeIf { !byHand.amount && sourceWallet?.currency == read.currency && it.scale() <= (sourceWallet?.currencyDecimals ?: 0) }
        val day = read.day?.takeIf { !byHand.date }
        // That it was today is nothing to offer by itself
        if (amount == null && (day == null || day == LocalDays.number(timestamp))) return null
        return ReceiptOffer(amount, day, read.isProven || amount == null)
    }

internal fun AddTransactionUiState.withReceiptTaken(): AddTransactionUiState {
    val offer = receiptOffer ?: return this
    val newAmount = offer.amount?.let { MoneyFormatter.plain(it, sourceWallet?.currencyDecimals ?: 0) } ?: amount
    val newTimestamp = offer.day?.let { PickerDates.fromPickerMillis(it * LocalDays.DAY_MILLIS, timeOfDayFrom = timestamp) } ?: timestamp
    return copy(
        amount = newAmount,
        timestamp = newTimestamp,
        byHand = byHand.copy(amount = byHand.amount || offer.amount != null, date = byHand.date || offer.day != null),
        amountError = null,
        receipt = receipt?.copy(taken = TakenFromReceipt(offer, amount, timestamp, byHand, newAmount, newTimestamp))
    )
}

/** The form as it was before. The receipt is offered again. */
internal fun AddTransactionUiState.withoutReceiptTaken(): AddTransactionUiState {
    val taken = receipt?.taken?.takeIf { it.canBeUndone(this) && !isSaving && !isSaved } ?: return this
    return copy(
        amount = if (taken.offer.amount != null) taken.amountBefore else amount,
        timestamp = if (taken.offer.day != null) taken.timestampBefore else timestamp,
        byHand = byHand.copy(
            amount = if (taken.offer.amount != null) taken.byHandBefore.amount else byHand.amount,
            date = if (taken.offer.day != null) taken.byHandBefore.date else byHand.date
        ),
        receipt = receipt.copy(taken = null)
    )
}

/** "From the receipt: 45.90 on December 24", with one button: to take it over, or to take that back. */
@Composable
internal fun ReceiptLine(state: AddTransactionUiState, actions: ReceiptActions, modifier: Modifier = Modifier) {
    val taken = state.receipt?.taken?.takeIf { it.canBeUndone(state) }
    val offer = taken?.offer ?: state.receiptOffer ?: return
    val unit = state.sourceWallet?.unit
    val amount = if (offer.amount != null && unit != null) formatOpenly(offer.amount, unit) else null
    val day = offer.day?.let { formatDate(PickerDates.fromPickerMillis(it * LocalDays.DAY_MILLIS, timeOfDayFrom = state.timestamp)) }
    val what = if (amount != null && day != null) stringResource(R.string.receipt_amount_and_day, amount, day) else amount ?: day ?: return
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        // Read out when it appears, because it does so by itself
        Column(modifier = Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
            Text(stringResource(R.string.receipt_says, what), style = MaterialTheme.typography.bodyMedium)
            if (!offer.isProven) {
                Text(stringResource(R.string.receipt_please_check), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        TextButton(onClick = if (taken == null) actions.onTake else actions.onUndo, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(if (taken == null) R.string.sentence_fill_in else R.string.action_undo))
        }
    }
}
