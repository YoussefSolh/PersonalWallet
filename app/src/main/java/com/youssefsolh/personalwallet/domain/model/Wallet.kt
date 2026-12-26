package com.youssefsolh.personalwallet.domain.model

import kotlinx.serialization.Serializable
import java.math.BigDecimal

enum class WalletKind {
    /** Cash, a bank account, a card. */
    NORMAL,

    /** Money put aside for a goal. It is filled by transfers, like any other wallet. */
    SAVINGS,

    /** A credit card. What was spent with it makes its balance negative, and a transfer to it pays that back. */
    CARD,

    /** A savings goal the user has finished. It is empty, and stays so that its history can be read. */
    FINISHED_GOAL
}

@Serializable
data class Wallet(
    val id: String,
    val name: String,
    val balance: @Serializable(with = BigDecimalSerializer::class) BigDecimal,
    /** The default is only for backups of the first versions, which left the US dollar out. */
    val currency: String = "USD",
    /** What amounts in the wallet are written with, see [Currency.shownSymbol]. */
    val currencySymbol: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false,
    /**
     * What was in the wallet before its first transaction. It and the wallet's transactions
     * always add up to [balance].
     */
    val openingBalance: @Serializable(with = BigDecimalSerializer::class) BigDecimal = BigDecimal.ZERO,
    /** How many decimals the currency is written with. */
    val currencyDecimals: Int = 2,
    val kind: WalletKind = WalletKind.NORMAL,
    /** For [WalletKind.SAVINGS]: how much is to be saved, and until when. */
    val goalAmount: @Serializable(with = BigDecimalSerializer::class) BigDecimal? = null,
    val goalDate: Long? = null,
    /** False when the user leaves this wallet out of the total, a business account for example. */
    val isInTotal: Boolean = true,
    /** For [WalletKind.CARD]: how much may be owed at most, if the user has said so. */
    val creditLimit: @Serializable(with = BigDecimalSerializer::class) BigDecimal? = null,
    /** The day of the month on which the bill is made, 1 to 31. In a shorter month it is the last day. */
    val statementDay: Int? = null,
    /** The day of the month on which that bill has to be paid. */
    val dueDay: Int? = null,
    /** For [WalletKind.NORMAL]: what it is in real life. Null when the user has not said so. */
    val accountType: AccountType? = null,
    /** For [AccountType.SAVINGS_ACCOUNT]: percent a year. Without one there is no estimate of interest. */
    val interestRate: @Serializable(with = BigDecimalSerializer::class) BigDecimal? = null,
    /** How often the interest is paid, on which day of the month (in a shorter month the last one), ... */
    val interestEvery: InterestPeriod? = null,
    val interestDay: Int? = null,
    /** ... and, unless it is every month, in which one: 12 for March, June, September and December, or for December alone. */
    val interestMonth: Int? = null,
    /**
     * Interest up to this day, a number as in LocalDays, is no question any more: it was paid before the app knew the rate, or
     * the user has entered it, or said that it is there.
     */
    val interestSettledUntil: Long? = null,
    /** False for money that is not for everyday spending. It counts in the total, but not in what is left until pay day. */
    val isEveryday: Boolean = true,
    /** The user wants to know when there is less in it than this. */
    val lowBalance: @Serializable(with = BigDecimalSerializer::class) BigDecimal? = null,
    /** For [WalletKind.CARD]: reminders of its own, as JSON. Null for those that hold for all cards. */
    val cardReminders: String? = null,
    /**
     * For [WalletKind.CARD]: how much of what was owed when it was added is on the bill that had been made by then.
     * Null when nobody has said: then all of it is on the bill after that day.
     */
    val openingOnBill: @Serializable(with = BigDecimalSerializer::class) BigDecimal? = null,
    /** The user has compared it with the bank up to this day, a number as in LocalDays. */
    val checkedUntil: Long? = null
) {
    /** How amounts in the wallet are written. */
    val unit: MoneyUnit get() = MoneyUnit(currencySymbol, currencyDecimals)
}
