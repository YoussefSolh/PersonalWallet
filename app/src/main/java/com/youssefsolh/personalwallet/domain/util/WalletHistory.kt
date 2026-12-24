package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import java.math.BigDecimal

/** What these transactions changed in each wallet's balance, by wallet id and in the wallet's own currency. */
fun Iterable<Transaction>.changesByWallet(): Map<String, BigDecimal> {
    val changes = mutableMapOf<String, BigDecimal>()
    fun add(walletId: String?, change: BigDecimal) {
        if (walletId != null) changes[walletId] = (changes[walletId] ?: BigDecimal.ZERO) + change
    }
    for (transaction in this) {
        if (transaction.type != TransactionType.INCOME) add(transaction.fromWalletId, transaction.amount.negate())
        when (transaction.type) {
            TransactionType.INCOME -> add(transaction.toWalletId, transaction.amount)
            // Rows from before the credited amount was stored credited the same amount
            TransactionType.TRANSFER -> add(transaction.toWalletId, transaction.destinationAmount ?: transaction.amount)
            TransactionType.EXPENSE -> Unit
        }
    }
    return changes
}

/**
 * Whether this can be put back the way it was stored. [from] and [to] are what its wallets are by now, null
 * for one that was deleted. With another currency the same number would be another amount of money there.
 */
fun Transaction.canReturnTo(from: Wallet?, to: Wallet?): Boolean {
    val counting = if (type == TransactionType.INCOME) to else from
    return (from != null || to != null) && (counting == null || counting.currency == originalCurrency)
}
