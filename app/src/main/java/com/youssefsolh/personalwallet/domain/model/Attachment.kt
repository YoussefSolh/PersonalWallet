package com.youssefsolh.personalwallet.domain.model

import kotlinx.serialization.Serializable

/**
 * A photo that belongs to a transaction or to a debt with a person, a receipt for example.
 *
 * The picture is not in the database. It lies encrypted in the file [fileName], and [fileKey]
 * opens it. The database is encrypted too, so the key is as safe as the amounts. After a
 * restore two attachments may share a file, which goes only when nothing refers to it any more.
 */
@Serializable
data class Attachment(
    val id: String,
    /** The id of the transaction or the debt. */
    val recordId: String,
    val fileName: String,
    /** The AES key of the file, base64. */
    val fileKey: String,
    /** SHA-256 of the picture before it was encrypted, in hex, to notice a damaged file. */
    val checksum: String,
    /** Size of the picture in bytes. */
    val size: Long,
    val createdAt: Long = System.currentTimeMillis()
)
