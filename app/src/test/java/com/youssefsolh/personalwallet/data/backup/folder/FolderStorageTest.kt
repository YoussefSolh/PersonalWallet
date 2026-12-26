package com.youssefsolh.personalwallet.data.backup.folder

import android.app.Application
import android.net.Uri
import android.provider.DocumentsContract
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.data.backup.StoredBackup
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.util.FolderBackupName
import com.youssefsolh.personalwallet.testutil.FakeDocuments
import com.youssefsolh.personalwallet.testutil.FakeDocuments.Step
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.FileNotFoundException
import java.io.FilterOutputStream
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Backups in a folder that another app answers for, and that can fail at every step. */
@RunWith(RobolectricTestRunner::class)
class FolderStorageTest {

    @get:Rule
    val space = TemporaryFolder()

    private val resolver = ApplicationProvider.getApplicationContext<Application>().contentResolver
    private val content = "{\"wallets\":[]}".repeat(20_000).toByteArray()
    private var folders = 0

    private fun folder(authority: String = FakeDocuments.STORAGE) = FakeDocuments.install(File(space.root, "${++folders}"), authority)

    private fun storage(documents: FakeDocuments, patienceMillis: Long = 10_000, deviceId: String = PHONE) =
        FolderStorage(DocumentFolder(resolver, documents.tree, Patience(patienceMillis)), deviceId)

    private fun nameOf(time: Long, length: Int = content.size, deviceId: String = PHONE) =
        FolderBackupName.create(time, deviceId, length.toLong())

    private fun add(storage: FolderStorage, time: Long = TIME): Result<StoredBackup> =
        runBlocking { runCatching { storage.add(content, time, isLocked = false) } }

    private fun wholeBackupsIn(documents: FakeDocuments): List<String> =
        runBlocking { storage(documents).backups() }.filter { it.isWhole }.map { it.name }

    private fun Result<*>.error() = (exceptionOrNull() as DomainException).error

    /** Three good backups of this phone, one of another, and what else people have in a folder. */
    private fun FakeDocuments.fill(): Set<String> {
        val backups = listOf(nameOf(TIME - 3 * DAY, 3), nameOf(TIME - 2 * DAY, 3), nameOf(TIME - DAY, 3), nameOf(TIME, 3, deviceId = "guest_other"))
        backups.forEach { add(it.toString(), "abc") }
        add(nameOf(TIME - 5, 9, deviceId = "guest_other").unfinished, "their part")
        add("wallet-backup.json", "mine")
        add("holiday.jpg", "beach")
        return names.toSet()
    }

    @Test
    fun `on the phone and on a card a backup gets its name only when it is known to be right`() {
        val documents = folder()
        val steps = mutableListOf<String>()
        documents.before = { step -> steps += "$step ${documents.names}" }

        val added = add(storage(documents)).getOrThrow()

        val name = nameOf(TIME)
        assertThat(added.name).isEqualTo(name.toString())
        assertThat(added.isWhole && added.isOwn).isTrue()
        assertThat(documents.names).containsExactly(name.toString())
        assertThat(documents.find(name.toString())!!.content!!.readBytes()).isEqualTo(content)
        // What has the name of a backup was written and read before
        assertThat(steps).containsAtLeast("OPEN_TO_WRITE [${name.unfinished}]", "OPEN_TO_READ [${name.unfinished}]", "RENAME [${name.unfinished}]").inOrder()
    }

    @Test
    fun `in a cloud a backup has its own name from the beginning, so that nothing is renamed on its way`() {
        val documents = folder(FakeDocuments.CLOUD)
        val steps = mutableListOf<Step>()
        documents.before = { steps += it }

        assertThat(add(storage(documents)).getOrThrow().isWhole).isTrue()

        assertThat(documents.names).containsExactly(nameOf(TIME).toString())
        assertThat(steps).containsAtLeast(Step.OPEN_TO_WRITE, Step.OPEN_TO_READ).inOrder()
        assertThat(steps).doesNotContain(Step.RENAME)
    }

    @Test
    fun `a folder that can't rename gets whole backups too`() {
        val documents = folder().apply { canRename = false }
        assertThat(add(storage(documents)).getOrThrow().isWhole).isTrue()
        assertThat(documents.names).containsExactly(nameOf(TIME).toString())
        assertThat(documents.find(nameOf(TIME).toString())!!.content!!.readBytes()).isEqualTo(content)
    }

    @Test
    fun `nothing is written anywhere but in the folder, whatever address its app answers with`() {
        val own = File(space.root, "a file of this app").apply { writeText("do not touch") }
        val addresses = listOf(Uri.fromFile(own), DocumentsContract.buildDocumentUri("org.example.other", "any"))
        for (authority in listOf(FakeDocuments.STORAGE, FakeDocuments.CLOUD)) for (address in addresses) {
            val documents = folder(authority).apply { leadsTo = address }
            assertWithMessage("$authority, $address").that(add(storage(documents)).isFailure).isTrue()
            assertThat(own.readText()).isEqualTo("do not touch")
        }
    }

    @Test
    fun `a failure at any step loses nothing, and leaves nothing that looks like a backup`() {
        for (authority in listOf(FakeDocuments.STORAGE, FakeDocuments.CLOUD)) for (canRename in listOf(true, false)) {
            val steps = stepsOf(authority, canRename)
            for (failing in steps.indices) for (problem in problemsOf(steps[failing])) {
                val case = "$authority, renames: $canRename, ${problem.javaClass.simpleName} at step $failing (${steps[failing]})"
                val documents = folder(authority).also { it.canRename = canRename }
                val before = documents.fill()
                var count = 0
                documents.before = { if (count++ == failing) throw problem }

                val result = add(storage(documents))

                documents.before = {}
                assertWithMessage(case).that(documents.names).containsAtLeastElementsIn(before)
                val new = wholeBackupsIn(documents) - before
                if (result.isSuccess) {
                    // The step was one that can be done without
                    assertWithMessage(case).that(new).containsExactly(nameOf(TIME).toString())
                } else {
                    assertWithMessage(case).that(result.exceptionOrNull()).isInstanceOf(DomainException::class.java)
                    assertWithMessage(case).that(new).isEmpty()
                }

                // And the next one works
                assertWithMessage(case).that(add(storage(documents), TIME + DAY).isSuccess).isTrue()
                assertWithMessage(case).that(documents.names).contains(nameOf(TIME + DAY).toString())
            }
        }
    }

    @Test
    fun `when the app is ended at any step nothing is lost, and the next run clears up`() {
        for (authority in listOf(FakeDocuments.STORAGE, FakeDocuments.CLOUD)) for (canRename in listOf(true, false)) {
            val steps = stepsOf(authority, canRename)
            for (last in steps.indices) {
                val case = "$authority, renames: $canRename, ended before step $last (${steps[last]})"
                val documents = folder(authority).also { it.canRename = canRename }
                val before = documents.fill()
                var count = 0
                // From then on nothing the app does reaches the folder any more, not even clearing up
                documents.before = { if (count++ >= last) throw IllegalStateException("The app is gone") }
                add(storage(documents))
                documents.before = {}

                assertWithMessage(case).that(documents.names).containsAtLeastElementsIn(before)
                // Whatever is there with a new name is complete, or it is not taken for a backup
                val new = wholeBackupsIn(documents) - before
                new.forEach { assertWithMessage(case).that(documents.find(it)!!.content!!.readBytes()).isEqualTo(content) }

                assertWithMessage(case).that(add(storage(documents), TIME + DAY).isSuccess).isTrue()
                val unfinished = documents.names.filter { it.endsWith(".unfinished") }
                assertWithMessage(case).that(unfinished).containsExactly(nameOf(TIME - 5, 9, deviceId = "guest_other").unfinished)
                assertWithMessage(case).that(documents.names).containsAtLeastElementsIn(before)
            }
        }
    }

    /** The steps of a backup that works. */
    private fun stepsOf(authority: String, canRename: Boolean): List<Step> {
        val documents = folder(authority).also { it.canRename = canRename }
        documents.fill()
        return buildList {
            documents.before = { add(it) }
            add(storage(documents)).getOrThrow()
        }
    }

    /** What the apps behind such folders really throw. */
    private fun problemsOf(step: Step): List<Exception> = listOfNotNull(
        FileNotFoundException("Missing file").takeIf { step != Step.LIST },
        SecurityException("Permission Denial: reading requires that you obtain access"),
        IllegalStateException("Failed to touch"),
        IllegalArgumentException("Failed to determine if one is a child of the other"),
        UnsupportedOperationException("not supported")
    )

    @Test
    fun `a full folder is told apart, and what was written in vain does not take up more of it`() {
        val documents = folder()
        val before = documents.fill()
        documents.outputFor = { entry -> breakingAfter(entry, content.size / 2, IOException("write failed: ENOSPC (No space left on device)")) }

        assertThat(add(storage(documents)).error()).isEqualTo(DomainError.FOLDER_FULL)
        assertThat(documents.names).containsExactlyElementsIn(before)
    }

    @Test
    fun `an app that hangs up in the middle of the file has not taken the backup`() {
        for (authority in listOf(FakeDocuments.STORAGE, FakeDocuments.CLOUD)) {
            val documents = folder(authority)
            val before = documents.fill()
            documents.outputFor = { entry -> breakingAfter(entry, 100, IOException("write failed: EPIPE (Broken pipe)")) }
            assertThat(add(storage(documents)).error()).isEqualTo(DomainError.FOLDER_NO_ANSWER)
            assertThat(documents.names).containsExactlyElementsIn(before)
        }
    }

    private fun breakingAfter(entry: FakeDocuments.Entry, length: Int, problem: IOException) =
        object : FilterOutputStream(entry.content!!.outputStream()) {
            private var written = 0
            override fun write(piece: ByteArray, offset: Int, count: Int) {
                val fits = minOf(count, length - written)
                out.write(piece, offset, fits)
                written += fits
                if (fits < count) throw problem
            }
        }

    @Test
    fun `a file that comes back different is not a backup`() {
        val documents = folder()
        val before = documents.fill()
        // One bit, as a worn memory card does it
        documents.before = { step ->
            if (step == Step.OPEN_TO_READ) documents.find(nameOf(TIME).unfinished)!!.content!!.apply {
                writeBytes(readBytes().also { it[777] = (it[777].toInt() xor 1).toByte() })
            }
        }
        assertThat(add(storage(documents)).error()).isEqualTo(DomainError.BACKUP_DIFFERS)
        assertThat(documents.names).containsExactlyElementsIn(before)
    }

    @Test
    fun `a file that swallows its end is not a backup`() {
        val documents = folder(FakeDocuments.CLOUD)
        documents.outputFor = { entry ->
            object : FilterOutputStream(entry.content!!.outputStream()) {
                private var written = 0
                override fun write(piece: ByteArray, offset: Int, count: Int) {
                    // Without a word, as a pipe to an app that has given up
                    if (written < 100_000) out.write(piece, offset, count)
                    written += count
                }
            }
        }
        assertThat(add(storage(documents)).error()).isEqualTo(DomainError.BACKUP_DIFFERS)
        assertThat(documents.names).isEmpty()
    }

    @Test
    fun `each trouble with the folder has a name that says what to do`() {
        folder().let { documents ->
            documents.isGone = true
            assertThat(add(storage(documents)).error()).isEqualTo(DomainError.FOLDER_GONE)
        }
        folder().let { documents ->
            documents.canCreate = false
            assertThat(add(storage(documents)).error()).isEqualTo(DomainError.FOLDER_NOT_USABLE)
        }
        folder(FakeDocuments.CLOUD).let { documents ->
            documents.before = { throw SecurityException("Permission Denial") }
            assertThat(add(storage(documents)).error()).isEqualTo(DomainError.FOLDER_NOT_ALLOWED)
        }
        folder(FakeDocuments.CLOUD).let { documents ->
            documents.nameFor = { it.replace(".json", ".txt") }
            assertThat(add(storage(documents)).error()).isEqualTo(DomainError.FOLDER_NOT_USABLE)
            assertThat(documents.names).isEmpty()
        }
    }

    @Test(timeout = 20_000)
    fun `an app that never answers is not waited for, whatever step it hangs in`() {
        for (hanging in Step.entries) {
            val documents = folder(if (hanging == Step.RENAME) FakeDocuments.STORAGE else FakeDocuments.CLOUD)
            val end = CountDownLatch(1)
            documents.before = { if (it == hanging) end.await() }
            if (hanging == Step.DELETE) documents.add(nameOf(TIME - DAY).unfinished, "a part")

            val result = add(storage(documents, patienceMillis = 200))
            assertWithMessage("$hanging").that(result.error()).isEqualTo(DomainError.FOLDER_NO_ANSWER)
            end.countDown()
        }
    }

    @Test(timeout = 20_000)
    fun `a call that comes back late takes nothing away that another run has made meanwhile`() = runBlocking {
        val documents = folder().apply { hasPathsAsIds = true }
        val photo = "a".repeat(32) + ".photo"
        val end = CountDownLatch(1)
        documents.before = { if (it == Step.OPEN_TO_READ) end.await() }
        val first = runCatching { storage(documents, patienceMillis = 200).addPhoto(photo, content) }
        assertThat(first.error()).isEqualTo(DomainError.FOLDER_NO_ANSWER)

        documents.before = {}
        val second = storage(documents)
        second.photos().forEach { second.deletePhoto(it) }
        second.addPhoto(photo, content)

        val isDeleted = CountDownLatch(1)
        documents.before = { if (it == Step.DELETE) isDeleted.countDown() }
        end.countDown()
        assertThat(isDeleted.await(1, TimeUnit.SECONDS)).isFalse()
        assertThat(second.photos().single().size).isEqualTo(content.size)
    }

    @Test
    fun `a cloud that calls a new file empty while it sends it has taken the backup`() {
        val documents = folder(FakeDocuments.CLOUD).apply { lengthOf = { 0L } }
        val added = add(storage(documents)).getOrThrow()
        assertThat(added.isWhole).isTrue()
        assertThat(added.size).isEqualTo(content.size)
        // Later the length counts
        assertThat(wholeBackupsIn(documents)).isEmpty()
        documents.lengthOf = { it.content?.length() }
        assertThat(wholeBackupsIn(documents)).containsExactly(added.name)
    }

    @Test
    fun `a cloud that is still loading is asked again before its list is believed`() {
        val documents = folder(FakeDocuments.CLOUD)
        documents.fill()
        documents.loadingAnswers = 2
        assertThat(wholeBackupsIn(documents)).hasSize(4)
    }

    @Test(timeout = 20_000)
    fun `one that goes on loading for ever is given up`() {
        val documents = folder(FakeDocuments.CLOUD)
        documents.loadingAnswers = Int.MAX_VALUE
        assertThat(add(storage(documents, patienceMillis = 200)).error()).isEqualTo(DomainError.FOLDER_NO_ANSWER)
    }

    @Test
    fun `a list that is not complete is not believed, or photos and backups would be missed that are there`() {
        val documents = folder(FakeDocuments.CLOUD)
        documents.trouble = "Sign in to see your files"
        assertThat(add(storage(documents)).error()).isEqualTo(DomainError.FOLDER_NO_ANSWER)
        assertThat(runBlocking { runCatching { storage(documents).photos() } }.error()).isEqualTo(DomainError.FOLDER_NO_ANSWER)
    }

    @Test
    fun `the list has every backup, and says which are of this phone and which are only a part`() {
        val documents = folder()
        documents.add(nameOf(TIME, 3).toString(), "abc")
        documents.add(nameOf(TIME - DAY, 3).toString(), "ab")
        documents.add(nameOf(TIME - 2 * DAY, 3, "guest_other").toString(), "abc")
        documents.add(nameOf(TIME - 3 * DAY, 3).toString().replace(".json", " (1).json"), "abc")
        documents.add(nameOf(TIME, 3).unfinished, "abc")
        documents.add("notes.json", "{}")

        val found = runBlocking { storage(documents).backups() }.associate { it.time to (it.isOwn to it.isWhole) }

        assertThat(found).containsExactly(
            TIME, true to true,
            TIME - DAY, true to false,
            TIME - 2 * DAY, false to true,
            // Somebody has copied it, so it is not the app's to delete
            TIME - 3 * DAY, false to true
        )
    }

    @Test
    fun `a folder that does not tell lengths is believed until the file is read`() {
        val documents = folder(FakeDocuments.CLOUD).apply { lengthOf = { null } }
        assertThat(add(storage(documents)).getOrThrow().size).isEqualTo(content.size)
        assertThat(wholeBackupsIn(documents)).hasSize(1)
    }

    @Test
    fun `a backup is read as it was written, and deleting one that is gone is no failure`() = runBlocking {
        val documents = folder()
        val storage = storage(documents)
        val backup = storage.add(content, TIME, isLocked = true)
        assertThat(backup.name).endsWith(".backup")
        assertThat(storage.read(backup)).isEqualTo(content)

        storage.delete(backup)
        assertThat(documents.names).isEmpty()
        storage.delete(backup)
    }

    @Test
    fun `photos lie in a folder of their own, each of them once`() = runBlocking {
        val documents = folder()
        val storage = storage(documents)
        assertThat(storage.photos()).isEmpty()
        val first = "a".repeat(32) + ".photo"
        val second = "b".repeat(32) + ".photo"
        storage.addPhoto(first, "one".toByteArray())
        storage.addPhoto(second, "second".toByteArray())

        assertThat(documents.names).containsExactly("wallet-backup-photos")
        val again = storage(documents)
        val photos = again.photos().sortedBy { it.name }
        assertThat(photos.map { it.name to it.size }).containsExactly(first to 3L, second to 6L).inOrder()
        assertThat(String(again.readPhoto(photos[1]))).isEqualTo("second")

        again.deletePhoto(photos[0])
        assertThat(again.photos().map { it.name }).containsExactly(second)
        // Other pictures in there are not the app's
        documents.add("holiday.jpg", "beach", parent = documents.find("wallet-backup-photos")!!.id)
        assertThat(again.photos().map { it.name }).containsExactly(second)
        Unit
    }

    @Test
    fun `a photo that was cut off is not left behind`() = runBlocking {
        val documents = folder()
        val storage = storage(documents)
        documents.outputFor = { entry -> breakingAfter(entry, 2, IOException("write failed: ENOSPC (No space left on device)")) }
        val result = runCatching { storage.addPhoto("a".repeat(32) + ".photo", "one".toByteArray()) }
        assertThat(result.error()).isEqualTo(DomainError.FOLDER_FULL)
        documents.outputFor = null
        assertThat(storage(documents).photos()).isEmpty()
    }

    private companion object {
        const val PHONE = "guest_this"
        const val DAY = 86_400_000L
        const val TIME = 1_798_101_015_000L
    }

    @Test
    fun `the name of a backup tells whether it is locked`() = runBlocking<Unit> {
        val storage = storage(folder())
        for ((time, isLocked) in listOf(TIME to false, TIME + 60_000 to true)) {
            storage.add("content".toByteArray(), time, isLocked)
            assertThat(storage.backups().maxBy { it.time }.isLocked).isEqualTo(isLocked)
        }
    }

    @Test
    fun `the beginning of a backup can be read without the rest`() = runBlocking<Unit> {
        val documents = folder()
        val backup = add(storage(documents)).getOrThrow()
        assertThat(storage(documents).readBeginning(backup, 4)).isEqualTo(content.copyOf(4))
        assertThat(storage(documents).readBeginning(backup, content.size + 10)).isEqualTo(content)
    }
}
