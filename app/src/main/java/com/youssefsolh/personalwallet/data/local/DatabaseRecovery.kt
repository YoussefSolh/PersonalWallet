package com.youssefsolh.personalwallet.data.local

import android.content.Context
import android.content.SharedPreferences
import java.io.IOException

/** Something about a database that was set aside, for the app to tell the user once. */
enum class RecoveryNotice { STARTED_EMPTY, BROUGHT_BACK }

/**
 * Sets a database that can't be opened aside, together with its key, and brings such a pair back. Nothing is lost on
 * the way: files are only renamed, never replaced or deleted, except when the user wants all data gone.
 *
 * Several files have to move, and the app can be stopped half way. So it is written down first what is to be done, and
 * [finishMoves] completes it the next time, before anything opens the database.
 */
class DatabaseRecovery(private val context: Context, private val files: DatabaseFiles) {

    /** Leaves the phone without a database, as after a fresh install. */
    fun setAside() {
        plan(Moves(setAside = files.newTime()))
        finishMoves()
    }

    /** Puts the database and the key that were set aside at these times in the place of the empty ones in use. */
    fun bringBack(databaseTime: Long, keyTime: Long) {
        plan(Moves(setAside = files.newTime(), databaseToBringBack = databaseTime, keyToBringBack = keyTime))
        finishMoves()
    }

    fun finishMoves() {
        if (!files.plannedMoves.exists()) return
        val moves = Moves.parse(files.plannedMoves.readText())
        if (moves.setAside != NEVER) {
            val mark = if (moves.databaseToBringBack == NEVER) DatabaseFiles.UNREADABLE else DatabaseFiles.EMPTY
            files.setAside(moves.setAside, mark)
            // From here on the files in use may be the ones brought back, so this step must not run again
            plan(moves.copy(setAside = NEVER))
        }
        if (moves.databaseToBringBack == NEVER) {
            remember { putBoolean(KEY_AUTO_BACKUP_HELD, true) }
        } else {
            files.bringBack(moves.databaseToBringBack, moves.keyToBringBack)
            remember { putBoolean(KEY_BROUGHT_BACK, true).remove(KEY_QUARANTINED_FILE).remove(KEY_AUTO_BACKUP_HELD) }
        }
        files.plannedMoves.delete()
    }

    private fun plan(moves: Moves) = files.plannedMoves.replaceSafely(moves.toString().toByteArray())

    /** Waits until it is on the disk, because the plan is deleted next. */
    private fun remember(change: SharedPreferences.Editor.() -> Unit) {
        if (!preferences(context).edit().also(change).commit()) throw IOException("Could not write $PREFS_NAME")
    }

    /** Times as in [DatabaseFiles]; [NEVER] means that this part is done or not wanted. */
    private data class Moves(val setAside: Long, val databaseToBringBack: Long = NEVER, val keyToBringBack: Long = NEVER) {
        override fun toString() = "$setAside $databaseToBringBack $keyToBringBack"

        companion object {
            fun parse(text: String): Moves {
                val (setAside, database, key) = text.split(' ').map(String::toLong)
                return Moves(setAside, database, key)
            }
        }
    }

    companion object {
        private const val NEVER = 0L
        private const val PREFS_NAME = "db_recovery"
        private const val KEY_QUARANTINED_FILE = "quarantined_file"
        private const val KEY_BROUGHT_BACK = "brought_back"
        private const val KEY_AUTO_BACKUP_HELD = "auto_backup_held"

        private fun preferences(context: Context) = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        /** Whether the error says that the key does not fit the database file. */
        fun isUndecryptable(error: Throwable): Boolean {
            return generateSequence(error) { it.cause }.any { cause ->
                val message = cause.message ?: return@any false
                message.contains("file is not a database", ignoreCase = true) ||
                    message.contains("file is encrypted", ignoreCase = true) ||
                    message.contains("hmac", ignoreCase = true)
            }
        }

        /** What the user has not been told about yet, if anything. */
        fun pendingNotice(context: Context): RecoveryNotice? = preferences(context).run {
            when {
                getBoolean(KEY_BROUGHT_BACK, false) -> RecoveryNotice.BROUGHT_BACK
                // Written by older versions of the app
                KEY_QUARANTINED_FILE in this -> RecoveryNotice.STARTED_EMPTY
                else -> null
            }
        }

        fun acknowledgeNotice(context: Context) {
            preferences(context).edit().remove(KEY_QUARANTINED_FILE).remove(KEY_BROUGHT_BACK).apply()
        }

        /**
         * True after a database was set aside, until it is brought back or the user restores a backup or makes one.
         * Only the newest few backups are kept, so automatic ones of the nearly empty app would soon push out those that
         * still hold the lost data.
         */
        fun isAutoBackupHeld(context: Context): Boolean = preferences(context).getBoolean(KEY_AUTO_BACKUP_HELD, false)

        fun releaseAutoBackup(context: Context) {
            preferences(context).edit().remove(KEY_AUTO_BACKUP_HELD).apply()
        }

        /** Deletes the databases that were set aside, when the user wants all data gone. */
        fun deleteQuarantined(context: Context) {
            context.getDatabasePath(WalletDatabase.DATABASE_NAME).parentFile
                ?.listFiles(DatabaseFiles::isSetAside)
                ?.forEach { it.delete() }
            acknowledgeNotice(context)
        }
    }
}
