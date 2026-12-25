package com.youssefsolh.personalwallet.data.photos

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.Log
import com.youssefsolh.personalwallet.data.local.dao.AttachmentDao
import com.youssefsolh.personalwallet.data.local.entity.toDomain
import com.youssefsolh.personalwallet.domain.model.Attachment
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.runBlocking
import java.io.FileNotFoundException
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

/**
 * Hands a photo that the user shares to the other app. It is decrypted in memory and goes from there
 * straight to that app, so there is never a readable copy of it on the phone.
 *
 * Another app can only open a photo whose address it was given by the share sheet, and only for as
 * long as it is at work with it.
 */
open class SharedPhotoProvider : ContentProvider() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun attachmentDao(): AttachmentDao
        fun photoStore(): PhotoStore
    }

    /** Only when it is needed: Android makes the provider before the app itself is ready. */
    protected open val dependencies: Dependencies by lazy {
        EntryPointAccessors.fromApplication(requireNotNull(context).applicationContext, Dependencies::class.java)
    }

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String = MIME_TYPE

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("A shared photo can only be read")
        val picture = photoAt(uri)?.let(dependencies.photoStore()::readPicture)
            ?: throw FileNotFoundException("This photo is gone or damaged")
        // The other app is told when this one is stopped half way, and does not take a part for the whole
        val (forThem, forUs) = ParcelFileDescriptor.createReliablePipe()
        inBackground {
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(forUs).use { it.write(picture) }
            } catch (e: IOException) {
                Log.i(TAG, "The other app stopped reading: ${e.javaClass.simpleName}")
            }
        }
        return forThem
    }

    /** A pipe holds little, so writing waits until the other app reads. */
    protected open fun inBackground(work: () -> Unit) {
        thread(name = "shared photo", block = work)
    }

    /** The name and the size, for the other app to show or to save the photo under. */
    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor {
        val columns = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val rows = MatrixCursor(columns, 1)
        photoAt(uri)?.let { photo ->
            val row = columns.map { column ->
                when (column) {
                    OpenableColumns.DISPLAY_NAME -> nameOf(photo)
                    OpenableColumns.SIZE -> photo.size
                    else -> null
                }
            }
            rows.addRow(row)
        }
        return rows
    }

    private fun photoAt(uri: Uri): Attachment? =
        runBlocking { dependencies.attachmentDao().getById(uri.lastPathSegment.orEmpty()) }?.toDomain()

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    companion object {
        const val MIME_TYPE = "image/jpeg"
        private const val TAG = "SharedPhotoProvider"

        fun addressOf(context: Context, photo: Attachment): Uri =
            Uri.Builder().scheme("content").authority("${context.packageName}.photos").appendPath(photo.id).build()

        /** The same in every language, so that such files sort by date. */
        private fun nameOf(photo: Attachment): String =
            "photo-" + SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.ROOT).format(Date(photo.createdAt)) + ".jpg"
    }
}
