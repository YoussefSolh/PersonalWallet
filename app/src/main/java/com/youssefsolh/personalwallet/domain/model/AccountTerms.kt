package com.youssefsolh.personalwallet.domain.model

import java.math.BigDecimal

/** What the user has said about an ordinary wallet, besides its name and its balance. */
data class AccountTerms(
    /** Null when they have not said what it is. */
    val type: AccountType? = null,
    /** Only for a savings account with a rate. */
    val interest: InterestTerms? = null,
    val isEveryday: Boolean = true,
    val lowBalance: BigDecimal? = null
)

data class InterestTerms(
    /** Percent a year. */
    val rate: BigDecimal,
    val every: InterestPeriod,
    /** From 1 to 31, see [Wallet.interestDay]. */
    val day: Int,
    /** From 1 to 12, see [Wallet.interestMonth]. */
    val month: Int
)

fun Wallet.asAccount(terms: AccountTerms): Wallet = copy(
    kind = WalletKind.NORMAL,
    accountType = terms.type,
    interestRate = terms.interest?.rate,
    interestEvery = terms.interest?.every,
    interestDay = terms.interest?.day,
    interestMonth = terms.interest?.month,
    isEveryday = terms.isEveryday,
    lowBalance = terms.lowBalance
)
