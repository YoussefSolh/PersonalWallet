package com.youssefsolh.personalwallet.data.backup

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.backup.AutoBackupRun.Outcome
import com.youssefsolh.personalwallet.domain.util.FolderBackupName
import com.youssefsolh.personalwallet.testutil.FakeDocuments
import com.youssefsolh.personalwallet.testutil.FakeDocuments.Step
import com.youssefsolh.personalwallet.testutil.TestPhone
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/** "Delete all my data" at a moment when a backup is just being made, or photos are just coming back. */
@RunWith(RobolectricTestRunner::class)
class DeletingEverythingTest {

    @get:Rule
    val space = TemporaryFolder()

    private val pictures = List(3) { Random(it).nextBytes(20_000) }
    private val card by lazy { FakeDocuments.install(File(space.root, "card")) }
    private val phones = mutableListOf<TestPhone>()

    @Before
    fun setUp() {
        mockkObject(WorkManager.Companion)
        every { WorkManager.getInstance(any()) } returns mockk(relaxed = true)
    }

    @After
    fun tearDown() {
        phones.forEach { it.database.close() }
        unmockkObject(WorkManager.Companion)
    }

    private suspend fun phone(name: String = "old") = TestPhone(name, File(space.root, name), startsAt = START).also {
        phones += it
        it.begin()
        it.enter("Lunch", *pictures.toTypedArray())
    }

    /** At the same time as the test, as on a phone. */
    private fun <T> CoroutineScope.meanwhile(work: suspend () -> T): Deferred<T> = async(Dispatchers.Default) { work() }

    private suspend fun <T> Deferred<T>.inTime(): T = withTimeout(20_000) { await() }

    /** It has to wait, so nothing may be gone yet. */
    private suspend fun assertWaits(deletion: Deferred<*>, phone: TestPhone) {
        delay(200)
        assertThat(deletion.isCompleted).isFalse()
        assertThat(phone.entries()).containsExactly("Lunch")
    }

    @Test
    fun `a backup that is on its way to Google Drive does not stay there`() = runBlocking {
        val phone = phone().apply { connectDrive() }
        val sending = CompletableDeferred<Unit>()
        val arrives = CompletableDeferred<Unit>()
        phone.drive.before = { request ->
            if (request == "upload") {
                sending.complete(Unit)
                arrives.await()
            }
        }
        val night = meanwhile { phone.backUpToDrive() }
        sending.inTime()
        val deletion = meanwhile { phone.deleteEverything(alsoInDrive = true) }
        assertWaits(deletion, phone)

        arrives.complete(Unit)
        assertThat(deletion.inTime().getOrThrow()).isTrue()
        // It has not begun with the photos any more
        assertThat(night.inTime()).isEqualTo(Outcome.TRY_AGAIN)
        assertThat(phone.drive.files).isEmpty()
        assertThat(phone.entries()).isEmpty()
        assertThat(phone.backUpToDrive()).isEqualTo(Outcome.NOT_DUE)
        assertThat(phone.drive.files).isEmpty()
    }

    @Test
    fun `a backup that begins in the middle of it finds nothing to do`() = runBlocking {
        val phone = phone().apply { connectDrive() }
        assertThat(phone.backUpToDrive()).isEqualTo(Outcome.DONE)
        assertThat(phone.drive.backups).hasSize(1)
        assertThat(phone.drive.photos).hasSize(3)
        phone.now += DAY
        phone.enter("Rent")

        val listed = CompletableDeferred<Unit>()
        val goOn = CompletableDeferred<Unit>()
        phone.drive.before = { request ->
            if (request == "delete") {
                listed.complete(Unit)
                goOn.await()
            }
        }
        val deletion = meanwhile { phone.deleteEverything(alsoInDrive = true) }
        listed.inTime()
        val night = meanwhile { phone.backUpToDrive() }
        delay(200)
        assertThat(night.isCompleted).isFalse()

        goOn.complete(Unit)
        assertThat(deletion.inTime().getOrThrow()).isTrue()
        assertThat(night.inTime()).isEqualTo(Outcome.NOT_DUE)
        assertThat(phone.drive.files).isEmpty()
    }

    @Test
    fun `a backup that is on its way into a folder arrives as a whole, and then the app lets go of the folder`() = runBlocking {
        val phone = phone().apply { chooseFolder(card.tree) }
        val resolver = ApplicationProvider.getApplicationContext<Application>().contentResolver
        assertThat(resolver.persistedUriPermissions).hasSize(1)
        val writing = CompletableDeferred<Unit>()
        val goOn = CountDownLatch(1)
        card.before = { step ->
            if (step == Step.OPEN_TO_WRITE) {
                writing.complete(Unit)
                goOn.await(20, TimeUnit.SECONDS)
            }
        }
        val night = meanwhile { phone.backUp() }
        writing.inTime()
        val deletion = meanwhile { phone.deleteEverything(alsoInDrive = false) }
        assertWaits(deletion, phone)

        goOn.countDown()
        assertThat(deletion.inTime().getOrThrow()).isTrue()
        night.inTime()
        val backup = card.names.single { it != "wallet-backup-photos" }
        assertThat(FolderBackupName.parse(backup)!!.length).isEqualTo(card.find(backup)!!.content!!.length())
        assertThat(resolver.persistedUriPermissions).isEmpty()
        assertThat(phone.folder.chosen.first()).isNull()
    }

    @Test
    fun `photos that are on their way back stop coming`() = runBlocking {
        phone().apply { chooseFolder(card.tree) }.backUp()
        val phone = TestPhone("new", File(space.root, "new"), startsAt = START).also { phones += it }
        val storage = phone.folder.storageOf(card.tree)
        val source = BackupSource.Kept(storage, phone.keeper.list(storage).getOrThrow().single())
        assertThat(phone.restorer.restore(source, phone.restorer.open(source).getOrThrow().backup).getOrThrow()).isEqualTo(3)

        val reading = CompletableDeferred<Unit>()
        val goOn = CountDownLatch(1)
        card.before = { step ->
            if (step == Step.OPEN_TO_READ) {
                reading.complete(Unit)
                goOn.await(20, TimeUnit.SECONDS)
            }
        }
        val photos = meanwhile { phone.photoReturn.run(isLastTry = true) }
        reading.inTime()
        val deletion = meanwhile { phone.deleteEverything(alsoInDrive = false) }
        assertWaits(deletion, phone)

        goOn.countDown()
        assertThat(deletion.inTime().getOrThrow()).isTrue()
        // It would be tried again a little later, and by then nobody waits for photos any more
        assertThat(photos.inTime()).isTrue()
        assertThat(phone.photoReturn.run(isLastTry = true)).isFalse()
        assertThat(phone.photoReturn.state.first()).isEqualTo(PhotoReturn.State())
        assertThat(phone.pictures()).isEmpty()
    }

    private companion object {
        const val DAY = 24 * 60 * 60 * 1000L
        const val START = 1_798_101_015_000L
    }
}
