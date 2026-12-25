package com.youssefsolh.personalwallet.domain.util

/**
 * Names of the backup files on Google Drive: "wallet_backup_1767225600000_1a2b3c4d.json",
 * the time and a mark of the phone that made it. Older files have no mark.
 */
object BackupNames {
    /** What the name of every backup starts with, whichever version of the app made it. */
    const val PREFIX = "wallet_backup"
    private const val MARK_LENGTH = 8
    private val TIMED = Regex("^${PREFIX}_(\\d+)")
    private val MARKED = Regex("${PREFIX}_\\d+_([0-9a-f]{$MARK_LENGTH})\\.json")

    fun create(time: Long, deviceId: String): String = "${PREFIX}_${time}_${mark(deviceId)}.json"

    /** Whether this phone may clear the file away: it made it, or nobody can tell who did. */
    fun mayBeFrom(name: String, deviceId: String): Boolean =
        MARKED.matchEntire(name)?.let { it.groupValues[1] == mark(deviceId) } ?: true

    /** When the data in the backup was read, by the clock of the phone that made it. */
    fun timeOf(name: String): Long? = TIMED.find(name)?.groupValues?.get(1)?.toLongOrNull()

    /** Taken from the random id of this installation; it says nothing about the phone or the person. */
    internal fun mark(deviceId: String): String =
        "%08x".format(deviceId.hashCode())
}
