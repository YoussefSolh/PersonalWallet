package com.youssefsolh.personalwallet.testutil

import android.content.Intent
import com.youssefsolh.personalwallet.data.backup.StoredPhoto
import com.youssefsolh.personalwallet.data.remote.drive.DriveFiles
import com.youssefsolh.personalwallet.data.remote.drive.GoogleAuthorization
import com.youssefsolh.personalwallet.domain.repository.DriveBackupInfo
import com.youssefsolh.personalwallet.domain.util.BackupNames

/** The app's hidden folder in somebody's Google Drive, in memory. */
class FakeDrive : DriveFiles {

    class File(val name: String, val content: ByteArray, val folder: String?)

    val files = linkedMapOf<String, File>()
    private val folders = mutableSetOf<String>()
    private var lastId = 0

    /** Called before each request with its name, to let it fail or wait. */
    var before: suspend (String) -> Unit = {}

    val backups: List<File> get() = files.values.filter { it.folder == null }
    val photos: List<File> get() = files.values.filter { it.folder != null }

    override suspend fun list(token: String): List<DriveBackupInfo> {
        before("list")
        return files.filterValues { it.folder == null && it.name.startsWith(BackupNames.PREFIX) }
            .map { (id, file) -> DriveBackupInfo(id, file.name, timestamp = id.toLong(), size = file.content.size.toLong()) }
            .reversed()
    }

    override suspend fun upload(token: String, name: String, content: ByteArray, photoFolder: String?): String {
        before("upload")
        check(photoFolder == null || photoFolder in folders) { "There is no folder $photoFolder" }
        return "${++lastId}".also { files[it] = File(name, content, photoFolder) }
    }

    override suspend fun download(token: String, fileId: String): ByteArray {
        before("download")
        return files.getValue(fileId).content
    }

    override suspend fun downloadBeginning(token: String, fileId: String, count: Int): ByteArray {
        before("download beginning")
        return files.getValue(fileId).content.let { it.copyOf(minOf(count, it.size)) }
    }

    override suspend fun delete(token: String, fileId: String) {
        before("delete")
        files.remove(fileId)
        if (folders.remove(fileId)) files.values.removeAll { it.folder == fileId }
    }

    override suspend fun photoFolders(token: String): List<String> {
        before("photo folders")
        return folders.toList()
    }

    override suspend fun addPhotoFolder(token: String): String = "${++lastId}".also { folders += it }

    override suspend fun listPhotos(token: String, folders: List<String>): List<StoredPhoto> {
        before("list photos")
        return files.filterValues { it.folder in folders }.map { (id, file) -> StoredPhoto(id, file.name, file.content.size.toLong()) }
    }

    override suspend fun accountAddress(token: String): String = ACCOUNT

    /** Lets the app in without a question. */
    object OpenDoor : GoogleAuthorization {
        override suspend fun authorize(account: String?) = GoogleAuthorization.Answer.Granted("token")
        override fun tokenFrom(data: Intent?): String? = null
        override suspend fun clear(token: String) = Unit
        override suspend fun revoke(account: String) = Unit
    }

    companion object {
        const val ACCOUNT = "alex@example.com"
    }
}
