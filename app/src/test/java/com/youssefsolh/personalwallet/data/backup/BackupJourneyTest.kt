package com.youssefsolh.personalwallet.data.backup

import android.app.Application
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.data.backup.AutoBackupRun.Outcome
import com.youssefsolh.personalwallet.data.backup.folder.FolderStorage
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.BackupPlace
import com.youssefsolh.personalwallet.domain.model.BackupWarning
import com.youssefsolh.personalwallet.domain.repository.CheckResult
import com.youssefsolh.personalwallet.domain.util.BackupFormat
import com.youssefsolh.personalwallet.testutil.FakeDocuments
import com.youssefsolh.personalwallet.testutil.FakeDocuments.Step
import com.youssefsolh.personalwallet.testutil.TestPhone
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import kotlin.random.Random

/** From the database of one phone through a folder to another phone, with nothing in between that is only pretended. */
@RunWith(RobolectricTestRunner::class)
class BackupJourneyTest {

    @get:Rule
    val space = TemporaryFolder()

    private val phones = mutableListOf<TestPhone>()
    private val pictures = List(3) { Random(it).nextBytes(40_000) }
    private val card by lazy { FakeDocuments.install(File(space.root, "card")) }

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

    private fun phone(name: String, startsAt: Long = START) = TestPhone(name, File(space.root, name), startsAt).also { phones += it }

    /** The phone people have had for a while, with entries, photos, and a folder for backups. */
    private suspend fun oldPhone() = phone("old").apply {
        begin()
        enter("Lunch", pictures[0], pictures[1])
        enter("Rent", pictures[2])
        chooseFolder(card.tree)
    }

    private suspend fun TestPhone.health() = watch.health().first()
    private suspend fun TestPhone.restoreNewest(password: CharArray? = null): Result<Int> {
        val storage = folder.storageOf(card.tree)
        val source = BackupSource.Kept(storage, keeper.list(storage).getOrThrow().first())
        return restorer.open(source, password).mapCatching { restorer.restore(source, it.backup, password).getOrThrow() }
    }

    private fun Result<*>.error() = (exceptionOrNull() as DomainException).error
    private fun List<ByteArray>.asLists() = map { it.toList() }
    private val backups get() = card.names.filter { it.startsWith("wallet-backup-2") }
    private val photosThere get() = card.find("wallet-backup-photos")?.let { card.childrenOf(it.id) }.orEmpty()

    @Test
    fun `a phone breaks, and the next one has everything, photos included`() = runBlocking {
        val old = oldPhone()
        assertThat(old.backUp()).isEqualTo(Outcome.DONE)
        assertThat(backups).hasSize(1)
        assertThat(photosThere).hasSize(3)

        val new = phone("new")
        val storage = new.folder.storageOf(card.tree)
        val found = new.keeper.list(storage).getOrThrow().single()
        assertThat(found.isWhole).isTrue()
        assertThat(found.isOwn).isFalse()
        assertThat(new.folder.nameOf(card.tree)).isEqualTo("Backups")

        // The numbers are back at once, and the photos follow
        assertThat(new.restoreNewest().getOrThrow()).isEqualTo(3)
        assertThat(new.entries()).containsExactly("Lunch", "Rent")
        assertThat(new.pictures()).isEmpty()
        assertThat(new.photoReturn.state.first().toCome).isEqualTo(3)

        assertThat(new.photoReturn.run(isLastTry = false)).isFalse()
        assertThat(new.pictures()).containsExactlyElementsIn(pictures.asLists())
        assertThat(new.photoReturn.state.first()).isEqualTo(PhotoReturn.State())

        // The user has not answered yet whether backups go on there, and still the data counts as saved
        val health = new.health()
        assertThat(health.newest?.place).isEqualTo(BackupPlace.FOLDER)
        assertThat(health.warning).isNull()
        assertThat(health.isChangedSince).isFalse()

        // Both phones use the folder from now on, and neither pushes out what the other has
        new.chooseFolder(card.tree)
        repeat(7) {
            new.now += DAY
            new.enter("Day $it")
            assertThat(new.backUp()).isEqualTo(Outcome.DONE)
        }
        assertThat(backups).hasSize(6)
        assertThat(photosThere.size).isAtLeast(3)
        assertThat(old.keeper.look(old.folder.storage()).getOrThrow().single { it.isOwn }.name).isEqualTo(found.name)
    }

    @Test
    fun `with a password for backups the next phone has to know it, and nobody can read anything in the folder`() = runBlocking {
        val old = oldPhone()
        old.lock.turnOn("my dog eats blue socks".toCharArray())
        old.backUp()
        assertThat(backups.single()).endsWith(".backup")
        assertThat(card.find(backups.single())!!.text).doesNotContain("Lunch")

        val new = phone("new")
        assertThat(new.restoreNewest().error()).isEqualTo(DomainError.PASSWORD_NEEDED)
        assertThat(new.restoreNewest("my cat eats blue socks".toCharArray()).error()).isEqualTo(DomainError.WRONG_PASSWORD)
        assertThat(new.restoreNewest("my dog eats blue socks".toCharArray()).getOrThrow()).isEqualTo(3)
        new.photoReturn.run(isLastTry = true)
        assertThat(new.pictures()).containsExactlyElementsIn(pictures.asLists())
        Unit
    }

    private suspend fun TestPhone.monthly() =
        preferences.setAutoBackup(FolderStorage.RECORD_ID, AutoBackupSettings(AutoBackupInterval.MONTHLY, since = now))

    @Test
    fun `after a change of the password the next night brings a backup that opens with it, however rarely they are made`() = runBlocking {
        val old = oldPhone().apply { monthly() }
        old.backUp()
        old.now += DAY
        assertThat(old.backUp()).isEqualTo(Outcome.NOT_DUE)

        for ((count, password) in listOf("my dog eats blue socks", "my cat eats red socks").withIndex()) {
            old.lock.turnOn(password.toCharArray())
            assertThat(old.backUp()).isEqualTo(Outcome.DONE)
            assertThat(backups).hasSize(count + 2)
            assertThat(phone("new $count").restoreNewest(password.toCharArray()).isSuccess).isTrue()
            old.now += DAY
            assertThat(old.backUp()).isEqualTo(Outcome.NOT_DUE)
        }
        old.lock.turnOff()
        assertThat(old.backUp()).isEqualTo(Outcome.DONE)
        assertThat(phone("newest").restoreNewest().isSuccess).isTrue()
    }

    @Test
    fun `a password that is changed while a backup is on its way locks the next one`() = runBlocking {
        val old = oldPhone()
        old.lock.turnOn("my dog eats blue socks".toCharArray())
        card.before = { if (it == Step.RENAME) runBlocking { old.lock.turnOn("my cat eats red socks".toCharArray()) } }
        assertThat(old.backUp()).isEqualTo(Outcome.DONE)
        card.before = {}

        old.now += DAY
        assertThat(old.backUp()).isEqualTo(Outcome.DONE)
        assertThat(phone("new").restoreNewest("my cat eats red socks".toCharArray()).isSuccess).isTrue()
    }

    @Test
    fun `nothing new, nothing copied`() = runBlocking {
        val old = oldPhone()
        old.backUp()
        val before = card.names
        repeat(3) {
            old.now += DAY
            assertThat(old.backUp()).isEqualTo(Outcome.DONE)
        }
        assertThat(card.names).isEqualTo(before)
        assertThat(photosThere).hasSize(3)
        // And that is not mistaken for a backup that does not work
        assertThat(old.health().warning).isNull()
        assertThat(old.health().isChangedSince).isFalse()
    }

    @Test
    fun `one that is stopped in the middle of the photos goes on the next time`() = runBlocking {
        val old = oldPhone()
        var created = 0
        card.before = { if (it == Step.CREATE && ++created == 4) throw IOException("The phone was switched off") }
        assertThat(old.backUp(isLastTry = false)).isEqualTo(Outcome.TRY_AGAIN)
        card.before = {}
        // The records are safe, and one photo of three
        assertThat(backups).hasSize(1)
        assertThat(photosThere).hasSize(1)
        assertThat(old.health().newest?.photosToCome).isEqualTo(2)

        assertThat(old.backUp()).isEqualTo(Outcome.DONE)
        assertThat(backups).hasSize(1)
        assertThat(photosThere).hasSize(3)
        assertThat(old.health().newest?.photosToCome).isEqualTo(0)
    }

    /** Its number of calls depends on how the app works, so the test goes on until none has failed. */
    @Test
    fun `whatever call of a night's run fails, the older backup stays, and the next night makes up for it`() = runBlocking {
        for (authority in listOf(FakeDocuments.STORAGE, FakeDocuments.CLOUD)) {
            var failing = 0
            while (failsAt(failing, authority)) failing++
            assertThat(failing).isAtLeast(10)
        }
    }

    /** Returns false when the run has fewer calls. */
    private suspend fun failsAt(number: Int, authority: String): Boolean {
        val case = "$authority, call $number"
        val documents = FakeDocuments.install(File(space.root, case), authority)
        val phone = phone(case).apply {
            begin()
            enter("Lunch", pictures[0])
            chooseFolder(documents.tree)
            backUp()
            now += DAY
            enter("Shoes", pictures[1])
        }
        val before = documents.names
        var calls = 0
        documents.before = { if (calls++ == number) throw IllegalStateException("The app behind the folder has crashed") }
        phone.backUp()
        documents.before = {}
        if (calls <= number) return false

        suspend fun backups() = phone.folder.storage().let { storage -> phone.keeper.list(storage).getOrThrow().filter { it.isWhole }.map { storage.read(it) } }
        assertWithMessage(case).that(documents.names).containsAtLeastElementsIn(before)
        // Whatever counts as a backup can be read
        backups().forEach { BackupFormat.decode(String(it)) }

        phone.now += DAY
        assertWithMessage(case).that(phone.backUp()).isEqualTo(Outcome.DONE)
        assertWithMessage(case).that(BackupFormat.decode(String(backups().first())).transactions.map { it.description }).containsExactly("Lunch", "Shoes")
        assertWithMessage(case).that(documents.childrenOf(documents.find("wallet-backup-photos")!!.id)).hasSize(2)
        assertWithMessage(case).that(documents.names.filter { it.endsWith(".unfinished") }).isEmpty()
        assertWithMessage(case).that(phone.health().warning).isNull()
        return true
    }

    @Test
    fun `an app that can't read its database leaves every backup alone`() = runBlocking {
        val old = oldPhone()
        old.backUp()
        val before = card.names
        old.now += DAY
        old.database.openHelper.writableDatabase.execSQL("DROP TABLE wallets")
        assertThat(old.backUp()).isEqualTo(Outcome.FAILED)
        assertThat(card.names).isEqualTo(before)
    }

    @Test
    fun `an app that is empty leaves every backup alone`() = runBlocking {
        oldPhone().backUp()
        val before = card.names
        val empty = phone("new")
        empty.chooseFolder(card.tree)
        assertThat(empty.backUp()).isEqualTo(Outcome.NOT_DUE)
        assertThat(card.names).isEqualTo(before)
    }

    @Test
    fun `what keeps backups from working is known until it is over`() = runBlocking {
        val old = oldPhone()
        old.backUp()
        val problems = listOf<Pair<DomainError, FakeDocuments.() -> Unit>>(
            DomainError.FOLDER_GONE to { isGone = true },
            DomainError.FOLDER_NOT_USABLE to { canCreate = false },
            DomainError.FOLDER_FULL to { before = { if (it == Step.OPEN_TO_WRITE) throw FileNotFoundException("open failed: ENOSPC (No space left on device)") } }
        )
        for ((reason, happens) in problems) {
            old.now += DAY
            old.enter("Before $reason")
            card.happens()
            assertWithMessage("$reason").that(old.backUp()).isEqualTo(Outcome.FAILED)
            assertThat(old.folderProblem()).isEqualTo(reason)
            // One that is late is not worth a warning yet, three days are
            assertThat(old.health().warning).isNull()
            val lastGood = old.health().newest!!.madeAt!!
            old.now += 2 * DAY
            assertThat(old.health().warning).isEqualTo(BackupWarning.NotWorking(BackupPlace.FOLDER, lastGood, reason))

            card.isGone = false
            card.canCreate = true
            card.before = {}
            assertThat(old.backUp()).isEqualTo(Outcome.DONE)
            assertThat(old.folderProblem()).isNull()
            assertThat(old.health().warning).isNull()
        }
    }

    @Test
    fun `the user takes the permission back, and choosing the folder again repairs it`() = runBlocking {
        val old = oldPhone()
        old.backUp()
        val known = old.records.newest(FolderStorage.RECORD_ID)
        // In Android's settings
        ApplicationProvider.getApplicationContext<Application>().contentResolver.releasePersistableUriPermission(
            card.tree,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        )
        old.now += DAY
        old.enter("Shoes")
        assertThat(old.backUp()).isEqualTo(Outcome.FAILED)
        assertThat(old.folderProblem()).isEqualTo(DomainError.FOLDER_NOT_ALLOWED)

        old.folder.choose(card.tree)
        assertThat(old.records.newest(FolderStorage.RECORD_ID)).isEqualTo(known)
        assertThat(old.backUp()).isEqualTo(Outcome.DONE)
        assertThat(backups).hasSize(2)
    }

    @Test
    fun `from a damaged data file backups are still made, and all good ones stay`() = runBlocking {
        val old = oldPhone()
        repeat(5) {
            old.backUp()
            old.now += DAY
            old.enter("Day $it")
        }
        val good = backups
        assertThat(good).hasSize(5)
        old.checkRecord.save(CheckResult(old.now, isFileDamaged = true))
        repeat(7) {
            assertThat(old.backUp()).isEqualTo(Outcome.DONE)
            old.now += DAY
            old.enter("Later $it")
        }
        assertThat(backups).containsAtLeastElementsIn(good)
        assertThat(backups).hasSize(10)
        assertThat(old.health().warning).isEqualTo(BackupWarning.DamagedFile)
    }

    @Test
    fun `a restore can be undone, and then nothing claims that the data is saved`() = runBlocking {
        val old = oldPhone()
        old.backUp()
        old.now += DAY
        old.enter("Shoes")
        assertThat(old.restoreNewest().getOrThrow()).isEqualTo(0)
        assertThat(old.entries()).containsExactly("Lunch", "Rent")
        assertThat(old.pictures()).hasSize(3)
        assertThat(old.health().isChangedSince).isFalse()

        old.now += 1_000
        old.restorer.undo().getOrThrow()
        assertThat(old.entries()).containsExactly("Lunch", "Rent", "Shoes")
        assertThat(old.health().isChangedSince).isTrue()
    }

    @Test
    fun `photos that can't come back say why, and come when it is over`() = runBlocking {
        oldPhone().backUp()
        val new = phone("new")
        new.restoreNewest().getOrThrow()

        card.isGone = true
        assertThat(new.photoReturn.run(isLastTry = false)).isFalse()
        assertThat(new.photoReturn.state.first()).isEqualTo(PhotoReturn.State(toCome = 3, problem = DomainError.FOLDER_GONE))

        card.isGone = false
        new.photoReturn.start()
        assertThat(new.photoReturn.state.first().problem).isNull()
        new.photoReturn.run(isLastTry = false)
        assertThat(new.pictures()).hasSize(3)
    }

    @Test
    fun `a photo that is damaged in the folder is missing, and keeps no other from coming back`() = runBlocking {
        oldPhone().backUp()
        photosThere.first().content!!.run { writeBytes(readBytes().also { it[30_000] = (it[30_000].toInt() xor 1).toByte() }) }
        val new = phone("new")
        new.restoreNewest().getOrThrow()
        assertThat(new.photoReturn.run(isLastTry = false)).isFalse()
        assertThat(new.pictures()).hasSize(2)
        assertThat(new.photoReturn.state.first().toCome).isEqualTo(0)
    }

    private companion object {
        const val DAY = 86_400_000L
        const val START = 1_798_101_015_000L
    }
}
