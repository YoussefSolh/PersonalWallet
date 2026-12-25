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
    val dueDay: Int? = null
) {
    /** How amounts in the wallet are written. */
    val unit: MoneyUnit get() = MoneyUnit(currencySymbol, currencyDecimals)
}
