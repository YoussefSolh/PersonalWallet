package com.youssefsolh.personalwallet.domain.model

import kotlinx.serialization.Serializable
import java.math.BigDecimal

@Serializable
data class Transaction(
    val id: String,
    val amount: @Serializable(with = BigDecimalSerializer::class) BigDecimal,
    val type: TransactionType,
    val description: String,
    val categoryId: String,
    val fromWalletId: String?,
    val toWalletId: String?,
    val isDebt: Boolean = false,
    val debtSettled: Boolean = false,
    val relatedTransactionId: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false,

    // Multi-currency fields. The defaults are only for backups of the first versions, which knew
    // no currency. A new transaction gets them from its wallet, see WalletBalanceUpdater
    val originalCurrency: String = "USD", // ISO code of the wallet's currency, or of the expense when somebody else has paid
    val defaultCurrency: String = "USD", // ISO code of default currency at time of transaction
    val amountInDefaultCurrency: @Serializable(with = BigDecimalSerializer::class) BigDecimal = BigDecimal.ZERO, // Converted amount
    val exchangeRate: @Serializable(with = BigDecimalSerializer::class) BigDecimal = BigDecimal.ONE, // Immutable rate at time of transaction

    // Amount credited to toWalletId for transfers, in the destination wallet's currency.
    // Stored so edits and deletes reverse exactly what was credited.
    val destinationAmount: @Serializable(with = BigDecimalSerializer::class) BigDecimal? = null,
    /** The import it came with, so that an import can be undone as a whole. */
    val importId: String? = null,
    /** Ticked by the user after comparing it with a bank statement. */
    val isChecked: Boolean = false,
    /** Empty for a transaction in one category, see [shares]. */
    val parts: List<TransactionPart> = emptyList(),
    /** Names the user has given to transactions of several categories that belong together, a journey for example. */
    val tags: List<String> = emptyList(),
    /** The [DebitCard] it was paid with, if the user has said so. The money is in the wallet all the same. */
    val debitCardId: String? = null,
    /**
     * For an expense shared with friends: what was paid for all of them. [amount] is only the user's own part, and
     * nothing adds this up. What the others owe is in the debts that name the expense, see [PersonDebt.expenseId].
     */
    val sharedTotal: @Serializable(with = BigDecimalSerializer::class) BigDecimal? = null
)

/**
 * Whether somebody else has paid for this expense, so that it is in no wallet: the user owes them their part. It counts
 * as spent all the same. Its currency is in [Transaction.originalCurrency], because no wallet can tell it.
 */
val Transaction.isPaidByOthers: Boolean
    get() = type == TransactionType.EXPENSE && sharedTotal != null && fromWalletId == null && toWalletId == null

/**
 * What the user wrote about this transaction.
 *
 * Older versions stored text of their own in the description: "Debt Settlement: " in
 * front of a settlement's description, and "Balance adjustment" on adjustments. That
 * text is taken out here, so the screens can add their own wording in the device's
 * language.
 */
val Transaction.userDescription: String
    get() = when (categoryId) {
        SystemCategories.SETTLEMENT -> description.removePrefix("Debt Settlement: ")
        SystemCategories.ADJUSTMENT_INCOME, SystemCategories.ADJUSTMENT_EXPENSE ->
            if (description == "Balance adjustment") "" else description
        else -> description
    }.trim()

/**
 * The fee of a transfer: an expense that names the transfer in [Transaction.relatedTransactionId].
 * A debt between two wallets and what settles it name each other there as well, but both of those
 * are transfers themselves.
 */
val Transaction.isTransferFee: Boolean get() = type == TransactionType.EXPENSE && relatedTransactionId != null

/**
 * Whether the form can start as a copy of this transaction. Not when it belongs to a debt or to a
 * transfer, or the app booked it itself to correct a balance: those are made in other places.
 */
val Transaction.canBeRepeated: Boolean
    get() = !isDebt && !isTransferFee &&
        (categoryId !in SystemCategories.ids || categoryId in SystemCategories.plainTransferIds)
