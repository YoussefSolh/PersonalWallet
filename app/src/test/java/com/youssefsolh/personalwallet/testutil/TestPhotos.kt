package com.youssefsolh.personalwallet.testutil

import com.youssefsolh.personalwallet.data.photos.PhotoCipher
import com.youssefsolh.personalwallet.data.photos.PhotoStore
import com.youssefsolh.personalwallet.domain.model.Attachment
import java.io.File
import java.io.FileOutputStream

/** The photo files of one phone, in a folder of the test. */
fun photoStoreIn(folder: File, create: (File) -> FileOutputStream = { FileOutputStream(it) }) = PhotoStore(folder, create)

/** Encrypts and stores a picture as the app does. Any bytes will do for a picture here. */
fun PhotoStore.put(picture: ByteArray, recordId: String = "t"): Attachment {
    val name = newName()
    val key = PhotoCipher.newKey()
    write(name, PhotoCipher.encrypt(picture, key))
    return Attachment(
        id = "id of $name",
        recordId = recordId,
        fileName = name,
        fileKey = key,
        checksum = PhotoStore.checksum(picture),
        size = picture.size.toLong(),
        createdAt = 1L
    )
}
