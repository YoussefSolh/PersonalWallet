package com.youssefsolh.personalwallet.domain.repository

import com.youssefsolh.personalwallet.domain.model.Attachment
import java.io.IOException
import java.io.InputStream

/**
 * The encrypted photo files, for copies of them outside the app: in a backup file, a folder or a
 * cloud drive.
 *
 * A file never changes once it is there, and no other photo ever gets its name. A place that has a
 * file of the same name and size already needs no new copy. The keys are in the backup itself, in
 * its [Attachment]s; without them nobody can look at the photos.
 */
interface PhotoFiles {

    /** The files of [photos] that are on this phone, each of them once. Files that are missing or cut short are left out. */
    suspend fun list(photos: List<Attachment>): List<PhotoFile>

    /** The content, still encrypted. */
    @Throws(IOException::class)
    fun open(file: PhotoFile): InputStream

    /**
     * Brings the files of [photos] back from a copy. [block] hands over those of [PhotoIntake.wanted]
     * that it finds, and then stores [PhotoIntake.photos] in the database. It does all of that before
     * it returns: until then nothing clears the files away, afterwards only the database speaks for them.
     *
     * Fails with STORAGE_FULL before anything is copied when the phone has no room for them.
     */
    suspend fun <T> takeIn(photos: List<Attachment>, block: suspend (PhotoIntake) -> T): T
}

/** [size] is that of the encrypted file, in bytes. */
data class PhotoFile(val name: String, val size: Long)

interface PhotoIntake {
    /** The names of the files that this phone did not have at the beginning. */
    val wanted: Set<String>

    /** The photos as they are to be stored. One gets another file name when this phone uses its own for a different photo. */
    val photos: List<Attachment>

    /**
     * Checks a file from the copy and keeps it. Returns false when it is damaged or not what it should
     * be; the photo is then missing, and nothing else happens. Does not close [content]. An
     * [IOException] comes from reading it, not from the phone's storage.
     */
    suspend fun add(name: String, content: InputStream): Boolean
}
