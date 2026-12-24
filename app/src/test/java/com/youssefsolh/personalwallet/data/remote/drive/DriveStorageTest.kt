package com.youssefsolh.personalwallet.data.remote.drive

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.backup.BackupKeeper
import com.youssefsolh.personalwallet.data.backup.BackupRecords
import com.youssefsolh.personalwallet.data.backup.StoredBackup
import com.youssefsolh.personalwallet.data.backup.StoredPhoto
import com.youssefsolh.personalwallet.data.local.BackupTimeStore
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.BackupLock
import com.youssefsolh.personalwallet.domain.repository.CheckRecord
import com.youssefsolh.personalwallet.domain.repository.DriveBackupInfo
import com.youssefsolh.personalwallet.domain.repository.PhotoFile
import com.youssefsolh.personalwallet.domain.repository.PhotoFiles
import com.youssefsolh.personalwallet.domain.util.BackupFormat
import com.youssefsolh.personalwallet.domain.util.BackupNames
import com.youssefsolh.personalwallet.testutil.MemorySettings
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal

/** Backups in a connected Google Drive. */
class DriveStorageTest {

    private val files: DriveFiles = mockk()
    private val google: GoogleAuthorization = mockk()
    private val account = MutableStateFlow<String?>(EMAIL)
    private val userPreferences: UserPreferences = mockk { every { driveAccount } returns account }
    private val owner: DataOwner = mockk()
    private val storage = DriveStorage(files, DriveConnection(google, files, owner, userPreferences), owner)

    private val records = BackupRecords(MemorySettings())
    private val times: BackupTimeStore = mockk(relaxUnitFun = true)
    private val lock: BackupLock = mockk {
        coEvery { mark() } returns null
        coEvery { seal(any()) } answers { firstArg() }
    }
    private val check: CheckRecord = mockk { every { result } returns flowOf(null) }
    private val photoFiles: PhotoFiles = mockk {
        coEvery { list(any()) } answers { firstArg<List<Attachment>>().map { PhotoFile(it.fileName, 4) } }
        every { open(any()) } answers { "four".byteInputStream() }
    }
    private val keeper = BackupKeeper(records, times, check, lock, photoFiles)

    private val backup = BackupData(
        wallets = listOf(Wallet(id = "w", name = "Cash", balance = BigDecimal.TEN)),
        transactions = emptyList(),
        categories = emptyList(),
        timestamp = 1_767_225_600_000
    )

    private suspend fun madeAt() = records.times(USER).first().madeAt
    private fun Result<*>.error() = (exceptionOrNull() as DomainException).error

    @Before
    fun setup() {
        coEvery { owner.id() } returns USER
        coEvery { owner.installationId() } returns DEVICE
        coEvery { google.authorize(EMAIL) } returns GoogleAuthorization.Answer.Granted(TOKEN)
        coEvery { files.list(TOKEN) } returns emptyList()
        coEvery { files.photoFolders(TOKEN) } returns emptyList()
        coEvery { files.delete(TOKEN, any()) } returns Unit
    }

    @Test
    fun `a backup goes into the connected Drive, and its time is remembered`() = runTest {
        val name = slot<String>()
        val content = slot<ByteArray>()
        coEvery { files.upload(TOKEN, capture(name), capture(content)) } returns "file123"

        val saved = keeper.save(storage, backup).getOrThrow()

        assertThat(saved.backup.key).isEqualTo("file123")
        assertThat(name.captured).startsWith("wallet_backup_1767225600000_")
        assertThat(BackupNames.mayBeFrom(name.captured, DEVICE)).isTrue()
        assertThat(BackupNames.mayBeFrom(name.captured, "guest_2")).isFalse()
        assertThat(BackupFormat.decode(content.captured.toString(Charsets.UTF_8))).isEqualTo(backup)
        assertThat(madeAt()).isEqualTo(backup.timestamp)
        coVerify { times.releaseAutoBackup() }
    }

    @Test
    fun `the time of a backup is when its data was read, and not when it arrived`() = runTest {
        val slow = DriveBackupInfo("b", BackupNames.create(backup.timestamp, DEVICE), timestamp = backup.timestamp + 90_000, size = 1)
        val unknown = DriveBackupInfo("c", "wallet_backup.json", timestamp = 7, size = 1)
        coEvery { files.list(TOKEN) } returns listOf(slow, unknown)
        keeper.look(storage).getOrThrow()
        assertThat(madeAt()).isEqualTo(backup.timestamp)
        assertThat(storage.backups().map { it.time }).containsExactly(backup.timestamp, 7L).inOrder()
    }

    @Test
    fun `only the newest are kept, among them those from before names were marked`() = runTest {
        coEvery { files.upload(TOKEN, any(), any()) } returns "new"
        coEvery { files.list(TOKEN) } returns
            (1..7).map { DriveBackupInfo(id = "b$it", name = "wallet_backup_$it", timestamp = it.toLong(), size = 1) }

        keeper.save(storage, backup).getOrThrow()

        coVerify(exactly = 1) { files.delete(TOKEN, "b1") }
        coVerify(exactly = 1) { files.delete(TOKEN, "b2") }
        coVerify(exactly = 2) { files.delete(TOKEN, any()) }
    }

    @Test
    fun `backups of another phone are not cleared away`() = runTest {
        coEvery { files.upload(TOKEN, any(), any()) } returns "new"
        val mine = (11..16).map { DriveBackupInfo("m$it", BackupNames.create(it.toLong(), DEVICE), timestamp = it.toLong(), size = 1) }
        val theirs = (1..6).map { DriveBackupInfo("t$it", BackupNames.create(it.toLong(), "guest_2"), timestamp = it.toLong(), size = 1) }
        coEvery { files.list(TOKEN) } returns mine + theirs

        keeper.save(storage, backup).getOrThrow()

        coVerify(exactly = 1) { files.delete(TOKEN, any()) }
        coVerify(exactly = 1) { files.delete(TOKEN, "m11") }
    }

    @Test
    fun `a new backup counts although the old ones could not be cleared away`() = runTest {
        coEvery { files.upload(TOKEN, any(), any()) } returns "new"
        coEvery { files.list(TOKEN) } throws DomainException(DomainError.NO_INTERNET)

        assertThat(keeper.save(storage, backup).getOrThrow().backup.key).isEqualTo("new")
        assertThat(madeAt()).isEqualTo(backup.timestamp)
    }

    @Test
    fun `without a connected Drive nothing is sent, and the reason is told`() = runTest {
        account.value = null
        val old = StoredBackup("file123", "wallet_backup_1", time = 1, size = 1, isOwn = true)
        val results = listOf(
            keeper.save(storage, backup),
            keeper.list(storage),
            keeper.copyPhotos(storage, backup),
            runCatching { storage.read(old) },
            runCatching { storage.deleteEverything() }
        )
        results.forEach { assertThat(it.error()).isEqualTo(DomainError.DRIVE_NOT_CONNECTED) }
        assertThat(madeAt()).isNull()
        coVerify(exactly = 0) { google.authorize(any()) }
    }

    @Test
    fun `a backup that was too large for the app is not sent`() = runTest {
        coEvery { files.upload(TOKEN, any(), any()) } throws DomainException(DomainError.BACKUP_TOO_LARGE)
        assertThat(keeper.save(storage, backup).error()).isEqualTo(DomainError.BACKUP_TOO_LARGE)
        assertThat(madeAt()).isNull()
    }

    @Test
    fun `a look also tells when this phone made its last backup`() = runTest {
        val mine = DriveBackupInfo(id = "m", name = BackupNames.create(5L, DEVICE), timestamp = 5L, size = 10L)
        val theirs = DriveBackupInfo(id = "t", name = BackupNames.create(9L, "guest_2"), timestamp = 9L, size = 10L)
        coEvery { files.list(TOKEN) } returns listOf(mine, theirs)

        assertThat(keeper.look(storage).getOrThrow().map { it.key to it.isOwn }).containsExactly("t" to false, "m" to true).inOrder()
        assertThat(madeAt()).isEqualTo(5L)

        coEvery { files.list(TOKEN) } returns listOf(theirs)
        keeper.look(storage).getOrThrow()
        assertThat(madeAt()).isNull()
    }

    @Test
    fun `photos go into a folder that is made for the first one`() = runTest {
        coEvery { files.addPhotoFolder(TOKEN) } returns "folder"
        coEvery { files.upload(TOKEN, any(), any(), "folder") } returns "id"
        val withPhotos = backup.copy(attachments = listOf("a", "b").map { Attachment(it, "t", it, "key", "sum", 1) })

        keeper.copyPhotos(storage, withPhotos).getOrThrow()
        coVerify(exactly = 1) { files.addPhotoFolder(TOKEN) }
        coVerify(exactly = 2) { files.upload(TOKEN, any(), any(), "folder") }

        coEvery { files.photoFolders(TOKEN) } returns listOf("folder")
        coEvery { files.listPhotos(TOKEN, listOf("folder")) } returns listOf(StoredPhoto("1", "a", 4), StoredPhoto("2", "b", 4))
        keeper.copyPhotos(storage, withPhotos).getOrThrow()
        coVerify(exactly = 1) { files.addPhotoFolder(TOKEN) }
        coVerify(exactly = 2) { files.upload(TOKEN, any(), any(), "folder") }
    }

    private companion object {
        const val USER = "guest_1"
        const val DEVICE = "guest_device"
        const val EMAIL = "alex@example.com"
        const val TOKEN = "token"
    }
}
