package com.youssefsolh.personalwallet.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.youssefsolh.personalwallet.domain.model.Budget
import java.math.BigDecimal

@Entity(tableName = "budgets", indices = [Index("userId")])
data class BudgetEntity(
    @PrimaryKey
    val id: String,
    val userId: String,
    val categoryId: String,
    val amount: String,
    val currency: String,
    val createdAt: Long,
    val updatedAt: Long
)

fun BudgetEntity.toDomain() = Budget(
    id = id,
    categoryId = categoryId,
    amount = BigDecimal(amount),
    currency = currency,
    createdAt = createdAt,
    updatedAt = updatedAt
)

fun Budget.toEntity(userId: String) = BudgetEntity(
    id = id,
    userId = userId,
    categoryId = categoryId,
    amount = amount.toPlainString(),
    currency = currency,
    createdAt = createdAt,
    updatedAt = updatedAt
)
