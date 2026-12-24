package com.youssefsolh.personalwallet.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import java.math.BigDecimal

@Entity(tableName = "wallets")
data class WalletEntity(
    @PrimaryKey
    val id: String,
    val userId: String,  // User ID for data isolation
    val name: String,
    val balance: String,
    val currency: String = "USD",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false,
    val openingBalance: String = "0",
    val kind: String = WalletKind.NORMAL.name,
    val goalAmount: String? = null,
    val goalDate: Long? = null,
    val isInTotal: Boolean = true
)

/**
 * A wallet with its currency's symbol and decimals from the currencies table.
 */
data class WalletWithCurrencySymbol(
    val id: String,
    val userId: String,
    val name: String,
    val balance: String,
    val currency: String,
    @ColumnInfo(name = "currencySymbol")
    val currencySymbol: String?,
    @ColumnInfo(name = "currencyDecimals")
    val currencyDecimals: Int?,
    val createdAt: Long,
    val updatedAt: Long,
    val isDeleted: Boolean,
    val openingBalance: String,
    val kind: String,
    val goalAmount: String?,
    val goalDate: Long?,
    val isInTotal: Boolean
)

fun WalletEntity.toDomain(): Wallet {
    return Wallet(
        id = id,
        name = name,
        balance = BigDecimal(balance),
        currency = currency,
        currencySymbol = currency,  // Its symbol is in another table
        createdAt = createdAt,
        updatedAt = updatedAt,
        isDeleted = isDeleted,
        openingBalance = BigDecimal(openingBalance),
        kind = WalletKind.valueOf(kind),
        goalAmount = goalAmount?.let { BigDecimal(it) },
        goalDate = goalDate,
        isInTotal = isInTotal
    )
}

fun WalletWithCurrencySymbol.toDomain(): Wallet {
    return Wallet(
        id = id,
        name = name,
        balance = BigDecimal(balance),
        currency = currency,
        // The code for a currency that is not in the table, which only an old backup can bring
        currencySymbol = currencySymbol ?: currency,
        createdAt = createdAt,
        updatedAt = updatedAt,
        isDeleted = isDeleted,
        openingBalance = BigDecimal(openingBalance),
        currencyDecimals = currencyDecimals ?: 2,
        kind = WalletKind.valueOf(kind),
        goalAmount = goalAmount?.let { BigDecimal(it) },
        goalDate = goalDate,
        isInTotal = isInTotal
    )
}

fun Wallet.toEntity(userId: String): WalletEntity {
    return WalletEntity(
        id = id,
        userId = userId,
        name = name,
        balance = balance.toString(),
        currency = currency,
        createdAt = createdAt,
        updatedAt = updatedAt,
        isDeleted = isDeleted,
        openingBalance = openingBalance.toPlainString(),
        kind = kind.name,
        goalAmount = goalAmount?.toPlainString(),
        goalDate = goalDate,
        isInTotal = isInTotal
    )
}