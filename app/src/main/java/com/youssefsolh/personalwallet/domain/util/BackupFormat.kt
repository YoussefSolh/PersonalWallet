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

    /**
     * Reads a file the user picked, which may be anything. Something that is not a backup
     * is a [DomainError.NOT_A_BACKUP_FILE]; one from a newer app keeps its own error.
     */
    fun decodeFile(text: String): BackupData = try {
        // Files saved by some editors start with a byte order mark
        decode(text.removePrefix("\uFEFF"))
    } catch (e: IllegalArgumentException) {
        throw DomainException(DomainError.NOT_A_BACKUP_FILE, "Not a backup file", e)
    }

    /** Checks the version before reading the rest, which a newer format may lay out differently. */
    fun decode(text: String): BackupData {
        val content = json.parseToJsonElement(text)
        content.jsonObject["version"]?.let { requireReadable(it.jsonPrimitive.content) }
        return json.decodeFromJsonElement(content)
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
