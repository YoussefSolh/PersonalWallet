package com.youssefsolh.personalwallet.data.backup

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.BackupTimeStore
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.BackupLock
import com.youssefsolh.personalwallet.domain.repository.CheckRecord
import com.youssefsolh.personalwallet.domain.repository.CheckResult
import com.youssefsolh.personalwallet.domain.repository.PhotoFile
import com.youssefsolh.personalwallet.domain.repository.PhotoFiles
import com.youssefsolh.personalwallet.domain.util.BackupFormat
import com.youssefsolh.personalwallet.testutil.FakeStorage
import com.youssefsolh.personalwallet.testutil.MemorySettings
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Test
import java.io.FilterOutputStream
import java.io.IOException
import java.io.OutputStream
import java.math.BigDecimal

/** What the app does with the backups in a place, whatever place that is. */
class BackupKeeperTest {

    private val day = 86_400_000L
    private var now = 1_000 * day

    private val records = BackupRecords(MemorySettings())
    private var isReleased = false
    private val times: BackupTimeStore = mockk { coEvery { releaseAutoBackup() } answers { isReleased = true } }
    private val check = MutableStateFlow<CheckResult?>(null)
    private val checkRecord: CheckRecord = mockk { every { result } returns check }

    /** Turns every bit around while it is on. */
    private val isLocked = MutableStateFlow(false)
    private var password = "first"
    private val lock: BackupLock = mockk {
        coEvery { mark() } answers { password.takeIf { isLocked.value } }
        coEvery { seal(any()) } answers { if (isLocked.value) Upside(firstArg()) else firstArg() }
    }

    private class Upside(out: OutputStream) : FilterOutputStream(out) {
        override fun write(byte: Int) = out.write(byte.inv())
        override fun write(piece: ByteArray, offset: Int, length: Int) = out.write(ByteArray(length) { piece[offset + it].toInt().inv().toByte() })
    }

    /** The photo files on this phone, by name. */
    private val photosHere = mutableMapOf<String, ByteArray>()
    private val photoFiles: PhotoFiles = mockk {
        coEvery { list(any()) } answers {
            firstArg<List<Attachment>>().map { it.fileName }.filter { it in photosHere }.map { PhotoFile(it, photosHere.getValue(it).size.toLong()) }
        }
        every { open(any()) } answers {
            val name = firstArg<PhotoFile>().name
            if (name == "unreadable") throw IOException("damaged") else photosHere.getValue(name).inputStream()
        }
    }

    private val storage = FakeStorage()
    private val keeper = BackupKeeper(records, times, checkRecord, lock, photoFiles).also { it.now = { now } }

    private var entries = 1
    private var photos = emptyList<String>()

    /** What is on the phone at the moment. */
    private fun data() = BackupData(
        wallets = listOf(Wallet(id = "w", name = "Cash", balance = BigDecimal.TEN, createdAt = 1, updatedAt = 1)),
        transactions = List(entries) {
            Transaction(
                id = "t$it", amount = BigDecimal.ONE, type = TransactionType.EXPENSE, description = "", categoryId = "food",
                fromWalletId = "w", toWalletId = null, timestamp = 1, createdAt = 1, updatedAt = 1
            )
        },
        categories = emptyList(),
        attachments = photos.map { Attachment(it, "t0", it, "key", "sum", size = 1, createdAt = 1) },
        timestamp = now
    )

    private fun save(): Result<BackupKeeper.Saved> = runBlocking { keeper.save(storage, data()) }

    /** The next day, after something was entered. */
    private fun saveNext(): Result<BackupKeeper.Saved> {
        now += day
        entries++
        return save()
    }

    private fun copyPhotos(): Result<Unit> = runBlocking { keeper.copyPhotos(storage, data()) }

    private val known get() = runBlocking { records.times("somewhere").first() }
    private fun Result<*>.error() = (exceptionOrNull() as DomainException).error

    // One backup

    @Test
    fun `a backup holds the data, and its time is remembered`() {
        val saved = save().getOrThrow()
        assertThat(saved.isNew).isTrue()
        val backup = BackupFormat.decode(String(storage.newest))
        assertThat(backup.transactions).isEqualTo(data().transactions)
        assertThat(known.madeAt).isEqualTo(now)
        assertThat(isReleased).isTrue()
    }

    @Test
    fun `when nothing has changed there is no second one, and the old ones are not pushed out`() {
        save()
        val before = storage.names
        now += day
        assertThat(save().getOrThrow().isNew).isFalse()
        assertThat(storage.names).isEqualTo(before)
        assertThat(known).isEqualTo(BackupRecords.Times(madeAt = now - day, checkedAt = now))

        now += day
        entries++
        assertThat(save().getOrThrow().isNew).isTrue()
        assertThat(storage.names).hasSize(2)
    }

    @Test
    fun `when the newest was deleted there is a new one, although nothing has changed`() {
        save()
        storage.backups.clear()
        now += day
        assertThat(save().getOrThrow().isNew).isTrue()
        assertThat(known.madeAt).isEqualTo(now)
    }

    @Test
    fun `switching the lock on or off makes a new one, and so does another password`() {
        save()
        isLocked.value = true
        now += day
        assertThat(save().getOrThrow().isNew).isTrue()
        assertThat(BackupFormat.decode(String(ByteArray(storage.newest.size) { storage.newest[it].toInt().inv().toByte() })).wallets).hasSize(1)
        now += day
        assertThat(save().getOrThrow().isNew).isFalse()

        password = "second"
        assertThat(save().getOrThrow().isNew).isTrue()
        isLocked.value = false
        assertThat(save().getOrThrow().isNew).isTrue()
    }

    @Test
    fun `it is known whether the newest opens like those to come`() = runBlocking {
        suspend fun isUpToDate() = keeper.opensLikeNewOnes("somewhere")
        assertThat(isUpToDate()).isTrue()
        save()
        assertThat(isUpToDate()).isTrue()
        isLocked.value = true
        assertThat(isUpToDate()).isFalse()
        save()
        assertThat(isUpToDate()).isTrue()
        password = "second"
        assertThat(isUpToDate()).isFalse()
        isLocked.value = false
        assertThat(isUpToDate()).isFalse()
    }

    @Test
    fun `a failure changes nothing that is remembered`() {
        save()
        val before = known
        storage.before = { if (it == "add") throw DomainException(DomainError.FOLDER_FULL) }
        assertThat(saveNext().error()).isEqualTo(DomainError.FOLDER_FULL)
        assertThat(known).isEqualTo(before)
        assertThat(storage.names).hasSize(1)
    }

    @Test
    fun `what can't be locked is not saved`() {
        coEvery { lock.seal(any()) } throws DomainException(DomainError.BACKUP_LOCK_NEEDS_PASSWORD)
        assertThat(save().error()).isEqualTo(DomainError.BACKUP_LOCK_NEEDS_PASSWORD)
        assertThat(storage.calls).doesNotContain("add")
    }

    @Test
    fun `two runs at once make one backup`() = runBlocking {
        val go = CompletableDeferred<Unit>()
        storage.before = { if (it == "add") go.await() }
        val first = async { keeper.save(storage, data()) }
        val second = async { keeper.save(storage, data()) }
        repeat(100) { yield() }
        go.complete(Unit)

        assertThat(listOf(first.await().getOrThrow().isNew, second.await().getOrThrow().isNew)).containsExactly(true, false)
        assertThat(storage.names).hasSize(1)
    }

    // Which ones are kept

    @Test
    fun `the newest five of this phone are kept, and nobody else's are touched`() {
        storage.put("theirs", time = 1, isOwn = false)
        repeat(8) { saveNext().getOrThrow() }
        assertThat(storage.names).hasSize(6)
        assertThat(storage.names).contains("theirs")
        assertThat(storage.backups.keys.filter { it.isOwn }.minOf { it.time }).isEqualTo(now - 4 * day)
    }

    @Test
    fun `a backup counts although the old ones could not be cleared away, and the next run makes up for it`() {
        repeat(5) { saveNext() }
        storage.before = { if (it.startsWith("delete")) throw DomainException(DomainError.NO_INTERNET) }
        assertThat(saveNext().getOrThrow().isNew).isTrue()
        assertThat(known.madeAt).isEqualTo(now)
        assertThat(storage.names).hasSize(6)

        storage.before = {}
        saveNext()
        assertThat(storage.names).hasSize(5)
    }

    @Test
    fun `with the clock set back new backups are kept, and pushed out are those from the future`() {
        repeat(5) { saveNext() }
        val fromTheFuture = storage.names
        now -= 400 * day
        saveNext()
        assertThat(storage.names).contains("b$now")
        assertThat(storage.names).hasSize(5)
        assertThat(storage.names).doesNotContain(fromTheFuture.first())
        repeat(4) { saveNext() }
        assertThat(storage.names intersect fromTheFuture.toSet()).isEmpty()
    }

    @Test
    fun `one from the future is neither good enough nor taken for the newest`() {
        now += 400 * day
        saveNext()
        now -= 400 * day
        assertThat(save().getOrThrow().isNew).isTrue()
        assertThat(known.madeAt).isEqualTo(now)
        runBlocking { keeper.look(storage) }
        assertThat(known.madeAt).isEqualTo(now)
    }

    @Test
    fun `from a damaged data file new backups are made, but they push out none of the good ones`() {
        repeat(5) { saveNext() }
        val good = storage.names
        check.value = CheckResult(now, isFileDamaged = true)
        repeat(7) { saveNext().getOrThrow() }
        assertThat(storage.names).containsAtLeastElementsIn(good)
        assertThat(storage.names).hasSize(10)

        // The user has restored one of the good ones, and the file is sound again
        check.value = CheckResult(now)
        saveNext()
        assertThat(storage.names).containsAtLeastElementsIn(good.drop(1))
        repeat(4) { saveNext() }
        assertThat(storage.names).hasSize(5)
    }

    // A place that does not keep what it is given

    @Test
    fun `a backup that turns out to be only a part does not count, and the user hears of it`() {
        saveNext()
        storage.losesNewBackups = true
        // At first it looks like a good one
        val good = now
        assertThat(saveNext().getOrThrow().isNew).isTrue()
        assertThat(known.madeAt).isEqualTo(now)

        // The next look shows that it is none. From then on a new one only counts when it was seen as a whole
        assertThat(saveNext().error()).isEqualTo(DomainError.BACKUP_NOT_KEPT)
        assertThat(known.madeAt).isEqualTo(good)
        assertThat(saveNext().error()).isEqualTo(DomainError.BACKUP_NOT_KEPT)
        assertThat(known.madeAt).isEqualTo(good)
        assertThat(storage.names).contains("b$good")

        storage.losesNewBackups = false
        saveNext()
        assertThat(saveNext().getOrThrow().isNew).isTrue()
        assertThat(known.madeAt).isEqualTo(now)
        // And what is left of the others is cleared away
        assertThat(storage.backups.keys.all { it.isWhole }).isTrue()
    }

    @Test
    fun `a cloud that is still sending the newest backup is given half a day before it is mistrusted`() {
        saveNext()
        storage.losesNewBackups = true
        assertThat(saveNext().getOrThrow().isNew).isTrue()

        // Right afterwards, by hand or by itself: the app of the cloud calls the file empty
        assertThat(save().getOrThrow().isNew).isFalse()
        now += day / 4
        assertThat(save().getOrThrow().isNew).isFalse()
        assertThat(runBlocking { keeper.look(storage) }.getOrThrow().first().isWhole).isTrue()
        assertThat(known.madeAt).isEqualTo(now - day / 4)
        assertThat(storage.names).hasSize(2)

        now += day / 2
        assertThat(save().error()).isEqualTo(DomainError.BACKUP_NOT_KEPT)
    }

    @Test
    fun `a look puts right what is remembered`() = runBlocking {
        saveNext()
        saveNext()
        storage.backups.keys.removeAll { it.time == now }
        keeper.look(storage).getOrThrow()
        assertThat(known.madeAt).isEqualTo(now - day)
        storage.backups.clear()
        storage.put("theirs", time = now, isOwn = false)
        assertThat(keeper.look(storage).getOrThrow().map { it.name }).containsExactly("theirs")
        assertThat(known.madeAt).isNull()
    }

    // Photos

    private fun takePhoto(name: String, size: Int = 3) {
        photosHere[name] = ByteArray(size)
        photos = photos + name
    }

    @Test
    fun `each photo is copied once`() {
        takePhoto("lunch")
        takePhoto("rent")
        save()
        assertThat(known.photosToCome).isEqualTo(2)
        copyPhotos().getOrThrow()
        assertThat(storage.photos.keys).containsExactly("lunch", "rent")
        assertThat(known.photosToCome).isEqualTo(0)

        takePhoto("shoes")
        saveNext()
        assertThat(known.photosToCome).isEqualTo(1)
        copyPhotos()
        assertThat(storage.calls.filter { it.startsWith("add photo") }).containsExactly("add photo lunch", "add photo rent", "add photo shoes")
    }

    @Test
    fun `when it is interrupted it goes on with those that are missing`() {
        repeat(5) { takePhoto("p$it") }
        save()
        storage.before = { if (it == "add photo p3") throw DomainException(DomainError.NO_INTERNET) }
        assertThat(copyPhotos().error()).isEqualTo(DomainError.NO_INTERNET)
        assertThat(known.photosToCome).isEqualTo(2)

        storage.calls.clear()
        storage.before = {}
        copyPhotos().getOrThrow()
        assertThat(storage.calls.filter { it.startsWith("add photo") }).containsExactly("add photo p3", "add photo p4").inOrder()
        assertThat(known.photosToCome).isEqualTo(0)
    }

    @Test
    fun `it ends before the next photo when it is told to, and the next run does the rest`() {
        repeat(5) { takePhoto("p$it") }
        save()
        var left = 2
        runBlocking { keeper.copyPhotos(storage, data(), goOn = { left-- > 0 }) }.getOrThrow()
        assertThat(storage.photos.keys).containsExactly("p0", "p1")
        assertThat(known.photosToCome).isEqualTo(3)

        copyPhotos().getOrThrow()
        assertThat(storage.photos).hasSize(5)
        assertThat(known.photosToCome).isEqualTo(0)
    }

    @Test
    fun `photos that a cloud is still sending are not copied twice`() {
        takePhoto("lunch")
        save()
        copyPhotos()
        storage.photos["lunch"] = ByteArray(0)
        copyPhotos()
        assertThat(storage.calls.filter { it.startsWith("add photo") }).hasSize(1)
        // The next day it should have arrived
        now += day
        copyPhotos()
        assertThat(storage.calls.filter { it.startsWith("add photo") }).hasSize(2)
    }

    @Test
    fun `a photo that was cut off is copied again, and one that can't be read does not stop the others`() {
        takePhoto("lunch", size = 3)
        takePhoto("unreadable")
        takePhoto("rent")
        storage.photos["lunch"] = ByteArray(1)
        save()
        copyPhotos().getOrThrow()
        assertThat(storage.photos.getValue("lunch")).hasLength(3)
        assertThat(storage.photos.keys).containsExactly("lunch", "rent")
        assertThat(known.photosToCome).isEqualTo(0)
    }

    @Test
    fun `a photo stays as long as a backup that needs it, and goes with the last of them`() {
        takePhoto("lunch")
        takePhoto("shoes")
        saveNext()
        copyPhotos()
        // The user deletes the photo of the shoes
        photos = listOf("lunch")
        repeat(4) {
            saveNext()
            copyPhotos()
            assertThat(storage.photos.keys).containsExactly("lunch", "shoes")
        }
        saveNext()
        copyPhotos()
        assertThat(storage.photos.keys).containsExactly("lunch")
    }

    @Test
    fun `a run that only goes on with photos takes none from the newest backup, which may need one that was deleted since`() {
        takePhoto("lunch")
        takePhoto("rent")
        storage.before = { if (it == "add photo rent") throw DomainException(DomainError.NO_INTERNET) }
        saveNext()
        copyPhotos()
        storage.before = {}

        // The next day the user deletes the photo of the lunch, and only what is left to do is done
        photos = listOf("rent")
        entries++
        copyPhotos().getOrThrow()
        assertThat(storage.photos.keys).containsExactly("lunch", "rent")

        // Four more backups, and the one that needs the photo is still among the five
        repeat(4) {
            saveNext()
            copyPhotos()
        }
        assertThat(storage.photos.keys).containsExactly("lunch", "rent")
        saveNext()
        copyPhotos()
        assertThat(storage.photos.keys).containsExactly("rent")
    }

    @Test
    fun `photos of another phone stay as long as its backups`() {
        storage.put("theirs", time = now, isOwn = false)
        storage.photos["their lunch"] = ByteArray(5)
        repeat(7) {
            saveNext()
            copyPhotos()
        }
        assertThat(storage.photos.keys).containsExactly("their lunch")
    }

    @Test
    fun `a photo that is not on this phone, but there, is still needed`() {
        // After a restore that has not brought it back yet
        photos = listOf("lunch")
        storage.photos["lunch"] = ByteArray(5)
        repeat(7) {
            saveNext()
            copyPhotos()
        }
        assertThat(storage.photos.keys).containsExactly("lunch")
    }

    private fun com.google.common.truth.PrimitiveByteArraySubject.hasLength(length: Int) = isEqualTo(ByteArray(length))
}
