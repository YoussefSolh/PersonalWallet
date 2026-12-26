package com.youssefsolh.personalwallet.data.backup.folder

import android.net.Uri
import android.provider.DocumentsContract
import com.youssefsolh.personalwallet.data.backup.BackupFiles
import com.youssefsolh.personalwallet.data.backup.BackupStorage
import com.youssefsolh.personalwallet.data.backup.StoredBackup
import com.youssefsolh.personalwallet.data.backup.StoredPhoto
import com.youssefsolh.personalwallet.data.backup.lock.LockedCopy
import com.youssefsolh.personalwallet.data.photos.PhotoStore
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.BackupPlace
import com.youssefsolh.personalwallet.domain.util.FolderBackupName

/**
 * Backups in a folder of the user's. They lie there next to files of others, which are never touched: the app only ever
 * deletes what has a name that it has given itself.
 *
 * [deviceId] tells the backups of this phone from those of others in the same folder.
 */
class FolderStorage(private val folder: DocumentFolder, private val deviceId: String) : BackupStorage {

    /** Where it is, to find it again later. */
    val uri: Uri get() = folder.uri

    override val place = BackupPlace.FOLDER

    override suspend fun recordId(): String = RECORD_ID

    override suspend fun backups(): List<StoredBackup> = folder.use { entries().mapNotNull(::toBackup) }

    private fun toBackup(entry: FolderEntry): StoredBackup? {
        val name = FolderBackupName.parseCopied(entry.name) ?: return null
        if (entry.isFolder) return null
        return StoredBackup(
            key = entry.uri.toString(),
            name = entry.name,
            time = name.time,
            size = entry.size ?: name.length,
            isOwn = FolderBackupName.parse(entry.name)?.isFrom(deviceId) == true,
            // A folder that does not tell the length gets the benefit of the doubt. Reading the file shows it
            isWhole = entry.size == null || entry.size == name.length,
            isLocked = name.extension == LockedCopy.EXTENSION
        )
    }

    override suspend fun add(content: ByteArray, time: Long, isLocked: Boolean): StoredBackup {
        val name = FolderBackupName.create(time, deviceId, content.size.toLong(), if (isLocked) LockedCopy.EXTENSION else FolderBackupName.JSON)
        val type = if (isLocked) LockedCopy.MIME_TYPE else BackupFiles.MIME_TYPE
        return folder.use {
            // What an interrupted run has left
            entries().filter { FolderBackupName.parseUnfinished(it.name)?.isFrom(deviceId) == true }.forEach { tryToDelete(it.uri) }
            // The app of a cloud service may send a file on only after it was closed, and by its first name. A new name
            // in the meantime could leave an empty file there. So such a file has its own name from the beginning, and
            // the length in it says whether all of it has arrived
            val added = if (folder.isOnDevice) addUnderAnotherName(name, content) ?: find(name) else null
            checkNotNull(toBackup(added ?: addAtOnce(name, type, content)))
        }
    }

    /** The backup gets its name when it is known to be right. Null when the folder can't rename; then nothing is left of it. */
    private fun DocumentFolder.Access.addUnderAnotherName(name: FolderBackupName, content: ByteArray): FolderEntry? {
        val file = create(name.unfinished, DocumentFolder.UNKNOWN_TYPE)
        var renamed: Uri? = null
        try {
            write(file, content)
            compare(file, content)
            renamed = rename(file, name.toString())
        } finally {
            if (renamed == null) tryToDelete(file)
        }
        return renamed?.let { entryOf(it, name) }
    }

    private suspend fun DocumentFolder.Access.addAtOnce(name: FolderBackupName, type: String, content: ByteArray): FolderEntry {
        val file = create(name.toString(), type)
        var isAdded = false
        try {
            write(file, content)
            compare(file, content)
            if (nameOf(file) != name.toString()) throw DomainException(DomainError.FOLDER_NOT_USABLE, "The folder gives files other names")
            isAdded = true
            return entryOf(file, name)
        } finally {
            if (!isAdded) tryToDelete(file)
        }
    }

    /** For a file that was just read back. The folder is not asked for its length: an app that is still sending it may call it empty. */
    private fun entryOf(file: Uri, name: FolderBackupName) = FolderEntry(file, name.toString(), name.length, isFolder = false)

    private suspend fun DocumentFolder.Access.find(name: FolderBackupName): FolderEntry? =
        entries().find { it.name == name.toString() && (it.size == null || it.size == name.length) }

    override suspend fun read(backup: StoredBackup): ByteArray = folder.use {
        read(Uri.parse(backup.key), MAX_BYTES) ?: throw DomainException(DomainError.BACKUP_TOO_LARGE, "More than $MAX_BYTES bytes")
    }

    override suspend fun readBeginning(backup: StoredBackup, count: Int): ByteArray = folder.use { readBeginning(Uri.parse(backup.key), count) }

    override suspend fun delete(backup: StoredBackup) = folder.use { delete(Uri.parse(backup.key)) }

    /** Where new photos go. Known since [photos] has looked. */
    @Volatile
    private var photoFolder: FolderEntry? = null

    override suspend fun photos(): List<StoredPhoto> = folder.use {
        // Two phones that keep a folder in step can both have made one. The second then has a number behind its name
        val folders = entries().filter { it.isFolder && it.name.startsWith(PHOTOS) }.sortedBy { it.name }
        photoFolder = folders.firstOrNull()
        folders.flatMap { entries(it) }.filter { !it.isFolder && PhotoStore.isName(it.name) }
            .map { StoredPhoto(it.uri.toString(), it.name, it.size) }
    }

    override suspend fun addPhoto(name: String, content: ByteArray) = folder.use {
        val inside = photoFolder
            ?: FolderEntry(create(PHOTOS, DocumentsContract.Document.MIME_TYPE_DIR), PHOTOS, size = null, isFolder = true)
        photoFolder = inside
        val file = create(name, DocumentFolder.UNKNOWN_TYPE, inside)
        var isAdded = false
        try {
            write(file, content)
            compare(file, content)
            isAdded = true
        } finally {
            if (!isAdded) tryToDelete(file)
        }
    }

    override suspend fun readPhoto(photo: StoredPhoto): ByteArray = folder.use {
        read(Uri.parse(photo.key), PhotoStore.MAX_FILE_BYTES) ?: throw DomainException(DomainError.PHOTO_DAMAGED, "Not a photo file")
    }

    override suspend fun deletePhoto(photo: StoredPhoto) = folder.use { delete(Uri.parse(photo.key)) }

    companion object {
        const val RECORD_ID = "folder"

        /** The folder for the photos, inside the one the user has chosen. */
        private const val PHOTOS = "wallet-backup-photos"

        /** A locked backup is a little longer than what is in it. */
        private const val MAX_BYTES = BackupFiles.MAX_BYTES + 1024 * 1024
    }
}
