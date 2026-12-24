package com.youssefsolh.personalwallet.domain.model

import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import java.math.BigDecimal

/**
 * A transaction as one wallet sees it: with its category, and with the direction and
 * amount worked out from that wallet's side.
 */
data class TransactionWithCategory(
    val transaction: Transaction,
    val category: Category?,
    /** The wallet whose list this row is in. */
    val currentWalletId: String,
    /** How that wallet's amounts are written; every amount below is in its currency. */
    val unit: MoneyUnit = MoneyUnit(symbol = ""),
    /** For a transfer, the name of the wallet on the other side, when it still exists. */
    val otherWalletName: String? = null
) {
    /** True when money comes into the wallet being viewed. */
    val isIncoming: Boolean
        get() = when (transaction.type) {
            TransactionType.INCOME -> true
            TransactionType.EXPENSE -> false
            TransactionType.TRANSFER -> transaction.toWalletId == currentWalletId
        }

    /** Amount in the viewed wallet's currency: an incoming transfer shows what was credited. */
    val amountInWallet: BigDecimal
        get() = if (transaction.type == TransactionType.TRANSFER && isIncoming) {
            transaction.destinationAmount ?: transaction.amount
        } else {
            transaction.amount
        }

    /** The amount with a "+" or "-" in front, e.g. "-$50.00". */
    val displayAmount: String
        get() = MoneyFormatter.formatSigned(amountInWallet, unit, isIncoming)
}
