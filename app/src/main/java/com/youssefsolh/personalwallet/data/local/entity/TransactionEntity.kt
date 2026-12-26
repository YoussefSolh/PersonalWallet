package com.youssefsolh.personalwallet.data.local.entity

import androidx.room.Index
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionPart
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.util.tidyTags
import kotlinx.serialization.json.Json
import java.math.BigDecimal

@Entity(
    tableName = "transactions",
    indices = [
        // For the lists, the newest first, of everything and of one wallet, and for the reports
        Index("userId", "timestamp"), Index("fromWalletId", "timestamp"), Index("toWalletId", "timestamp"),
        // For what belongs together. Most rows have nothing here, which takes hardly any room
        Index("relatedTransactionId"), Index("importId"), Index("isDebt"),
        Index("tags"), Index("parts"), Index("debitCardId"),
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
    val originalCurrency: String = "USD",  // ISO code (USD, EUR, etc.) - currency of the wallet, or of the expense when it is in none

    @ColumnInfo(name = "default_currency")
    val defaultCurrency: String = "USD",  // ISO code of default currency at time of transaction

    @ColumnInfo(name = "amount_in_default_currency")
    val amountInDefaultCurrency: String = "0.0",  // Converted amount (stored as String for precision)

    @ColumnInfo(name = "exchange_rate")
    val exchangeRate: String = "1.0",  // Rate used for conversion (immutable, stored as String for precision)

    @ColumnInfo(name = "destination_amount")
    val destinationAmount: String? = null,  // Amount credited to toWalletId for transfers
    val importId: String? = null,
    val isChecked: Boolean = false,
    /** As JSON. In the row itself, so that they can neither get lost nor stay behind when it is deleted, copied or put back. */
    val parts: String? = null,
    /** Each between two line feeds, so that one can be looked for as a whole: see [tagsToText]. */
    val tags: String? = null,
    val debitCardId: String? = null,
    val sharedTotal: String? = null
)

private val json = Json { ignoreUnknownKeys = true }

/** Null for none, as in nearly every row. */
fun partsToText(parts: List<TransactionPart>): String? = parts.ifEmpty { null }?.let { json.encodeToString(it) }

internal fun partsFromText(text: String?): List<TransactionPart> = text?.let { json.decodeFromString(it) } ?: emptyList()

const val TAG_BOUNDARY = "\n"

/** Everything that is stored comes through here, so this is where the limits of tags hold. Null for none. */
fun tagsToText(tags: List<String>): String? =
    tags.tidyTags().ifEmpty { null }
        ?.joinToString(TAG_BOUNDARY, prefix = TAG_BOUNDARY, postfix = TAG_BOUNDARY)

fun tagsFromText(text: String?): List<String> = text?.split(TAG_BOUNDARY)?.filter { it.isNotEmpty() } ?: emptyList()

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
        isChecked = isChecked,
        parts = partsFromText(parts),
        tags = tagsFromText(tags),
        debitCardId = debitCardId,
        sharedTotal = sharedTotal?.let { BigDecimal(it) }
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
        isChecked = isChecked,
        parts = partsToText(parts),
        tags = tagsToText(tags),
        debitCardId = debitCardId,
        sharedTotal = sharedTotal?.toPlainString()
    )
}