package com.youssefsolh.personalwallet.data.local

import android.content.Context
import android.util.Log
import java.io.File
import java.security.SecureRandom

/**
 * The key of the database can't be read, or it does not open the database. Nothing has been changed.
 * [mayPass] is false when trying again at once would end the same way.
 */
class DatabaseKeyException(
    message: String,
    cause: Throwable? = null,
    val mayPass: Boolean = true
) : IllegalStateException(message, cause)

/**
 * Finds the key of the database, or makes one for a phone that has no database yet.
 *
 * The key lies in a [DatabaseKeyFile]. Where the app was installed before there was such a file, the encrypted
 * preferences ([OldDatabaseKey]) hold it as well. They are kept as a second copy.
 *
 * The one rule that matters: as long as there is a copy of the key, or a database, no new key is made, whatever the
 * Android Keystore says. A fault of the Keystore often passes, but a key that was replaced does not come back. Starting
 * again without the old data is for the user to decide, see [DatabaseOpener.setAside].
 */
class DatabaseKeyStore(
    private val files: DatabaseFiles,
    private val vault: KeyVault,
    private val readOldKey: (File) -> ByteArray,
    private val pause: (Long) -> Unit = Thread::sleep
) {
    /**
     * Gives the key to [open], which throws a [DatabaseKeyException] if it does not fit; the other copy is tried then.
     * When the Keystore does not answer, it is asked again a few times, for some seconds in all. So never call this on
     * the main thread.
     */
    fun <T> useKey(open: (ByteArray) -> T): T {
        for (milliseconds in PAUSES_MS) {
            try {
                return tryCopies(open)
            } catch (e: DatabaseKeyException) {
                if (!e.mayPass) throw e
                Log.w(TAG, "The key of the database can't be read yet", e)
                pause(milliseconds)
            }
        }
        return tryCopies(open)
    }

    /**
     * Puts the key that SQLCipher makes of a password in the place of that password, which spares every start from now
     * on the work, see [PasswordKey]. Such passwords are from an older version of the app, and stay in its old key file.
     * For after the start, because this once it takes longer than SQLCipher does. The files must stay where they are.
     *
     * Does nothing unless the old key file can be read as well and holds the same password. The new file hangs on a key
     * that the Keystore has only just made, so until that has proven itself there has to be another way to the data. And
     * the password opens what the key can't: another file that was made with it, such as one that was set aside.
     */
    fun replacePassword() {
        val keyFile = DatabaseKeyFile(files.key, vault)
        val password = keyFile.read()
        if (!PasswordKey.isPassword(password)) return
        if (readOrNull(files.oldKey, readOldKey)?.contentEquals(password) != true) return
        val key = PasswordKey.derive(password, files.database)
            ?: throw DatabaseKeyException("The password does not lead to the key of the database", mayPass = false)
        keyFile.replace(key)
    }

    /** The keys that were set aside at [time] and can be read now. */
    fun readSetAside(time: Long): List<ByteArray> = listOfNotNull(
        readOrNull(files.keySetAside(time)) { DatabaseKeyFile(it, vault).read() },
        readOrNull(files.oldKeySetAside(time), readOldKey)
    ).distinctBy { it.asList() }

    private fun <T> tryCopies(open: (ByteArray) -> T): T {
        val keyFile = DatabaseKeyFile(files.key, vault)
        if (!files.key.exists() && !files.oldKey.exists()) {
            if (files.database.exists()) throw DatabaseKeyException("There is a database without a key", mayPass = false)
            return open(newSecret().also(keyFile::write))
        }

        val problems = mutableListOf<DatabaseKeyException>()
        var keyFileIsReadable = false
        if (files.key.exists()) {
            try {
                val secret = keyFile.read()
                keyFileIsReadable = true
                return open(secret)
            } catch (e: DatabaseKeyException) {
                problems += e
            }
        }
        if (files.oldKey.exists()) {
            try {
                val secret = readOldKey(files.oldKey)
                return open(secret).also { if (!keyFileIsReadable) writeKeyFile(secret) }
            } catch (e: DatabaseKeyException) {
                problems += e
            }
        }
        val problem = problems.find { it.mayPass } ?: problems.first()
        problems.filter { it !== problem }.forEach(problem::addSuppressed)
        throw problem
    }

    /**
     * 32 random bytes, in SQLCipher's notation for a key that it uses as it is: x'<64 hex digits>'. Without the notation
     * they would count as a password, which SQLCipher works on for a good part of a second at every start. That protects
     * a weak password and adds nothing to a random key. The secrets of older databases are such passwords, until
     * [replacePassword].
     */
    private fun newSecret(): ByteArray {
        val key = ByteArray(KEY_BYTES).also { SecureRandom().nextBytes(it) }
        return keyNotation(key)
    }

    /** From the next start on the key file is enough. If this fails, the old copy goes on being used. */
    private fun writeKeyFile(secret: ByteArray) {
        try {
            files.setAsideKeyFile()
            DatabaseKeyFile(files.key, vault).write(secret)
        } catch (e: Exception) {
            Log.w(TAG, "The key could not be copied to a key file", e)
        }
    }

    private fun readOrNull(file: File, read: (File) -> ByteArray): ByteArray? = try {
        if (file.exists()) read(file) else null
    } catch (e: DatabaseKeyException) {
        Log.w(TAG, "${file.name} still can't be read", e)
        null
    }

    companion object {
        private const val TAG = "DatabaseKeyStore"
        private const val KEY_BYTES = 32
        private val PAUSES_MS = listOf(500L, 1_000L, 2_000L)

        /** Deletes the keys that were set aside, when the user wants all data gone. */
        fun deleteUnreadableCopies(context: Context) {
            context.noBackupFilesDir.listFiles(DatabaseFiles::isSetAside)?.forEach { it.delete() }
        }
    }
}
