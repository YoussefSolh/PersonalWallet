package com.youssefsolh.personalwallet.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.youssefsolh.personalwallet.domain.model.AccountType
import com.youssefsolh.personalwallet.domain.model.InterestPeriod
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals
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
    val isInTotal: Boolean = true,
    val creditLimit: String? = null,
    val statementDay: Int? = null,
    val dueDay: Int? = null,
    val accountType: String? = null,
    val interestRate: String? = null,
    val interestEvery: String? = null,
    val interestDay: Int? = null,
    val interestMonth: Int? = null,
    val interestSettledUntil: Long? = null,
    val isEveryday: Boolean = true,
    val lowBalance: String? = null,
    val cardReminders: String? = null,
    val openingOnBill: String? = null,
    val checkedUntil: Long? = null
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
    val isInTotal: Boolean,
    val creditLimit: String? = null,
    val statementDay: Int? = null,
    val dueDay: Int? = null,
    val accountType: String? = null,
    val interestRate: String? = null,
    val interestEvery: String? = null,
    val interestDay: Int? = null,
    val interestMonth: Int? = null,
    val interestSettledUntil: Long? = null,
    val isEveryday: Boolean = true,
    val lowBalance: String? = null,
    val cardReminders: String? = null,
    val openingOnBill: String? = null,
    val checkedUntil: Long? = null
)

fun WalletWithCurrencySymbol.toDomain(): Wallet {
    return Wallet(
        id = id,
        name = name,
        balance = BigDecimal(balance),
        currency = currency,
        // Without a row of its own a currency is still better known by its code than by no symbol
        currencySymbol = currencySymbol ?: currency,
        createdAt = createdAt,
        updatedAt = updatedAt,
        isDeleted = isDeleted,
        openingBalance = BigDecimal(openingBalance),
        currencyDecimals = currencyDecimals ?: CurrencyDecimals.of(currency),
        kind = WalletKind.valueOf(kind),
        goalAmount = goalAmount?.let { BigDecimal(it) },
        goalDate = goalDate,
        isInTotal = isInTotal,
        creditLimit = creditLimit?.let { BigDecimal(it) },
        statementDay = statementDay,
        dueDay = dueDay,
        accountType = accountType?.let { AccountType.valueOf(it) },
        interestRate = interestRate?.let { BigDecimal(it) },
        interestEvery = interestEvery?.let { InterestPeriod.valueOf(it) },
        interestDay = interestDay,
        interestMonth = interestMonth,
        interestSettledUntil = interestSettledUntil,
        isEveryday = isEveryday,
        lowBalance = lowBalance?.let { BigDecimal(it) },
        cardReminders = cardReminders,
        openingOnBill = openingOnBill?.let { BigDecimal(it) },
        checkedUntil = checkedUntil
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
        isInTotal = isInTotal,
        creditLimit = creditLimit?.toPlainString(),
        statementDay = statementDay,
        dueDay = dueDay,
        accountType = accountType?.name,
        interestRate = interestRate?.toPlainString(),
        interestEvery = interestEvery?.name,
        interestDay = interestDay,
        interestMonth = interestMonth,
        interestSettledUntil = interestSettledUntil,
        isEveryday = isEveryday,
        lowBalance = lowBalance?.toPlainString(),
        cardReminders = cardReminders,
        openingOnBill = openingOnBill?.toPlainString(),
        checkedUntil = checkedUntil
    )
}