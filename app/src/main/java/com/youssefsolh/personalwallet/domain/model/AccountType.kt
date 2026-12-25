package com.youssefsolh.personalwallet.domain.model

/**
 * What an ordinary wallet is in real life. It decides which questions its form asks and nothing about its money: the
 * balance of each is what it began with and its transactions. A credit card is a [WalletKind] of its own.
 */
enum class AccountType {
    CASH,
    BANK,

    /** Money at a bank that earns interest. A savings goal is something else: [WalletKind.SAVINGS]. */
    SAVINGS_ACCOUNT,

    /** It has money of its own, unlike a [DebitCard]. */
    PREPAID_CARD,
    E_WALLET,
    OTHER
}

/** How often a savings account gets its interest. */
enum class InterestPeriod(val months: Int) { MONTH(1), QUARTER(3), YEAR(12) }
