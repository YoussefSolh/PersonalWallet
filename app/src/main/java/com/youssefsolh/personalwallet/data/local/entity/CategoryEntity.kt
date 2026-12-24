package com.youssefsolh.personalwallet.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.TransactionType

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey
    val id: String,
    val userId: String,  // User ID for data isolation
    val name: String,
    val icon: String,
    val color: String,
    val type: String,
    val isDefault: Boolean = false,
    val isCustom: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false,
    val parentId: String? = null
)

fun CategoryEntity.toDomain(): Category {
    return Category(
        id = id,
        name = name,
        icon = icon,
        color = color,
        type = TransactionType.valueOf(type),
        isDefault = isDefault,
        isCustom = isCustom,
        createdAt = createdAt,
        updatedAt = updatedAt,
        isDeleted = isDeleted,
        parentId = parentId
    )
}

fun Category.toEntity(userId: String): CategoryEntity {
    return CategoryEntity(
        id = id,
        userId = userId,
        name = name,
        icon = icon,
        color = color,
        type = type.name,
        isDefault = isDefault,
        isCustom = isCustom,
        createdAt = createdAt,
        updatedAt = updatedAt,
        isDeleted = isDeleted,
        parentId = parentId
    )
}