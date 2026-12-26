package com.youssefsolh.personalwallet.data.remote.drive

import com.youssefsolh.personalwallet.data.backup.BackupStorage
import com.youssefsolh.personalwallet.data.backup.StoredBackup
import com.youssefsolh.personalwallet.data.backup.StoredPhoto
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.domain.model.BackupPlace
import com.youssefsolh.personalwallet.domain.util.BackupNames
import javax.inject.Inject
import javax.inject.Singleton

/** Backups in the app's hidden folder of the connected Google Drive. Google takes a file as a whole or not at all. */
@Singleton
class DriveStorage @Inject constructor(
    private val files: DriveFiles,
    private val connection: DriveConnection,
    private val owner: DataOwner
) : BackupStorage {

    override val place = BackupPlace.DRIVE

    override suspend fun recordId(): String = owner.id()

    override suspend fun backups(): List<StoredBackup> {
        val installationId = owner.installationId()
        return connection.use { files.list(it) }
            .map {
                // Google knows when it arrived. What was entered while it was on its way is not in it
                val time = BackupNames.timeOf(it.name) ?: it.timestamp
                StoredBackup(it.id, it.name, time, it.size, isOwn = BackupNames.mayBeFrom(it.name, installationId))
            }
    }

    /** A locked backup has the same name as any other: earlier versions of the app take a name they don't know for one of their own. */
    override suspend fun add(content: ByteArray, time: Long, isLocked: Boolean): StoredBackup {
        val name = BackupNames.create(time, owner.installationId())
        val id = connection.use { files.upload(it, name, content) }
        return StoredBackup(id, name, time, content.size.toLong(), isOwn = true)
    }

    override suspend fun read(backup: StoredBackup): ByteArray = connection.use { files.download(it, backup.key) }

    override suspend fun readBeginning(backup: StoredBackup, count: Int): ByteArray = connection.use { files.downloadBeginning(it, backup.key, count) }

    override suspend fun delete(backup: StoredBackup) = connection.use { files.delete(it, backup.key) }

    /** Where new photos go. Known since [photos] has looked. */
    @Volatile
    private var photoFolder: String? = null

    override suspend fun photos(): List<StoredPhoto> {
        val folders = connection.use { files.photoFolders(it) }
        photoFolder = folders.firstOrNull()
        return if (folders.isEmpty()) emptyList() else connection.use { files.listPhotos(it, folders) }
    }

    override suspend fun addPhoto(name: String, content: ByteArray) {
        val folder = photoFolder ?: connection.use { files.addPhotoFolder(it) }.also { photoFolder = it }
        connection.use { files.upload(it, name, content, folder) }
    }

    override suspend fun readPhoto(photo: StoredPhoto): ByteArray = connection.use { files.download(it, photo.key) }

    override suspend fun deletePhoto(photo: StoredPhoto) = connection.use { files.delete(it, photo.key) }

    /** Together with their folders, which takes one request and not one for each photo. */
    suspend fun deleteAllPhotos() {
        connection.use { files.photoFolders(it) }.forEach { folder -> connection.use { files.delete(it, folder) } }
    }

    /** Every backup, those of other phones too, and all photos. */
    suspend fun deleteEverything() {
        backups().forEach { delete(it) }
        deleteAllPhotos()
    }
}
