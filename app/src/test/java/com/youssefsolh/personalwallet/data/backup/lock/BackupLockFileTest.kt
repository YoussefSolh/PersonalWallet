package com.youssefsolh.personalwallet.data.backup.lock

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.data.backup.lock.BackupLockFile.Lock
import com.youssefsolh.personalwallet.testutil.FakeKeyVault
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.ProviderException

class BackupLockFileTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val vault = FakeKeyVault()
    private val file by lazy { File(folder.root, "backup_lock") }
    private val lockFile by lazy { BackupLockFile(file, vault) }

    private val lock = lockFor("a password", 1)
    private val other = lockFor("another password", 2)

    private fun lockFor(password: String, seed: Int): Lock {
        val key = ByteArray(32) { (it * seed).toByte() }
        return Lock(LockedCopy.Header.create(password.toCharArray(), key, rounds = 3), key)
    }

    private fun assertHolds(expected: Lock) {
        val read = BackupLockFile(file, vault).read()
        assertThat(read.header).isEqualTo(expected.header)
        assertThat(read.key).isEqualTo(expected.key)
    }

    @Test
    fun `the lock is read back, and its key is not in the file for all to see`() {
        assertThat(lockFile.exists).isFalse()
        lockFile.write(lock)
        assertThat(lockFile.exists).isTrue()
        assertHolds(lock)
        assertThat(String(file.readBytes(), Charsets.ISO_8859_1)).doesNotContain(String(lock.key, Charsets.ISO_8859_1))
        assertThat(folder.root.list()).asList().containsExactly("backup_lock")
    }

    @Test
    fun `another lock takes its place, and leaves no useless key in the Keystore`() {
        lockFile.write(lock)
        lockFile.write(other)
        assertHolds(other)
        assertThat(vault.keys).hasSize(1)
    }

    @Test
    fun `when writing fails the lock that was there stays`() {
        lockFile.write(lock)

        vault.error = ProviderException("Keystore operation failed")
        assertThrows(ProviderException::class.java) { lockFile.write(other) }
        vault.error = null
        assertHolds(lock)

        // It makes a key, but does not show it afterwards
        vault.showsNothing = true
        assertThrows(Exception::class.java) { lockFile.write(other) }
        vault.showsNothing = false
        assertHolds(lock)
        assertThat(vault.keys).hasSize(1)
        assertThat(folder.root.list()).asList().containsExactly("backup_lock")
    }

    @Test
    fun `without its key in the Keystore the header is still there`() {
        lockFile.write(lock)
        vault.keys.clear()
        assertThrows(Exception::class.java) { lockFile.read() }
        assertThat(lockFile.exists).isTrue()
        assertThat(lockFile.readHeader()).isEqualTo(lock.header)

        lockFile.write(lock)
        assertHolds(lock)
    }

    @Test
    fun `a damaged file is still a lock, but one without a key`() {
        lockFile.write(lock)
        val good = file.readBytes()
        val damaged = listOf(ByteArray(0), ByteArray(3), good.copyOf(100), good + 1, byteArrayOf(9) + good.drop(1))
        for (content in damaged) {
            file.writeBytes(content)
            assertThat(lockFile.exists).isTrue()
            assertThat(lockFile.readHeader()).isNull()
            assertThrows(Exception::class.java) { lockFile.read() }
        }
        // Another lock can always be made
        lockFile.write(other)
        assertHolds(other)
    }

    @Test
    fun `any single byte that changes in the file is noticed`() {
        lockFile.write(lock)
        val good = file.readBytes()
        for (position in good.indices) {
            file.writeBytes(good.copyOf().also { it[position] = (it[position] + 1).toByte() })
            assertWithMessage("byte $position").that(runCatching { lockFile.read() }.isFailure).isTrue()
        }
        file.writeBytes(good)
        assertHolds(lock)
    }

    @Test
    fun `nothing is left after deleting`() {
        lockFile.write(lock)
        lockFile.delete()
        assertThat(lockFile.exists).isFalse()
        assertThat(lockFile.readHeader()).isNull()
        assertThat(vault.keys).isEmpty()
        assertThat(folder.root.list()).isEmpty()
        lockFile.delete()

        lockFile.write(lock)
        vault.error = ProviderException("Keystore operation failed")
        lockFile.delete()
        assertThat(lockFile.exists).isFalse()
    }
}
