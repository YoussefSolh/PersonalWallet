package com.youssefsolh.personalwallet.testutil

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import net.zetetic.database.sqlcipher.SQLiteNotADatabaseException
import java.io.File
import java.io.RandomAccessFile

/**
 * Stands in for SQLCipher, which does not run on the JVM. Nothing is encrypted, but a database only opens with the
 * secret it was made with: the hash of the secret is in the header of the file, where SQLite has a number for the use
 * of applications.
 */
fun fakeSqlCipher(secret: ByteArray) = SupportSQLiteOpenHelper.Factory { configuration ->
    val file = configuration.context.getDatabasePath(configuration.name!!)
    val gentle = SupportSQLiteOpenHelper.Configuration.builder(configuration.context)
        .name(configuration.name)
        .callback(LeavesDamagedFiles(configuration.callback))
        .build()
    LockedDatabase(FrameworkSQLiteOpenHelperFactory().create(gentle), file, secret.contentHashCode())
}

/** Android's own SQLite deletes a database when it finds that its file is damaged. SQLCipher does not. */
private class LeavesDamagedFiles(
    private val callback: SupportSQLiteOpenHelper.Callback
) : SupportSQLiteOpenHelper.Callback(callback.version) {
    override fun onConfigure(db: SupportSQLiteDatabase) = callback.onConfigure(db)
    override fun onCreate(db: SupportSQLiteDatabase) = callback.onCreate(db)
    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = callback.onUpgrade(db, oldVersion, newVersion)
    override fun onDowngrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = callback.onDowngrade(db, oldVersion, newVersion)
    override fun onOpen(db: SupportSQLiteDatabase) = callback.onOpen(db)
    override fun onCorruption(db: SupportSQLiteDatabase) = Unit
}

private class LockedDatabase(
    private val helper: SupportSQLiteOpenHelper,
    private val file: File,
    private val secret: Int
) : SupportSQLiteOpenHelper by helper {

    override val writableDatabase: SupportSQLiteDatabase
        get() {
            val isNew = file.length() == 0L
            if (!isNew && secretOf(file) != secret) throw SQLiteNotADatabaseException("file is not a database (code 26)")
            return helper.writableDatabase.also { if (isNew) it.execSQL("PRAGMA application_id = $secret") }
        }

    private fun secretOf(file: File): Int = RandomAccessFile(file, "r").use {
        it.seek(APPLICATION_ID)
        it.readInt()
    }

    private companion object {
        const val APPLICATION_ID = 68L
    }
}
