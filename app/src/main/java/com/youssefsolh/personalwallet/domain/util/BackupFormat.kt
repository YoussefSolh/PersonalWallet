package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.BackupData
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.encodeToStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream

/** Turns a backup into the JSON file kept in Google Drive, and back. */
object BackupFormat {

    private val json = Json {
        // Fields that hold their default value are written too. The version is one of them,
        // and without it a later app's backup could not be told from this app's
        encodeDefaults = true
        // Backups made by newer app versions may carry fields this version does not know
        ignoreUnknownKeys = true
    }

    /** All that is read of a backup at first. */
    @Serializable
    private class Header(val version: JsonPrimitive? = null)

    fun encode(backup: BackupData): String =
        ByteArrayOutputStream().also { write(backup, it) }.toString(Charsets.UTF_8.name())

    /**
     * Writes the backup to [out] piece by piece. A long history as one text would take several
     * times its size in memory.
     */
    @OptIn(ExperimentalSerializationApi::class)
    fun write(backup: BackupData, out: OutputStream) {
        backup.requireWithinLimits()
        json.encodeToStream(BackupData.serializer(), backup, out)
    }

    /** Reads a file the user picked, which may be anything. Files saved by some editors start with a byte order mark. */
    fun decodeFile(text: String): BackupData = decode(text.removePrefix("\uFEFF"))

    /**
     * Checks the version before reading the rest, which a newer format may lay out differently.
     *
     * Something that is not a backup is a [DomainError.NOT_A_BACKUP_FILE], and so is a backup
     * with a number, a date or anything else that the app could not work with. Texts that are
     * too long are cut. The original error is left out on purpose: it quotes the text, which is
     * the user's own data, and it would end up in the log.
     */
    fun decode(text: String): BackupData = try {
        requireShallow(text)
        val version = json.decodeFromString(Header.serializer(), text).version?.content
        if (version != null) requireReadable(version)
        // Straight into the records. A tree of the whole text in between would take several times its size in memory
        val backup = json.decodeFromString(BackupData.serializer(), text)
        backup.requireWithinLimits()
        backup.withTextsCut().let { if (version == null) it.copy(version = BackupData.FIRST_VERSION) else it }
    } catch (e: IllegalArgumentException) {
        throw DomainException(DomainError.NOT_A_BACKUP_FILE, "Not a backup: ${e.javaClass.simpleName}")
    }

    fun requireReadable(version: String) {
        if (BackupData.majorVersion(version) > BackupData.majorVersion(BackupData.CURRENT_VERSION)) {
            throw DomainException(
                DomainError.BACKUP_FROM_NEWER_VERSION,
                "This backup was made by a newer version of the app. Update the app to restore it."
            )
        }
    }
}
