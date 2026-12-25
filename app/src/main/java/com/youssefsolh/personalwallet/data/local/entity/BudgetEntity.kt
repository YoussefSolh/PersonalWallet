package com.youssefsolh.personalwallet.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.BudgetPeriod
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
    val updatedAt: Long,
    val period: String = BudgetPeriod.MONTH.name,
    val startDate: Long? = null,
    val carriesOver: Boolean = false
)

fun BudgetEntity.toDomain() = Budget(
    id = id,
    categoryId = categoryId,
    amount = BigDecimal(amount),
    currency = currency,
    createdAt = createdAt,
    updatedAt = updatedAt,
    period = BudgetPeriod.valueOf(period),
    startDate = startDate,
    carriesOver = carriesOver
)

fun Budget.toEntity(userId: String) = BudgetEntity(
    id = id,
    userId = userId,
    categoryId = categoryId,
    amount = amount.toPlainString(),
    currency = currency,
    createdAt = createdAt,
    updatedAt = updatedAt,
    period = period.name,
    startDate = startDate,
    carriesOver = carriesOver
)
