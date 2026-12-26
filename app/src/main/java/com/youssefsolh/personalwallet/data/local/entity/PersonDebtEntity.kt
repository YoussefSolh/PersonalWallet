package com.youssefsolh.personalwallet.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import java.math.BigDecimal

@Entity(tableName = "person_debts", indices = [Index("userId"), Index("expenseId")])
data class PersonDebtEntity(
    @PrimaryKey
    val id: String,
    val userId: String,
    val person: String,
    val direction: String,
    val amount: String,
    val currency: String,
    val description: String,
    val date: Long,
    val dueDate: Long?,
    val transactionId: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val expenseId: String? = null,
    val isDeleted: Boolean = false
)

@Entity(tableName = "debt_payments", indices = [Index("userId"), Index("debtId"), Index("setOffId")])
data class DebtPaymentEntity(
    @PrimaryKey
    val id: String,
    val userId: String,
    val debtId: String,
    val amount: String,
    val date: Long,
    val transactionId: String?,
    val createdAt: Long,
    /** The same in both halves of what was set off. */
    val setOffId: String? = null
)

fun PersonDebtEntity.toDomain() = PersonDebt(
    id = id,
    person = person,
    direction = DebtDirection.valueOf(direction),
    amount = BigDecimal(amount),
    currency = currency,
    description = description,
    date = date,
    dueDate = dueDate,
    transactionId = transactionId,
    createdAt = createdAt,
    updatedAt = updatedAt,
    expenseId = expenseId,
    isDeleted = isDeleted
)

fun PersonDebt.toEntity(userId: String) = PersonDebtEntity(
    id = id,
    userId = userId,
    person = person,
    direction = direction.name,
    amount = amount.toPlainString(),
    currency = currency,
    description = description,
    date = date,
    dueDate = dueDate,
    transactionId = transactionId,
    createdAt = createdAt,
    updatedAt = updatedAt,
    expenseId = expenseId,
    isDeleted = isDeleted
)

fun DebtPaymentEntity.toDomain() = DebtPayment(
    id = id,
    debtId = debtId,
    amount = BigDecimal(amount),
    date = date,
    transactionId = transactionId,
    createdAt = createdAt,
    setOffId = setOffId
)

fun DebtPayment.toEntity(userId: String) = DebtPaymentEntity(
    id = id,
    userId = userId,
    debtId = debtId,
    amount = amount.toPlainString(),
    date = date,
    transactionId = transactionId,
    createdAt = createdAt,
    setOffId = setOffId
)
