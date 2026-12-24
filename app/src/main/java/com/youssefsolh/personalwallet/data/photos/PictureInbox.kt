package com.youssefsolh.personalwallet.data.photos

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.youssefsolh.personalwallet.data.util.requirePicked
import com.youssefsolh.personalwallet.domain.repository.PictureSource
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileInputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Where pictures come from: the camera app and Android's photo picker.
 *
 * The camera app can only hand a picture over in a file, and that file is not encrypted. It lies in
 * the app's private cache while the camera is open, and is gone before the app looks at the picture.
 */
@Singleton
class PictureInbox @Inject constructor(@ApplicationContext private val context: Context) {

    /** Android looks for the cache on the disk when it is asked for it, so not before a picture is. */
    private val folder by lazy { File(context.cacheDir, "camera") }

    /** Makes an empty file for one picture and returns its name. It ends in [take] or in [discard]. */
    fun prepareShot(): String {
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException("The folder for the camera could not be made")
        return "${UUID.randomUUID()}.jpg".also { File(folder, it).createNewFile() }
    }

    /** What the camera app is told to write to. Only it gets access, and only to this file. */
    fun addressOf(shot: String): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(folder, shot))

    /**
     * The picture the camera app took. Its file is deleted right here: what is open can still be
     * read, and is gone for good when it is closed, or when the app is stopped before that.
     */
    fun take(shot: String): PictureSource {
        endAccess(shot)
        val file = File(folder, shot)
        val opened = try {
            RandomAccessFile(file, "r")
        } finally {
            file.delete()
        }
        return object : PictureSource {
            override fun open(): InputStream {
                opened.seek(0)
                return object : FilterInputStream(FileInputStream(opened.fd)) {
                    override fun close() = Unit
                }
            }

            override fun close() = opened.close()
        }
    }

    fun discard(shot: String) {
        endAccess(shot)
        File(folder, shot).delete()
    }

    /** A camera app that is slow to finish could otherwise make the file once more. */
    private fun endAccess(shot: String) = context.revokeUriPermission(
        addressOf(shot),
        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    )

    /** Deletes what the camera left when nobody came back from it, because the app was closed or the phone switched off. */
    fun clear(writtenBefore: Long = Long.MAX_VALUE) {
        folder.listFiles()?.filter { it.lastModified() < writtenBefore }?.forEach { it.delete() }
    }

    /** A picture chosen in the photo picker, which gives access to this one alone. */
    fun picked(picture: Uri): PictureSource = object : PictureSource {
        override fun open(): InputStream =
            context.contentResolver.openInputStream(picture.requirePicked()) ?: throw IOException("The picture could not be opened")
    }
}
