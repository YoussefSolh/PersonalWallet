package com.youssefsolh.personalwallet.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.youssefsolh.personalwallet.domain.model.Belonging
import com.youssefsolh.personalwallet.domain.model.BelongingKind
import com.youssefsolh.personalwallet.domain.model.BelongingValue
import java.math.BigDecimal

@Entity(tableName = "belongings", indices = [Index("userId")])
data class BelongingEntity(
    @PrimaryKey
    val id: String,
    val userId: String,
    val name: String,
    val kind: String,
    val currency: String,
    val note: String,
    val quantity: String?,
    val unit: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val isDeleted: Boolean
)

fun BelongingEntity.toDomain() = Belonging(
    id = id,
    name = name,
    kind = BelongingKind.valueOf(kind),
    currency = currency,
    note = note,
    quantity = quantity?.let { BigDecimal(it) },
    unit = unit,
    createdAt = createdAt,
    updatedAt = updatedAt,
    isDeleted = isDeleted
)

fun Belonging.toEntity(userId: String) = BelongingEntity(
    id = id,
    userId = userId,
    name = name,
    kind = kind.name,
    currency = currency,
    note = note,
    quantity = quantity?.toPlainString(),
    unit = unit,
    createdAt = createdAt,
    updatedAt = updatedAt,
    isDeleted = isDeleted
)

@Entity(tableName = "belonging_values", indices = [Index("userId"), Index("belongingId", "day", unique = true)])
data class BelongingValueEntity(
    @PrimaryKey
    val id: String,
    val userId: String,
    val belongingId: String,
    val day: Long,
    val value: String,
    val createdAt: Long
)

fun BelongingValueEntity.toDomain() = BelongingValue(
    id = id,
    belongingId = belongingId,
    day = day,
    value = BigDecimal(value),
    createdAt = createdAt
)

fun BelongingValue.toEntity(userId: String) = BelongingValueEntity(
    id = id,
    userId = userId,
    belongingId = belongingId,
    day = day,
    value = value.toPlainString(),
    createdAt = createdAt
)
