package com.youssefsolh.personalwallet.data.photos

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.domain.repository.PhotoFile
import com.youssefsolh.personalwallet.domain.repository.PhotoFiles
import com.youssefsolh.personalwallet.domain.repository.PhotoIntake
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PhotoFilesImpl @Inject constructor(private val store: PhotoStore) : PhotoFiles {

    override suspend fun list(photos: List<Attachment>): List<PhotoFile> = withContext(Dispatchers.IO) {
        photos.filter(store::has).distinctBy { it.fileName }.map { PhotoFile(it.fileName, it.fileSize) }
    }

    override fun open(file: PhotoFile): InputStream = store.open(file.name)

    override suspend fun <T> takeIn(photos: List<Attachment>, block: suspend (PhotoIntake) -> T): T {
        val intake = Intake(photos)
        try {
            withContext(Dispatchers.IO) { intake.prepare() }
            return block(intake)
        } finally {
            intake.release()
        }
    }

    private inner class Intake(override var photos: List<Attachment>) : PhotoIntake {
        /** By the name of their file, which several can share. */
        private val photosOf = photos.groupBy { it.fileName }.filterKeys(PhotoStore::isName)
        private val held = mutableListOf<String>()
        private val added = mutableSetOf<String>()

        override var wanted = emptySet<String>()
            private set

        fun prepare() {
            // First of all, because a file that is found here has to stay until the end
            photosOf.keys.forEach(::hold)
            val missing = photosOf.filterValues { users ->
                users.all { it.fileSize in 0..PhotoStore.MAX_FILE_BYTES } && users.none { store.readPicture(it) != null }
            }
            wanted = missing.keys
            val needed = missing.values.sumOf { it.first().fileSize }
            if (needed > store.freeSpace) throw DomainException(DomainError.STORAGE_FULL, "$needed bytes are needed")
        }

        override suspend fun add(name: String, content: InputStream): Boolean = withContext(Dispatchers.IO) {
            if (name !in wanted || name in added) return@withContext false
            val users = photosOf.getValue(name)
            val file = content.readUpTo(users.maxOf { it.fileSize }.toInt())
            val isWhole = file != null && users.any { it.fileSize == file.size.toLong() && PhotoStore.pictureIn(file, it) != null }
            if (file == null || !isWhole) return@withContext false

            // What is there under this name is damaged or a different photo, and something else may refer to it
            val free = if (store.isTaken(name)) store.newName().also(::hold) else name
            store.write(free, file)
            if (free != name) photos = photos.map { if (it.fileName == name) it.copy(fileName = free) else it }
            added.add(name)
        }

        private fun hold(name: String) {
            store.hold(name)
            held += name
        }

        fun release() = held.forEach(store::release)
    }
}

private val Attachment.fileSize: Long get() = size + PhotoCipher.EXTRA_BYTES

/** All that is left in the stream, or null as soon as there turn out to be more than [maxBytes]. */
private fun InputStream.readUpTo(maxBytes: Int): ByteArray? {
    val content = ByteArrayOutputStream()
    val piece = ByteArray(64 * 1024)
    while (true) {
        val length = read(piece)
        if (length < 0) return content.toByteArray()
        if (content.size() + length > maxBytes) return null
        content.write(piece, 0, length)
    }
}
