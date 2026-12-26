package com.youssefsolh.personalwallet.presentation.home

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.ListedTransaction
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.TransactionDay
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.isPaidByOthers
import com.youssefsolh.personalwallet.domain.model.userDescription
import com.youssefsolh.personalwallet.presentation.tags.tagsInList
import com.youssefsolh.personalwallet.presentation.ui.common.categoryNames
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.common.formatSignedMoney
import com.youssefsolh.personalwallet.presentation.ui.common.goalName
import com.youssefsolh.personalwallet.presentation.ui.common.labelRes
import com.youssefsolh.personalwallet.presentation.ui.common.markedWhileOpen
import com.youssefsolh.personalwallet.presentation.ui.common.opening
import com.youssefsolh.personalwallet.presentation.ui.common.ownDirection
import com.youssefsolh.personalwallet.presentation.ui.common.transactionTitle
import com.youssefsolh.personalwallet.presentation.ui.icons.CategoryAvatar
import com.youssefsolh.personalwallet.ui.theme.LocalDrawnIcons
import com.youssefsolh.personalwallet.ui.theme.moneyColors
import java.math.BigDecimal

/**
 * The days of a list, each with its date, its total and its transactions. Every list of the app
 * is made of these.
 */
fun LazyListScope.transactionDays(
    days: List<TransactionDay>,
    unit: MoneyUnit,
    today: Long,
    onOpen: (ListedTransaction) -> Unit,
    /** Not in the list of one wallet, where it would say the same on every line. */
    showWallet: Boolean = true
) {
    days.forEach { day ->
        item(key = day.start, contentType = "day") { DayHeader(day, unit, today) } // not UI text
        items(day.rows, key = { it.id }, contentType = { "transaction" }) { row -> // not UI text
            TransactionRow(
                row = row,
                onClick = opening(row.id) { onOpen(row) },
                modifier = Modifier.markedWhileOpen(row.id),
                showWallet = showWallet
            )
        }
    }
}

@Composable
fun DayHeader(day: TransactionDay, unit: MoneyUnit, today: Long) {
    val date = dayLabel(day.start, today)
    val total = day.total?.let { formatChange(it, unit) }
    val description = if (total == null) date else stringResource(R.string.cd_day_total, date, total)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clearAndSetSemantics {
                heading()
                contentDescription = description
            }
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = date,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (total != null) {
            Text(
                text = total,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** One transaction, the same in every list: what it was, where it belongs, and how much. */
@Composable
fun TransactionRow(
    row: ListedTransaction,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showWallet: Boolean = true,
    /** Its date, where it is not below the heading of a day. */
    date: String? = null,
    /** Something else about it, below where it belongs. */
    more: String? = null,
    /** False where a check box stands in front of the line: then that says whether it is ticked. */
    showPicture: Boolean = true,
    /** Whether it is chosen, in a list to choose several from. */
    isChosen: Boolean? = null
) {
    val item = row.item
    // A tick is about the wallet the user has compared with the bank
    val showTick = item.transaction.isChecked && !showWallet && showPicture
    val title = transactionTitle(item)
    // In a list of one category, only what belongs there counts. Below it stands how much the whole transaction was
    val whole = row.countedAmount?.let { stringResource(R.string.split_of, unsignedAmountText(row)) } ?: partOfBill(row)
    val amount = row.countedAmount?.let { formatSignedMoney(it, item.unit, item.isIncoming) } ?: amountText(row)
    val spokenAmount = row.countedAmount?.let { formatMoney(it, item.unit) } ?: unsignedAmountText(row)
    val where = whereItBelongs(row, showWallet).let { where ->
        // Next to a category and a wallet, or to the two wallets of a transfer, there is no room for a tag
        if (where.size > 1 || item.transaction.type == TransactionType.TRANSFER) where else where + listOfNotNull(tagsInList(item.transaction.tags))
    }
    val separator = stringResource(R.string.list_separator)
    val sharedWith = sharedWith(row)
    val lineBelow = listOfNotNull(sharedWith, more).joinToString(" · ").ifEmpty { null }
    MoneyRow(
        title = title,
        amount = amount,
        description = listOfNotNull(
            title,
            stringResource(R.string.cd_transaction_amount, stringResource(item.transaction.type.labelRes()), spokenAmount),
            whole,
            where.takeIf { it.isNotEmpty() }?.joinToString(separator),
            sharedWith,
            more,
            date,
            stringResource(R.string.cd_transaction_with_photo).takeIf { row.hasPhoto },
            stringResource(R.string.cd_compare_found).takeIf { showTick }
        ).joinToString(separator),
        onClick = onClick,
        modifier = modifier,
        subtitle = where.joinToString(" · "),
        details = lineBelow?.let {
            { Text(text = it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        },
        amountColor = amountColor(row),
        note = date ?: whole ?: arrivedText(row),
        marks = listOfNotNull(R.drawable.symbol_attach_file.takeIf { row.hasPhoto }, R.drawable.symbol_check.takeIf { showTick }),
        isChosen = isChosen,
        leading = if (showPicture) {
            { CategoryAvatar(icon = item.category?.icon ?: "💰", colorHex = item.category?.color, size = 36.dp) }
        } else {
            null
        }
    )
}

/** Next to all that was paid for a bill, the user's own part. Next to only that part, what the bill was. */
@Composable
private fun partOfBill(row: ListedTransaction): String? {
    val total = row.item.transaction.sharedTotal ?: return null
    return if ((row.sharing?.lentHere?.signum() ?: 0) > 0) {
        stringResource(R.string.share_my_part, formatMoney(row.item.transaction.amount, row.item.unit))
    } else {
        stringResource(R.string.split_of, formatMoney(total, row.item.unit))
    }
}

/** "Split with 3 people". When somebody else has paid, their name stands in place of the wallet. */
@Composable
private fun sharedWith(row: ListedTransaction): String? {
    val people = row.sharing?.debts?.size?.takeIf { it > 0 && !row.item.transaction.isPaidByOthers } ?: return null
    return pluralStringResource(R.plurals.share_with, people, people)
}

/** The second line: the category unless the title says it already, the wallet or both of them, and a debt's status. */
@Composable
private fun whereItBelongs(row: ListedTransaction, showWallet: Boolean): List<String> {
    val transaction = row.item.transaction
    return listOfNotNull(
        when {
            transaction.type == TransactionType.TRANSFER -> transferRoute(row)
            transaction.userDescription.isEmpty() -> null
            else -> categoryNames(row.item)
        },
        when {
            transaction.type == TransactionType.TRANSFER || !showWallet && !transaction.isPaidByOthers -> null
            else -> ownWalletName(row)
        },
        when {
            !transaction.isDebt -> null
            transaction.debtSettled -> stringResource(R.string.transaction_debt_settled)
            else -> stringResource(R.string.transaction_debt_open)
        }
    )
}

/** The wallet of an income or an expense. */
@Composable
internal fun ownWalletName(row: ListedTransaction): String =
    row.fromName() ?: row.toName() ?: row.sharing?.payer?.let { stringResource(R.string.share_paid_by, it) }
        ?: stringResource(if (row.item.transaction.isPaidByOthers) R.string.share_other_paid else R.string.wallet_deleted_name)

@Composable
private fun ListedTransaction.fromName() = fromWalletName?.let { if (isFromGoal) goalName(it, LocalDrawnIcons.current) else it }

@Composable
private fun ListedTransaction.toName() = toWalletName?.let { if (isToGoal) goalName(it, LocalDrawnIcons.current) else it }

/** "Everyday account → Savings" */
@Composable
fun transferRoute(row: ListedTransaction): String {
    val deleted = stringResource(R.string.wallet_deleted_name)
    return stringResource(
        R.string.transfer_route,
        ownDirection(row.fromName() ?: deleted),
        ownDirection(row.toName() ?: deleted)
    )
}

/** With "+" or "-" when money came in or went out, without a sign when it only moved. */
fun amountText(row: ListedTransaction): String =
    if (row.isInOrOut) formatSignedMoney(row.amount, row.item.unit, row.item.isIncoming) else unsignedAmountText(row)

private fun unsignedAmountText(row: ListedTransaction): String = formatMoney(row.amount, row.item.unit)

/** What arrived, when it was changed into another currency on the way. */
fun arrivedText(row: ListedTransaction): String? =
    row.arrivedUnit?.let { unit -> row.item.transaction.destinationAmount?.let { formatMoney(it, unit) } }

/** One colour for money in, one for money out, one for money that moved. The sign and the words say the same. */
@Composable
fun amountColor(row: ListedTransaction): Color = when {
    row.item.transaction.type == TransactionType.TRANSFER -> MaterialTheme.moneyColors.transfer
    row.item.isIncoming -> MaterialTheme.moneyColors.income
    else -> MaterialTheme.moneyColors.expense
}

/** What came in, less what went out: "+$20.00", "-$84.30", or "$0.00" when both were the same. */
fun formatChange(amount: BigDecimal, unit: MoneyUnit): String = if (amount.signum() == 0) {
    formatMoney(amount, unit)
} else {
    formatSignedMoney(amount, unit, incoming = amount.signum() > 0)
}
