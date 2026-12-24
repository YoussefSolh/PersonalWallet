package com.youssefsolh.personalwallet.data.exporting

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import org.robolectric.Robolectric
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.CountDownLatch

/** The place that a user picks for a file, a cloud drive for example. It can be made to fail. */
class SavingPlace : ContentProvider() {
    override fun onCreate() = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        waitsFor?.await()
        if (isBroken) throw FileNotFoundException("No connection")
        check(mode == "wt") { "Something longer that was there before would shine through" }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode("rwt"))
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        if (method == "android:deleteDocument") isDeleted = true
        return Bundle()
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

    companion object {
        private var isBroken = false
        private var waitsFor: CountDownLatch? = null
        private lateinit var file: File
        @Volatile
        var isDeleted = false
            private set
        val content: String get() = file.readText()
        val bytes: ByteArray get() = file.readBytes()

        /** Returns the address of a document that was made there. It can only be opened after [waitsFor]. */
        fun prepare(context: Context, isBroken: Boolean = false, waitsFor: CountDownLatch? = null): Uri {
            this.isBroken = isBroken
            this.waitsFor = waitsFor
            isDeleted = false
            file = File(context.cacheDir, "saved.zip").apply { writeText("an older and longer content") }
            Robolectric.setupContentProvider(SavingPlace::class.java, "places")
            return Uri.parse("content://places/document/1")
        }
    }
}
