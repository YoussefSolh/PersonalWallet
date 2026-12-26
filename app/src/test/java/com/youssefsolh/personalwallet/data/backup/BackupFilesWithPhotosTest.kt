package com.youssefsolh.personalwallet.data.backup

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.photos.PhotoFilesImpl
import com.youssefsolh.personalwallet.data.photos.PhotoStore
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.util.BackupFormat
import com.youssefsolh.personalwallet.testutil.backupLockIn
import com.youssefsolh.personalwallet.testutil.photoStoreIn
import com.youssefsolh.personalwallet.testutil.put
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.OutputStream
import kotlin.random.Random

/** A backup file with photos on its way from one phone to another. */
@RunWith(RobolectricTestRunner::class)
class BackupFilesWithPhotosTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private val resolver: ContentResolver = mockk()
    private val context: Context = mockk { every { contentResolver } returns resolver }
    private val file: Uri = mockk { every { scheme } returns "content"; every { authority } returns "files" }
    private val lock by lazy { backupLockIn(File(temporary.root, "lock")) }

    private val oldPhone by lazy { photoStoreIn(File(temporary.root, "old phone")) }
    private val newFolder by lazy { File(temporary.root, "new phone") }
    private val newPhone by lazy { photoStoreIn(newFolder) }
    private val pictures = List(3) { Random(it).nextBytes(50_000) }
    private val backup by lazy {
        BackupData(emptyList(), emptyList(), emptyList(), attachments = pictures.map { oldPhone.put(it) }, timestamp = 1)
    }

    private fun filesOf(phone: PhotoStore) = BackupFiles(context, PhotoFilesImpl(phone), lock, maxBytes = 100_000)

    private fun save(backup: BackupData = this.backup): ByteArray {
        val written = ByteArrayOutputStream()
        every { resolver.openOutputStream(file, "wt") } returns written
        runBlocking { filesOf(oldPhone).write(file, backup) }.getOrThrow()
        return written.toByteArray().also { content -> every { resolver.openInputStream(file) } answers { ByteArrayInputStream(content) } }
    }

    /** What would have gone into the database, or null when the restore was not begun. */
    private var restored: BackupData? = null

    private fun restore(phone: PhotoStore = newPhone, backup: BackupData = this.backup, into: suspend (BackupData) -> Result<Unit> = { Result.success(Unit) }) =
        runBlocking { filesOf(phone).restore(file, backup) { restored = it; into(it) } }

    private fun Result<*>.error() = (exceptionOrNull() as DomainException).error

    @Test
    fun `with photos the file is an archive, without them the JSON of always`() {
        assertThat(String(save(), 0, 2)).isEqualTo("PK")
        assertThat(runBlocking { filesOf(newPhone).read(file) }.getOrThrow()).isEqualTo(backup)

        val withoutPhotos = backup.copy(attachments = emptyList())
        assertThat(String(save(withoutPhotos))).isEqualTo(BackupFormat.encode(withoutPhotos))
        assertThat(runBlocking { filesOf(newPhone).read(file) }.getOrThrow()).isEqualTo(withoutPhotos)
    }

    @Test
    fun `whoever opens a backup learns whether it can hold photos, from a file and from bytes`() = runBlocking {
        val archive = save()
        assertThat(filesOf(newPhone).open(file).getOrThrow()).isEqualTo(BackupFiles.Opened(backup, isArchive = true))
        assertThat(filesOf(newPhone).open(archive).getOrThrow().isArchive).isTrue()
        val alone = BackupFormat.encode(backup).toByteArray()
        assertThat(filesOf(newPhone).open(alone).getOrThrow()).isEqualTo(BackupFiles.Opened(backup, isArchive = false))
        assertThat(filesOf(newPhone).open("a film".toByteArray()).error()).isEqualTo(DomainError.NOT_A_BACKUP_FILE)
    }

    @Test
    fun `the photos are on the phone before the data is, and nothing clears them away in between`() {
        save()
        val result = restore { data ->
            // The database does not know them yet
            newPhone.deleteUnneeded { emptyList() }
            assertThat(data.attachments.map { newPhone.readPicture(it)?.toList() }).isEqualTo(pictures.map { it.toList() })
            Result.success(Unit)
        }
        assertThat(result.isSuccess).isTrue()
        assertThat(restored).isEqualTo(backup)
    }

    @Test
    fun `when the restore fails, the photos do not stay`() {
        save()
        assertThat(restore { Result.failure(IllegalStateException("database is locked")) }.isFailure).isTrue()
        runBlocking { newPhone.deleteUnneeded { emptyList() } }
        assertThat(newFolder.list()).isEmpty()
    }

    @Test
    fun `a phone without room for the photos is noticed before anything is replaced`() {
        save()
        val small = object : File(newFolder.path) {
            override fun getUsableSpace() = 100_000L
        }
        assertThat(restore(photoStoreIn(small)).error()).isEqualTo(DomainError.STORAGE_FULL)
        assertThat(restored).isNull()
        assertThat(newFolder.list()).isEmpty()

        var written = 0
        val fillsUp = photoStoreIn(newFolder) { target ->
            if (++written < 3) FileOutputStream(target) else throw IOException("open failed: ENOSPC (No space left on device)")
        }
        assertThat(restore(fillsUp).error()).isEqualTo(DomainError.STORAGE_FULL)
        assertThat(restored).isNull()
    }

    @Test
    fun `a file that can not be read to its end replaces nothing`() {
        val content = save()
        every { resolver.openInputStream(file) } returns object : FilterInputStream(ByteArrayInputStream(content)) {
            var left = content.size / 2
            override fun read(target: ByteArray, offset: Int, length: Int): Int {
                if (left <= 0) throw IOException("The connection was lost")
                return super.read(target, offset, minOf(length, left)).also { left -= it }
            }
        }
        assertThat(restore().exceptionOrNull()).isInstanceOf(IOException::class.java)
        assertThat(restored).isNull()
    }

    /** As the backups in a folder and in Google Drive are: they name the photos, which lie next to them. */
    @Test
    fun `without its photos the data is restored all the same`() {
        every { resolver.openInputStream(file) } answers { ByteArrayInputStream(BackupFormat.encode(backup).toByteArray()) }
        assertThat(runBlocking { filesOf(newPhone).read(file) }.getOrThrow()).isEqualTo(backup)
        assertThat(restore().isSuccess).isTrue()
        assertThat(restored).isEqualTo(backup)
        assertThat(restored!!.attachments.count(newPhone::has)).isEqualTo(0)
    }

    @Test
    fun `a full disk is named when the backup is saved, too`() {
        every { resolver.openOutputStream(file, "wt") } returns object : OutputStream() {
            override fun write(byte: Int) = throw IOException("write failed: ENOSPC (No space left on device)")
        }
        assertThat(runBlocking { filesOf(oldPhone).write(file, backup) }.error()).isEqualTo(DomainError.STORAGE_FULL)
    }
}
