package com.youssefsolh.personalwallet.data.photos

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.testutil.photoStoreIn
import com.youssefsolh.personalwallet.testutil.put
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
class PhotoStoreTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private val folder by lazy { File(temporary.root, "photos") }
    private val store by lazy { photoStoreIn(folder) }
    private val picture = Random(1).nextBytes(30_000)

    private fun names() = folder.list().orEmpty().toList()

    @Test
    fun `a stored picture is read again, and only with its own key and checksum`() {
        val photo = store.put(picture)

        assertThat(store.readPicture(photo)).isEqualTo(picture)
        assertThat(store.has(photo)).isTrue()
        assertThat(store.readPicture(photo.copy(fileKey = PhotoCipher.newKey()))).isNull()
        assertThat(store.readPicture(photo.copy(checksum = "0".repeat(64)))).isNull()
        assertThat(File(folder, photo.fileName).readBytes().toList().windowed(16, 977))
            .containsNoneIn(picture.toList().windowed(16, 977))
    }

    @Test
    fun `a damaged or missing file is noticed`() {
        val photo = store.put(picture)
        val file = File(folder, photo.fileName)
        file.writeBytes(file.readBytes().also { it[5_000] = (it[5_000] + 1).toByte() })
        assertThat(store.readPicture(photo)).isNull()

        file.writeBytes(file.readBytes().copyOf(4_000))
        assertThat(store.has(photo)).isFalse()
        assertThat(store.readPicture(photo)).isNull()

        assertThat(file.delete()).isTrue()
        assertThat(store.has(photo)).isFalse()
        assertThat(store.readPicture(photo)).isNull()
        assertThrows(IOException::class.java) { store.open(photo.fileName) }
    }

    /** Writes a part and then fails, as on a full phone. */
    private class Failing(file: File, private val message: String) : FileOutputStream(file) {
        override fun write(content: ByteArray) {
            super.write(content, 0, content.size / 2)
            throw IOException(message)
        }
    }

    @Test
    fun `a full phone is named, and half a photo is not left behind`() {
        val full = photoStoreIn(folder) { Failing(it, "write failed: ENOSPC (No space left on device)") }
        val error = assertThrows(DomainException::class.java) { full.put(picture) }
        assertThat(error.error).isEqualTo(DomainError.STORAGE_FULL)

        val broken = photoStoreIn(folder) { Failing(it, "write failed: EIO (I/O error)") }
        assertThat(assertThrows(Exception::class.java) { broken.put(picture) }).isNotInstanceOf(IOException::class.java)
        assertThat(names()).isEmpty()
    }

    @Test
    fun `what the app was writing when it was stopped is no photo, and goes`() = runBlocking {
        val photo = store.put(picture)
        File(folder, store.newName() + ".new").writeBytes(picture.copyOf(100))

        store.deleteUnneeded { listOf(photo.fileName) }

        assertThat(names()).containsExactly(photo.fileName)
        Unit
    }

    @Test
    fun `a name can not lead out of the folder`() {
        val secret = File(temporary.root, "secret").apply { writeText("secret") }
        for (name in listOf("../secret", "/etc/hosts", "..", "", "secret", "a/b.photo", "${"0".repeat(32)}.photo/../../secret")) {
            val photo = store.put(picture).copy(fileName = name)
            assertThat(store.has(photo)).isFalse()
            assertThat(store.readPicture(photo)).isNull()
            assertThat(store.isTaken(name)).isFalse()
            assertThrows(IOException::class.java) { store.open(name) }
            assertThrows(IllegalArgumentException::class.java) { store.write(name, picture) }
            store.delete(name)
        }
        assertThat(secret.readText()).isEqualTo("secret")
    }

    @Test
    fun `files are cleared away when nothing needs them, not before`() = runBlocking {
        val (kept, deleted, undoable) = List(3) { store.put(picture) }
        store.hold(undoable.fileName)
        store.hold(undoable.fileName)
        store.release(undoable.fileName)

        store.deleteUnneeded { listOf(kept.fileName) }
        assertThat(names()).containsExactly(kept.fileName, undoable.fileName)
        assertThat(store.has(deleted)).isFalse()

        store.release(undoable.fileName)
        store.deleteUnneeded { listOf(kept.fileName) }
        assertThat(names()).containsExactly(kept.fileName)
        Unit
    }

    @Test
    fun `a photo that is deleted in this very moment can still be brought back`() = runBlocking {
        val photo = store.put(picture)

        store.deleteUnneeded {
            // It is held first. Then the database forgets it, and no longer names it here
            store.hold(photo.fileName)
            emptyList()
        }

        assertThat(names()).containsExactly(photo.fileName)
        Unit
    }

    @Test
    fun `a photo that is added in this very moment stays`() = runBlocking {
        val name = store.newName()
        store.hold(name)
        store.write(name, picture)
        val inDatabase = mutableListOf<String>()

        store.deleteUnneeded {
            // The database hears of it only now, and the hold ends before the answer comes
            inDatabase += name
            store.release(name)
            inDatabase
        }

        assertThat(names()).containsExactly(name)
        Unit
    }
}
