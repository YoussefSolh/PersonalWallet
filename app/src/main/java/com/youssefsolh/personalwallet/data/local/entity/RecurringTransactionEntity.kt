package com.youssefsolh.personalwallet.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.util.withStorableDates
import java.math.BigDecimal

@Entity(tableName = "recurring_transactions", indices = [Index("userId")])
data class RecurringTransactionEntity(
    @PrimaryKey
    val id: String,
    val userId: String,
    val amount: String,
    val type: String,
    val description: String,
    val categoryId: String,
    val fromWalletId: String?,
    val toWalletId: String?,
    val frequency: String,
    val startDate: Long,
    val nextIndex: Int,
    val isPaused: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val endDate: Long? = null,
    val asksFirst: Boolean = false,
    val instalmentTotal: String? = null,
    val debitCardId: String? = null,
    val isSubscription: Boolean = false,
    val trialEndsOn: Long? = null,
    val previousAmount: String? = null,
    val amountChangedOn: Long? = null
)

/** The database can still hold a rule with dates too far away that 0.7.0 has made, see [withStorableDates]. */
fun RecurringTransactionEntity.toDomain() = RecurringTransaction(
    id = id,
    amount = BigDecimal(amount),
    type = TransactionType.valueOf(type),
    description = description,
    categoryId = categoryId,
    fromWalletId = fromWalletId,
    toWalletId = toWalletId,
    frequency = RecurrenceFrequency.valueOf(frequency),
    startDate = startDate,
    nextIndex = nextIndex,
    isPaused = isPaused,
    createdAt = createdAt,
    updatedAt = updatedAt,
    endDate = endDate,
    asksFirst = asksFirst,
    instalmentTotal = instalmentTotal?.let { BigDecimal(it) },
    debitCardId = debitCardId,
    isSubscription = isSubscription,
    trialEndsOn = trialEndsOn,
    previousAmount = previousAmount?.let { BigDecimal(it) },
    amountChangedOn = amountChangedOn
).withStorableDates()

fun RecurringTransaction.toEntity(userId: String) = RecurringTransactionEntity(
    id = id,
    userId = userId,
    amount = amount.toPlainString(),
    type = type.name,
    description = description,
    categoryId = categoryId,
    fromWalletId = fromWalletId,
    toWalletId = toWalletId,
    frequency = frequency.name,
    startDate = startDate,
    nextIndex = nextIndex,
    isPaused = isPaused,
    createdAt = createdAt,
    updatedAt = updatedAt,
    endDate = endDate,
    asksFirst = asksFirst,
    instalmentTotal = instalmentTotal?.toPlainString(),
    debitCardId = debitCardId,
    isSubscription = isSubscription,
    trialEndsOn = trialEndsOn,
    previousAmount = previousAmount?.toPlainString(),
    amountChangedOn = amountChangedOn
)
