package com.youssefsolh.personalwallet.data.local.entity

import androidx.room.Index
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import java.math.BigDecimal

@Entity(
    tableName = "transactions",
    indices = [
        // For the lists, the newest first, of everything and of one wallet, and for the reports
        Index("userId", "timestamp"), Index("fromWalletId", "timestamp"), Index("toWalletId", "timestamp"),
        // For what belongs together. Most rows have nothing here, which takes hardly any room
        Index("relatedTransactionId"), Index("importId"), Index("isDebt"),
        // For what has changed since some time, a copy for example
        Index("updatedAt")
    ]
)
data class TransactionEntity(
    @PrimaryKey
    val id: String,
    val userId: String,  // User ID for data isolation
    val amount: String,
    val type: String,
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

    // Multi-currency fields
    @ColumnInfo(name = "original_currency")
    val originalCurrency: String = "USD",  // ISO code (USD, EUR, etc.) - currency of the wallet

    @ColumnInfo(name = "default_currency")
    val defaultCurrency: String = "USD",  // ISO code of default currency at time of transaction

    @ColumnInfo(name = "amount_in_default_currency")
    val amountInDefaultCurrency: String = "0.0",  // Converted amount (stored as String for precision)

    @ColumnInfo(name = "exchange_rate")
    val exchangeRate: String = "1.0",  // Rate used for conversion (immutable, stored as String for precision)

    @ColumnInfo(name = "destination_amount")
    val destinationAmount: String? = null,  // Amount credited to toWalletId for transfers
    val importId: String? = null,
    val isChecked: Boolean = false
)

fun TransactionEntity.toDomain(): Transaction {
    return Transaction(
        id = id,
        amount = BigDecimal(amount),
        type = TransactionType.valueOf(type),
        description = description,
        categoryId = categoryId,
        fromWalletId = fromWalletId,
        toWalletId = toWalletId,
        isDebt = isDebt,
        debtSettled = debtSettled,
        relatedTransactionId = relatedTransactionId,
        timestamp = timestamp,
        createdAt = createdAt,
        updatedAt = updatedAt,
        isDeleted = isDeleted,
        originalCurrency = originalCurrency,
        defaultCurrency = defaultCurrency,
        amountInDefaultCurrency = BigDecimal(amountInDefaultCurrency),
        exchangeRate = BigDecimal(exchangeRate),
        destinationAmount = destinationAmount?.let { BigDecimal(it) },
        importId = importId,
        isChecked = isChecked
    )
}

fun Transaction.toEntity(userId: String): TransactionEntity {
    return TransactionEntity(
        id = id,
        userId = userId,
        amount = amount.toString(),
        type = type.name,
        description = description,
        categoryId = categoryId,
        fromWalletId = fromWalletId,
        toWalletId = toWalletId,
        isDebt = isDebt,
        debtSettled = debtSettled,
        relatedTransactionId = relatedTransactionId,
        timestamp = timestamp,
        createdAt = createdAt,
        updatedAt = updatedAt,
        isDeleted = isDeleted,
        originalCurrency = originalCurrency,
        defaultCurrency = defaultCurrency,
        amountInDefaultCurrency = amountInDefaultCurrency.toString(),
        exchangeRate = exchangeRate.toString(),
        destinationAmount = destinationAmount?.toPlainString(),
        importId = importId,
        isChecked = isChecked
    )
}