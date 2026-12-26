package com.youssefsolh.personalwallet.testutil

import com.youssefsolh.personalwallet.data.backup.BackupStorage
import com.youssefsolh.personalwallet.data.backup.StoredBackup
import com.youssefsolh.personalwallet.data.backup.StoredPhoto
import com.youssefsolh.personalwallet.domain.model.BackupPlace

/** A place for backups in memory. */
class FakeStorage(private val id: String = "somewhere", override val place: BackupPlace = BackupPlace.FOLDER) : BackupStorage {

    val backups = mutableMapOf<StoredBackup, ByteArray>()
    val photos = mutableMapOf<String, ByteArray>()

    /** What was asked of it, such as "add" and "delete b1". */
    val calls = mutableListOf<String>()

    /** Called before each call with its name, to let it fail or wait. */
    var before: suspend (String) -> Unit = {}

    /** What is said about a new backup later, when it did not arrive as a whole after all. */
    var losesNewBackups = false

    private suspend fun call(name: String) {
        calls += name
        before(name)
    }

    fun put(name: String, time: Long, isOwn: Boolean = true, isWhole: Boolean = true) {
        backups[StoredBackup(key = "key of $name", name, time, size = 1, isOwn, isWhole)] = name.toByteArray()
    }

    val names: List<String> get() = backups.keys.map { it.name }
    val newest: ByteArray get() = backups.maxBy { it.key.time }.value

    override suspend fun recordId() = id

    override suspend fun backups(): List<StoredBackup> {
        call("list")
        return backups.keys.toList()
    }

    override suspend fun add(content: ByteArray, time: Long, isLocked: Boolean): StoredBackup {
        call("add")
        val name = "b$time" + if (isLocked) " locked" else ""
        val backup = StoredBackup(key = "key of $name", name, time, content.size.toLong(), isOwn = true)
        backups[backup.copy(isWhole = !losesNewBackups)] = content
        return backup
    }

    override suspend fun read(backup: StoredBackup): ByteArray {
        call("read ${backup.name}")
        return backups.entries.first { it.key.key == backup.key }.value
    }

    override suspend fun readBeginning(backup: StoredBackup, count: Int): ByteArray {
        call("begin ${backup.name}")
        return backups.entries.first { it.key.key == backup.key }.value.let { it.copyOf(minOf(count, it.size)) }
    }

    override suspend fun delete(backup: StoredBackup) {
        call("delete ${backup.name}")
        backups.keys.removeAll { it.key == backup.key }
    }

    override suspend fun photos(): List<StoredPhoto> {
        call("list photos")
        return photos.map { (name, content) -> StoredPhoto(name, name, content.size.toLong()) }
    }

    override suspend fun addPhoto(name: String, content: ByteArray) {
        call("add photo $name")
        check(name !in photos) { "There is a photo $name already" }
        photos[name] = content
    }

    override suspend fun readPhoto(photo: StoredPhoto): ByteArray {
        call("read photo ${photo.name}")
        return photos.getValue(photo.name)
    }

    override suspend fun deletePhoto(photo: StoredPhoto) {
        call("delete photo ${photo.name}")
        photos.remove(photo.name)
    }
}
