package com.youssefsolh.personalwallet.domain.model

import kotlinx.serialization.Serializable

/**
 * A card that pays from an account. It has no money of its own: what is paid with it is a transaction of the account
 * that names the card in [Transaction.debitCardId]. Its number is never asked for. A card that pays from two accounts,
 * one in dollars and one in pounds, is there once for each.
 */
@Serializable
data class DebitCard(
    val id: String,
    /** The account it pays from. It stays the same, because the transactions of the card are in that account. */
    val walletId: String,
    val name: String,
    /** The last month it can be used in, as year * 100 + month: 202811. */
    val expiry: Int? = null,
    /** False for one that is not offered any more, because it is blocked for example. */
    val isActive: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    /** A deleted one is kept as long as a transaction names it, also a recurring one. */
    val isDeleted: Boolean = false
) {
    /** Whether something new can be paid with it. */
    val isUsable: Boolean get() = isActive && !isDeleted

    companion object {
        fun isExpiry(yearAndMonth: Int): Boolean = yearAndMonth / 100 in 2000..2199 && yearAndMonth % 100 in 1..12
    }
}

/** The account that a debit card of the rule has to belong to. */
val RecurringTransaction.debitCardWalletId: String?
    get() = if (type == TransactionType.INCOME) toWalletId else fromWalletId

/** The account that a debit card has to belong to, if this was paid with one, taken out with one or refunded to one. */
val Transaction.debitCardWalletId: String?
    get() = if (type == TransactionType.INCOME) toWalletId else fromWalletId
