package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.BackupData
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Turns a backup into the JSON file kept in Google Drive, and back. */
object BackupFormat {

    private val json = Json {
        prettyPrint = true
        // Fields that hold their default value are written too. The version is one of them,
        // and without it a later app's backup could not be told from this app's
        encodeDefaults = true
        // Backups made by newer app versions may carry fields this version does not know
        ignoreUnknownKeys = true
    }

    fun encode(backup: BackupData): String = json.encodeToString(backup)

    /** Reads a file the user picked, which may be anything. Files saved by some editors start with a byte order mark. */
    fun decodeFile(text: String): BackupData = decode(text.removePrefix("\uFEFF"))

    /**
     * Checks the version before reading the rest, which a newer format may lay out differently.
     *
     * Something that is not a backup is a [DomainError.NOT_A_BACKUP_FILE]. The original error
     * is left out on purpose: it quotes the text, which is the user's own data, and it would
     * end up in the log.
     */
    fun decode(text: String): BackupData = try {
        val content = json.parseToJsonElement(text)
        val version = content.jsonObject["version"]?.jsonPrimitive?.content
        if (version != null) requireReadable(version)
        val backup = json.decodeFromJsonElement<BackupData>(content)
        if (version != null) backup else backup.copy(version = BackupData.FIRST_VERSION)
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
