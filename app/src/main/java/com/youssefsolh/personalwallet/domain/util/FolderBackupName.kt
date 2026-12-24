package com.youssefsolh.personalwallet.domain.util

import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * The name of a backup file in a folder of the user's:
 * "wallet-backup-2026-12-24T083015Z-1a2b3c4d-48213.json".
 *
 * It says when the backup was made, in UTC, so that the files sort by time wherever the phone goes; which phone made
 * it; and how long the file is. By the length anyone can tell a backup from a file that was written, copied or
 * downloaded only in part, also on another phone.
 */
data class FolderBackupName(
    val time: Long,
    val mark: String,
    val length: Long,
    val extension: String = JSON
) {
    override fun toString(): String = "$PREFIX-${timeFormat().format(Date(time))}-$mark-$length.$extension"

    /** What the file is called while it is being written. */
    val unfinished: String get() = toString() + UNFINISHED

    /** Whether the installation with this id has made the file. */
    fun isFrom(deviceId: String): Boolean = mark == BackupNames.mark(deviceId)

    companion object {
        const val JSON = "json"

        private const val PREFIX = "wallet-backup"
        private const val UNFINISHED = ".unfinished"

        private const val WITHOUT_EXTENSION = "$PREFIX-(\\d{4}-\\d{2}-\\d{2}T\\d{6}Z)-([0-9a-f]{8})-(\\d{1,12})"
        private val WHOLE = Regex("$WITHOUT_EXTENSION\\.([a-z]{1,10})")
        private val ANYWHERE = Regex("$WITHOUT_EXTENSION(?!\\d)")

        fun create(time: Long, deviceId: String, length: Long, extension: String = JSON) =
            // Without the part of a second, which the name does not show either
            FolderBackupName(time - time.mod(1000L), BackupNames.mark(deviceId), length, extension)

        /** Reads a name exactly as the app has given it. Only a file with such a name is ever deleted. */
        fun parse(name: String): FolderBackupName? = WHOLE.matchEntire(name)?.let { read(it, it.groupValues[4]) }

        /** The backup that a file is the beginning of, or null when it is something else. */
        fun parseUnfinished(name: String): FolderBackupName? =
            if (name.endsWith(UNFINISHED)) parse(name.removeSuffix(UNFINISHED)) else null

        /** Also reads the name of a backup that somebody has copied, such as "wallet-backup-(…)-48213 (1).json". */
        fun parseCopied(name: String): FolderBackupName? =
            if (name.endsWith(UNFINISHED)) null else ANYWHERE.find(name)?.let { read(it, name.substringAfterLast('.')) }

        private fun read(match: MatchResult, extension: String): FolderBackupName? {
            val (time, mark, length) = match.destructured
            return FolderBackupName(parseTime(time) ?: return null, mark, length.toLong(), extension)
        }

        private fun parseTime(text: String): Long? = try {
            timeFormat().parse(text)?.time
        } catch (e: ParseException) {
            null
        }

        private fun timeFormat() = SimpleDateFormat("yyyy-MM-dd'T'HHmmss'Z'", Locale.ROOT).apply {
            timeZone = TimeZone.getTimeZone("UTC")
            isLenient = false
        }
    }
}
