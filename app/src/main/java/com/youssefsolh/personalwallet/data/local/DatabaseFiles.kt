package com.youssefsolh.personalwallet.data.local

import android.content.Context
import java.io.File
import java.io.IOException

/**
 * Where the database and its key lie, and what they are called while they are set aside. The time is part of that name,
 * and a database and the key that was set aside with it have the same one. Pairs from older versions of the app can be
 * some seconds apart. Tests use other names, and a [rename] that stops half way.
 */
class DatabaseFiles(
    context: Context,
    databaseName: String = WalletDatabase.DATABASE_NAME,
    private val keyName: String = "database_key",
    val oldKeyName: String = "encrypted_db_prefs",
    private val rename: (File, File) -> Boolean = File::renameTo
) {
    private val keyFolder: File = context.noBackupFilesDir

    val database: File = context.getDatabasePath(databaseName)
    val key = File(keyFolder, keyName)
    val oldKey: File = OldDatabaseKey.preferencesFile(context, oldKeyName)

    /** What [DatabaseRecovery] has begun and not finished. */
    val plannedMoves = File(keyFolder, "${keyName}_moves")

    fun databaseSetAside(time: Long, mark: String = UNREADABLE) = File("${database.path}$mark$time")
    fun keySetAside(time: Long, mark: String = UNREADABLE) = File(keyFolder, "$keyName$mark$time")
    fun oldKeySetAside(time: Long, mark: String = UNREADABLE) = File(keyFolder, "$oldKeyName$mark$time.xml")

    /** When the databases were set aside that may be brought back, the latest first. */
    fun databaseTimes(): List<Long> = timesIn(database.parentFile, "${database.name}$UNREADABLE").sortedDescending()

    fun keyTimes(): List<Long> =
        (timesIn(keyFolder, "$keyName$UNREADABLE") + timesIn(keyFolder, "$oldKeyName$UNREADABLE", ".xml")).distinct()

    /** A time that no file has in its name yet, also when the clock was set back. */
    fun newTime(): Long {
        val names = listOfNotNull(database.parentFile, keyFolder).flatMap { it.list().orEmpty().asList() }
        return generateSequence(System.currentTimeMillis()) { it + 1 }.first { time -> names.none { "-$time" in it } }
    }

    /** Moves the files in use out of the way. */
    fun setAside(time: Long, mark: String) {
        for (suffix in SUFFIXES) move(File(database.path + suffix), File(databaseSetAside(time, mark).path + suffix))
        move(key, keySetAside(time, mark))
        move(oldKey, oldKeySetAside(time, mark))
        syncNames()
    }

    /** Moves the files that were set aside at these times to where they are used. */
    fun bringBack(databaseTime: Long, keyTime: Long) {
        for (suffix in SUFFIXES) move(File(databaseSetAside(databaseTime).path + suffix), File(database.path + suffix))
        move(keySetAside(keyTime), key)
        move(oldKeySetAside(keyTime), oldKey)
        syncNames()
    }

    /** Makes room for a new key file. The one that can't be read is kept. */
    fun setAsideKeyFile() = move(key, keySetAside(newTime()))

    /** Does nothing when the file is not there, which also means that it was moved before. */
    private fun move(from: File, to: File) {
        if (!from.exists()) return
        // Renaming would silently replace the other file
        if (to.exists()) throw IOException("${to.name} is there already")
        if (!rename(from, to)) throw IOException("Could not rename ${from.name}")
    }

    private fun syncNames() = listOf(database, key, oldKey).forEach { it.parentFile?.syncNames() }

    private fun timesIn(folder: File?, start: String, end: String = ""): List<Long> =
        folder?.list().orEmpty().mapNotNull { name ->
            if (name.startsWith(start) && name.endsWith(end)) name.removePrefix(start).removeSuffix(end).toLongOrNull() else null
        }

    companion object {
        /** Between the name of a file and the time when it was set aside, because it could not be opened. */
        const val UNREADABLE = ".unreadable-"

        /** The same for a database without wallets and debts that made way for one that could be opened again. */
        const val EMPTY = ".empty-"

        private val SUFFIXES = listOf("", "-wal", "-shm", "-journal")

        fun isSetAside(file: File): Boolean = UNREADABLE in file.name || EMPTY in file.name
    }
}
