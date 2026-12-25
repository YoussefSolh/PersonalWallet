package com.youssefsolh.personalwallet.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.youssefsolh.personalwallet.domain.model.DebitCard

@Entity(tableName = "debit_cards", indices = [Index("userId")])
data class DebitCardEntity(
    @PrimaryKey
    val id: String,
    val userId: String,
    val walletId: String,
    val name: String,
    val expiry: Int?,
    val isActive: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val isDeleted: Boolean
)

fun DebitCardEntity.toDomain() = DebitCard(
    id = id,
    walletId = walletId,
    name = name,
    expiry = expiry,
    isActive = isActive,
    createdAt = createdAt,
    updatedAt = updatedAt,
    isDeleted = isDeleted
)

fun DebitCard.toEntity(userId: String) = DebitCardEntity(
    id = id,
    userId = userId,
    walletId = walletId,
    name = name,
    expiry = expiry,
    isActive = isActive,
    createdAt = createdAt,
    updatedAt = updatedAt,
    isDeleted = isDeleted
)
