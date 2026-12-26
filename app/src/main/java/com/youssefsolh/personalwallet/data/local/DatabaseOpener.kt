package com.youssefsolh.personalwallet.data.local

import android.content.Context
import android.util.Log
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import kotlin.math.abs

/**
 * Opens the encrypted database when it is first used, on the thread that uses it.
 *
 * What can't be opened stays as it is, and the next use tries again. Opening throws a [DatabaseKeyException] when the
 * key is the reason.
 */
class DatabaseOpener(
    private val context: Context,
    private val files: DatabaseFiles,
    private val keys: DatabaseKeyStore,
    private val recovery: DatabaseRecovery,
    private val encryptedWith: (ByteArray) -> SupportSQLiteOpenHelper.Factory
) {
    /**
     * The app's database. This object can be made anywhere, also on the main thread, because the file is only opened
     * when it is used.
     */
    val database: WalletDatabase by lazy {
        WalletDatabase.buildDatabase(context, { OpenedOnFirstUse(it) }, files.database.name)
    }

    @Volatile
    private var opened: SupportSQLiteOpenHelper? = null

    /** The key in use is one that SQLCipher works on at every start. */
    private var isPassword = false

    /**
     * Sets the database and its key aside, so that the app can start without them. Only for when the user wants that,
     * because the database can't be opened. Does nothing if it was opened after all, by the widget for example.
     */
    @Synchronized
    fun setAside() {
        if (opened == null) recovery.setAside()
    }

    /**
     * Makes the next starts quicker where the database is from an older version of the app, see
     * [DatabaseKeyStore.replacePassword]. Tried once until the app starts again.
     */
    @Synchronized
    fun replacePassword() {
        if (opened == null || !isPassword) return
        isPassword = false
        keys.replacePassword()
    }

    @Synchronized
    private fun open(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper {
        opened?.let { return it }
        recovery.finishMoves()
        bringBackWhatCanBeOpened()
        return keys.useKey { secret ->
            encryptedWith(secret).create(configuration).also {
                open(it)
                isPassword = PasswordKey.isPassword(secret)
            }
        }.also { opened = it }
    }

    /**
     * A database that nothing was entered into yet gives way to one that was set aside and can be opened now. All the
     * keys that were set aside are tried, the one from about the same time first. A key that does not fit opens nothing.
     */
    private fun bringBackWhatCanBeOpened() {
        val databaseTimes = files.databaseTimes()
        val keyTimes = files.keyTimes()
        if (databaseTimes.isEmpty() || keyTimes.isEmpty()) return
        if (files.database.exists() && keys.useKey { holdsData(files.database.name, it) }) return

        for (databaseTime in databaseTimes) {
            val name = files.databaseSetAside(databaseTime).name
            val keyTime = keyTimes.sortedBy { abs(it - databaseTime) }
                .find { time -> keys.readSetAside(time).any { canBeBroughtBack(name, it) } }
                ?: continue
            Log.i(TAG, "$name can be opened again")
            recovery.bringBack(databaseTime, keyTime)
            return
        }
    }

    private fun canBeBroughtBack(name: String, secret: ByteArray): Boolean = try {
        holdsData(name, secret)
    } catch (e: Exception) {
        Log.w(TAG, "$name still can't be opened", e)
        false
    }

    /** Opens the database as the app would, migrations included. Room needs an object of its own for that. */
    private fun holdsData(name: String, secret: ByteArray): Boolean {
        val database = WalletDatabase.buildDatabase(context, encryptedWith(secret), name)
        try {
            return open(database.openHelper).query(HOLDS_DATA).use { it.moveToFirst() && it.getInt(0) != 0 }
        } finally {
            database.close()
        }
    }

    private fun open(helper: SupportSQLiteOpenHelper): SupportSQLiteDatabase = try {
        helper.writableDatabase
    } catch (e: Exception) {
        if (!DatabaseRecovery.isUndecryptable(e)) throw e
        throw DatabaseKeyException("The key does not fit the database", e, mayPass = false)
    }

    private inner class OpenedOnFirstUse(
        private val configuration: SupportSQLiteOpenHelper.Configuration
    ) : SupportSQLiteOpenHelper {
        override val databaseName: String? get() = configuration.name
        override val writableDatabase: SupportSQLiteDatabase get() = helper().writableDatabase
        override val readableDatabase: SupportSQLiteDatabase get() = helper().readableDatabase

        private fun helper() = opened ?: open(configuration)

        /** SQLCipher does without a write-ahead log unless told otherwise, and so does [WalletDatabase]. */
        override fun setWriteAheadLoggingEnabled(enabled: Boolean) = check(!enabled) { "Not supported" }

        override fun close() = synchronized(this@DatabaseOpener) {
            opened?.close()
            opened = null
        }
    }

    companion object {
        private const val TAG = "DatabaseOpener"

        /** The empty wallet that every new app begins with does not count. */
        private const val HOLDS_DATA =
            "SELECT (SELECT COUNT(*) FROM wallets WHERE isDeleted = 0) > 1 " +
                "OR EXISTS (SELECT 1 FROM wallets WHERE isDeleted = 0 AND CAST(balance AS REAL) <> 0) " +
                "OR EXISTS (SELECT 1 FROM transactions) OR EXISTS (SELECT 1 FROM person_debts) " +
                "OR EXISTS (SELECT 1 FROM savings_circles) OR EXISTS (SELECT 1 FROM loans) OR EXISTS (SELECT 1 FROM belongings)"

        /** With the phone's Keystore and SQLCipher. */
        fun create(context: Context, files: DatabaseFiles = DatabaseFiles(context)): DatabaseOpener {
            val oldKey = OldDatabaseKey(context, AndroidKeyVault, files.oldKeyName)
            return DatabaseOpener(
                context,
                files,
                DatabaseKeyStore(files, AndroidKeyVault, oldKey::read),
                DatabaseRecovery(context, files),
                ::encryptedWith
            )
        }

        private fun encryptedWith(secret: ByteArray): SupportSQLiteOpenHelper.Factory {
            System.loadLibrary("sqlcipher")
            return SupportOpenHelperFactory(secret)
        }
    }
}
