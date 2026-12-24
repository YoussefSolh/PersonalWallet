package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionAmount
import com.youssefsolh.personalwallet.domain.model.TransactionType
import java.math.BigDecimal

/** What these transactions changed in each wallet's balance, by wallet id and in the wallet's own currency. */
fun Iterable<Transaction>.changesByWallet(): Map<String, BigDecimal> = WalletChanges().also { changes ->
    forEach { changes.add(it.type, it.amount, it.fromWalletId, it.toWalletId, it.destinationAmount) }
}.byWallet

/** The same from no more than their amounts, for the whole history. */
@JvmName("changesOfAmountsByWallet")
fun Iterable<TransactionAmount>.changesByWallet(): Map<String, BigDecimal> = WalletChanges().also { changes ->
    forEach { changes.add(it.type, it.amount, it.fromWalletId, it.toWalletId, it.destinationAmount) }
}.byWallet

private class WalletChanges {
    val byWallet = mutableMapOf<String, BigDecimal>()

    fun add(type: TransactionType, amount: BigDecimal, fromWalletId: String?, toWalletId: String?, destinationAmount: BigDecimal?) {
        if (type != TransactionType.INCOME) add(fromWalletId, amount.negate())
        when (type) {
            TransactionType.INCOME -> add(toWalletId, amount)
            // Rows from before the credited amount was stored credited the same amount
            TransactionType.TRANSFER -> add(toWalletId, destinationAmount ?: amount)
            TransactionType.EXPENSE -> Unit
        }
    }

    private fun add(walletId: String?, change: BigDecimal) {
        if (walletId != null) byWallet[walletId] = (byWallet[walletId] ?: BigDecimal.ZERO) + change
    }
}
