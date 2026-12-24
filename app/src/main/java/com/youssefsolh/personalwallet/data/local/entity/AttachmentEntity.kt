package com.youssefsolh.personalwallet.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.youssefsolh.personalwallet.domain.model.Attachment

@Entity(tableName = "attachments", indices = [Index("userId"), Index("recordId")])
data class AttachmentEntity(
    @PrimaryKey
    val id: String,
    val userId: String,
    val recordId: String,
    val fileName: String,
    val fileKey: String,
    val checksum: String,
    val size: Long,
    val createdAt: Long
)

fun AttachmentEntity.toDomain() = Attachment(
    id = id,
    recordId = recordId,
    fileName = fileName,
    fileKey = fileKey,
    checksum = checksum,
    size = size,
    createdAt = createdAt
)

fun Attachment.toEntity(userId: String) = AttachmentEntity(
    id = id,
    userId = userId,
    recordId = recordId,
    fileName = fileName,
    fileKey = fileKey,
    checksum = checksum,
    size = size,
    createdAt = createdAt
)
