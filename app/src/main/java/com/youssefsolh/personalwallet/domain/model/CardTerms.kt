package com.youssefsolh.personalwallet.domain.model

import java.math.BigDecimal

/** What the bank and the user have agreed on for a credit card, as far as the user has said it. */
data class CardTerms(
    /** How much may be owed at most. */
    val limit: BigDecimal? = null,
    /** From 1 to 31, see [Wallet.statementDay]. */
    val statementDay: Int? = null,
    /** From 1 to 31, see [Wallet.dueDay]. Without a [statementDay] there is no bill that it could be about. */
    val dueDay: Int? = null,
    /** How much of what is owed at the start is on the bill made before, see [Wallet.openingOnBill]. Null leaves it as it is. */
    val openingOnBill: BigDecimal? = null
) {
    companion object {
        val DAYS = 1..31
    }
}

fun Wallet.asCard(terms: CardTerms): Wallet = copy(
    kind = WalletKind.CARD,
    creditLimit = terms.limit,
    statementDay = terms.statementDay,
    dueDay = terms.dueDay,
    openingOnBill = terms.openingOnBill ?: openingOnBill
)
