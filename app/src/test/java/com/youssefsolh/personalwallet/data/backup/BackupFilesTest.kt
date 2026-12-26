package com.youssefsolh.personalwallet.data.backup

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.PhotoFiles
import com.youssefsolh.personalwallet.domain.util.BackupFormat
import com.youssefsolh.personalwallet.testutil.FakeKeyVault
import com.youssefsolh.personalwallet.testutil.backupLockIn
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.math.BigDecimal

class BackupFilesTest {

    private val resolver: ContentResolver = mockk()
    private val context: Context = mockk { every { contentResolver } returns resolver }
    private val file: Uri = mockk { every { scheme } returns "content"; every { authority } returns "files" }
    private val photoFiles: PhotoFiles = mockk()

    @get:Rule
    val folder = TemporaryFolder()

    private val vault = FakeKeyVault()
    private val lock by lazy { backupLockIn(folder.root, vault) }

    /** A limit small enough to reach without filling the memory of the test. */
    private val files by lazy { BackupFiles(context, photoFiles, lock, maxBytes = 5_000) }

    private val backup = backupOf(transactions = 3)

    private fun backupOf(transactions: Int) = BackupData(
        wallets = listOf(Wallet(id = "w", name = "Karteneinzug – قهوة", balance = BigDecimal("10.00"))),
        transactions = List(transactions) {
            Transaction(
                id = "t$it", amount = BigDecimal("2.50"), type = TransactionType.EXPENSE, description = "Кофе",
                categoryId = "c", fromWalletId = "w", toWalletId = null
            )
        },
        categories = emptyList()
    )

    private fun read(stream: InputStream): Result<BackupData> {
        every { resolver.openInputStream(file) } returns stream
        return runBlocking { files.read(file) }
    }

    private fun read(text: String) = read(ByteArrayInputStream(text.toByteArray()))

    private fun Result<*>.error() = (exceptionOrNull() as DomainException).error

    /** Goes on for ever, and counts how much was taken from it. */
    private class Endless(private val beginning: String, private val rest: Char) : InputStream() {
        var taken = 0
        override fun read(): Int = (beginning.getOrNull(taken) ?: rest).code.also { taken++ }
    }

    @Test
    fun `what was written is read again`() {
        val written = ByteArrayOutputStream()
        every { resolver.openOutputStream(file, "wt") } returns written

        assertThat(runBlocking { files.write(file, backup) }.isSuccess).isTrue()

        assertThat(read(ByteArrayInputStream(written.toByteArray())).getOrThrow()).isEqualTo(backup)
    }

    @Test
    fun `a file edited elsewhere is read, with what the editor put in front`() {
        assertThat(read("\uFEFF\r\n  " + BackupFormat.encode(backup)).getOrThrow()).isEqualTo(backup)
    }

    @Test
    fun `a stream that comes in single bytes is read as well`() {
        val slow = object : InputStream() {
            val whole = ByteArrayInputStream(("\uFEFF" + BackupFormat.encode(backup)).toByteArray())
            override fun read() = whole.read()
            override fun read(target: ByteArray, offset: Int, length: Int) = whole.read(target, offset, minOf(length, 1))
        }
        assertThat(read(slow).getOrThrow()).isEqualTo(backup)
    }

    @Test
    fun `an empty file is not a backup`() {
        assertThat(read("").error()).isEqualTo(DomainError.NOT_A_BACKUP_FILE)
        assertThat(read("   ").error()).isEqualTo(DomainError.NOT_A_BACKUP_FILE)
    }

    @Test
    fun `a film is recognised at its beginning, without reading all of it`() {
        val film = Endless("\u0000\u0000\u0000 ftypisom", 'x')
        assertThat(read(film).error()).isEqualTo(DomainError.NOT_A_BACKUP_FILE)
        // One helping of the buffer
        assertThat(film.taken).isAtMost(10_000)
    }

    @Test
    fun `reading stops at the limit, however long the file is`() {
        val endless = Endless("{\"wallets\":[", ' ')
        assertThat(read(endless).error()).isEqualTo(DomainError.BACKUP_TOO_LARGE)
        assertThat(endless.taken).isAtMost(100_000)
    }

    @Test
    fun `a backup that needs more memory than there is ends in a message`() {
        val heavy = object : InputStream() {
            override fun read(): Int = throw OutOfMemoryError("Failed to allocate")
        }
        assertThat(read(heavy).error()).isEqualTo(DomainError.BACKUP_TOO_LARGE)

        every { resolver.openOutputStream(file, "wt") } throws StackOverflowError()
        assertThat(runBlocking { files.write(file, backup) }.error()).isEqualTo(DomainError.BACKUP_TOO_LARGE)
    }

    @Test
    fun `a backup that could not be read again is not written, and the picked file is not touched`() {
        val tooMuch = backupOf(transactions = 50)
        assertThat(BackupFormat.encode(tooMuch).length).isGreaterThan(5_000)

        assertThat(runBlocking { files.write(file, tooMuch) }.error()).isEqualTo(DomainError.BACKUP_TOO_LARGE)
        verify(exactly = 0) { resolver.openOutputStream(any(), any()) }
    }

    @Test
    fun `with a password for backups the file is locked with it`() = runBlocking {
        lock.turnOn("my dog eats blue socks".toCharArray())
        val written = ByteArrayOutputStream()
        every { resolver.openOutputStream(file, "wt") } returns written

        assertThat(files.write(file, backup).isSuccess).isTrue()

        assertThat(String(written.toByteArray())).doesNotContain("wallets")
        assertThat(lock.isLocked(written.toByteArray().inputStream().buffered())).isTrue()
        val opened = lock.open(written.toByteArray().inputStream(), "my dog eats blue socks".toCharArray())
        assertThat(BackupFormat.decode(String(opened.readBytes()))).isEqualTo(backup)
    }

    @Test
    fun `when it can't be locked nothing is written, and the picked file is not touched`() = runBlocking {
        lock.turnOn("my dog eats blue socks".toCharArray())
        vault.keys.clear()

        assertThat(files.write(file, backup).error()).isEqualTo(DomainError.BACKUP_LOCK_NEEDS_PASSWORD)
        verify(exactly = 0) { resolver.openOutputStream(any(), any()) }
    }

    @Test
    fun `a file the system does not open is a failure, too`() {
        every { resolver.openInputStream(file) } returns null
        every { resolver.openOutputStream(file, "wt") } returns null
        assertThat(runBlocking { files.read(file) }.isFailure).isTrue()
        assertThat(runBlocking { files.write(file, backup) }.isFailure).isTrue()
    }

    @Test
    fun `it says of a backup whether it is locked`() = runBlocking<Unit> {
        for (isLocked in listOf(false, true)) {
            if (isLocked) lock.turnOn("a password".toCharArray())
            val content = java.io.ByteArrayOutputStream().also { out -> lock.seal(out).use { BackupFormat.write(backupOf(1), it) } }.toByteArray()
            assertThat(files.isLocked(content)).isEqualTo(isLocked)
            assertThat(files.open(content, "a password".toCharArray()).getOrThrow().isLocked).isEqualTo(isLocked)
        }
    }
}
