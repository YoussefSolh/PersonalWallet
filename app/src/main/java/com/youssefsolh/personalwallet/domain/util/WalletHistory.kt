package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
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
