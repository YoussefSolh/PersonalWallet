package com.youssefsolh.personalwallet.data.backup.lock

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.repository.BackupLockState
import com.youssefsolh.personalwallet.testutil.FakeKeyVault
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.ProviderException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BackupLockImplTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val vault = FakeKeyVault()
    private val settings by lazy { PreferenceDataStoreFactory.create { File(folder.root, "settings.preferences_pb") } }
    private var now = 1_000_000_000_000L

    private fun newLock(rounds: Int = 3) =
        BackupLockImpl(folder.root, vault, settings, rounds = rounds, pausesMs = listOf(0, 0), now = { now })

    private val lock by lazy { newLock() }
    private val lockFile get() = File(folder.root, "backup_lock")

    private suspend fun seal(text: String = "my records"): ByteArray {
        val out = ByteArrayOutputStream()
        lock.seal(out).use { it.write(text.toByteArray()) }
        return out.toByteArray()
    }

    private suspend fun read(file: ByteArray, password: String?): String =
        lock.open(file.inputStream(), password?.toCharArray()).use { String(it.readBytes()) }

    private suspend fun errorOf(action: suspend () -> Unit): DomainError? = try {
        action()
        null
    } catch (e: DomainException) {
        e.error
    }

    @Test
    fun `until there is a password, backups are written as they are`() = runBlocking {
        assertThat(lock.isOn.first()).isFalse()
        assertThat(lock.state.first()).isEqualTo(BackupLockState.OFF)
        assertThat(lock.askAgainAt.first()).isNull()
        val out = ByteArrayOutputStream()
        assertThat(lock.seal(out)).isSameInstanceAs(out)
        assertThat(out.size()).isEqualTo(0)
        assertThat(lock.confirm("anything".toCharArray())).isFalse()
    }

    @Test
    fun `with a password they are locked, also after a new start, and nobody is asked for it`() = runBlocking {
        lock.turnOn("a password".toCharArray())
        for (current in listOf(lock, newLock())) {
            assertThat(current.isOn.first()).isTrue()
            assertThat(current.state.first()).isEqualTo(BackupLockState.ON)
        }

        val file = seal()
        assertThat(String(file)).doesNotContain("my records")
        assertThat(lock.isLocked(file.inputStream().buffered())).isTrue()
        assertThat(read(file, "a password")).isEqualTo("my records")
        assertThat(errorOf { read(file, "another password") }).isEqualTo(DomainError.WRONG_PASSWORD)
        assertThat(errorOf { read(file, "") }).isEqualTo(DomainError.WRONG_PASSWORD)
        assertThat(errorOf { read(file, null) }).isEqualTo(DomainError.PASSWORD_NEEDED)
    }

    @Test
    fun `the password itself is nowhere on the phone`() = runBlocking {
        lock.turnOn("a password".toCharArray())
        seal()
        lock.confirm("a password".toCharArray())
        val files = folder.root.walk().filter { it.isFile }.toList()
        assertThat(files.map { it.name }).containsAtLeast("backup_lock", "settings.preferences_pb")
        files.forEach { assertThat(String(it.readBytes(), Charsets.ISO_8859_1)).doesNotContain("a password") }
    }

    @Test
    fun `after a change each backup opens with the password of its time, and with no key of another`() = runBlocking {
        lock.turnOn("first password".toCharArray())
        val first = seal("first")
        lock.turnOn("second password".toCharArray())
        val second = seal("second")

        assertThat(read(first, "first password")).isEqualTo("first")
        assertThat(read(second, "second password")).isEqualTo("second")
        assertThat(errorOf { read(first, "second password") }).isEqualTo(DomainError.WRONG_PASSWORD)
        assertThat(errorOf { read(second, "first password") }).isEqualTo(DomainError.WRONG_PASSWORD)
        // Not only the password is another one: who knows the first could open the key and with it all later backups
        val keys = mapOf(first to "first password", second to "second password").map { (file, password) ->
            LockedCopy.Header.read(file.inputStream()).keyFor(password.toCharArray())!!.asList()
        }
        assertThat(keys[0]).isNotEqualTo(keys[1])
    }

    @Test
    fun `each lock has a mark of its own, which stays when the Keystore loses the key`() = runBlocking {
        assertThat(lock.mark()).isNull()
        lock.turnOn("a password".toCharArray())
        val first = lock.mark()!!
        lock.confirm("a password".toCharArray())
        vault.keys.clear()
        assertThat(newLock().mark()).isEqualTo(first)
        lock.confirm("a password".toCharArray())
        assertThat(lock.mark()).isEqualTo(first)

        // The same password again comes with another key
        lock.turnOn("a password".toCharArray())
        assertThat(lock.mark()).isNotEqualTo(first)
        lockFile.writeText("damaged")
        assertThat(lock.mark()).isNotNull()
        lock.turnOff()
        assertThat(lock.mark()).isNull()
    }

    @Test
    fun `turned off, new backups are readable and the locked ones stay locked`() = runBlocking {
        lock.turnOn("a password".toCharArray())
        val file = seal()
        lock.turnOff()
        assertThat(lock.isOn.first()).isFalse()
        assertThat(lock.state.first()).isEqualTo(BackupLockState.OFF)
        assertThat(lock.askAgainAt.first()).isNull()
        assertThat(String(seal())).isEqualTo("my records")
        assertThat(read(file, "a password")).isEqualTo("my records")
        assertThat(lockFile.exists()).isFalse()
        assertThat(vault.keys).isEmpty()
    }

    @Test
    fun `when the Keystore loses the key no backup is written unlocked, and the password brings the key back`() = runBlocking {
        lock.turnOn("a password".toCharArray())
        val before = seal()
        vault.keys.clear()

        val out = ByteArrayOutputStream()
        assertThat(errorOf { lock.seal(out) }).isEqualTo(DomainError.BACKUP_LOCK_NEEDS_PASSWORD)
        assertThat(out.size()).isEqualTo(0)
        assertThat(lock.isOn.first()).isTrue()
        assertThat(lock.state.first()).isEqualTo(BackupLockState.NEEDS_PASSWORD)

        assertThat(lock.confirm("another password".toCharArray())).isFalse()
        assertThat(lock.state.first()).isEqualTo(BackupLockState.NEEDS_PASSWORD)

        assertThat(lock.confirm("a password".toCharArray())).isTrue()
        assertThat(lock.state.first()).isEqualTo(BackupLockState.ON)
        assertThat(read(seal("new"), "a password")).isEqualTo("new")
        assertThat(read(before, "a password")).isEqualTo("my records")
    }

    @Test
    fun `who has forgotten the password as well can choose another`() = runBlocking {
        lock.turnOn("a password".toCharArray())
        vault.keys.clear()
        lock.turnOn("another password".toCharArray())
        assertThat(lock.state.first()).isEqualTo(BackupLockState.ON)
        assertThat(read(seal(), "another password")).isEqualTo("my records")
    }

    @Test
    fun `a Keystore that only needs a moment is waited for`() = runBlocking {
        lock.turnOn("a password".toCharArray())
        var asked = 0
        val slow = BackupLockImpl(
            folder.root,
            object : com.youssefsolh.personalwallet.data.local.KeyVault by vault {
                override fun find(alias: String) = if (++asked < 3) throw ProviderException("Not yet") else vault.find(alias)
            },
            settings, rounds = 3, pausesMs = listOf(0, 0)
        )
        assertThat(slow.state.first()).isEqualTo(BackupLockState.ON)
        assertThat(asked).isEqualTo(3)
    }

    @Test
    fun `whoever watches hears of every change, also when the Keystore works again by itself`() = runBlocking {
        lock.state.test {
            assertThat(awaitItem()).isEqualTo(BackupLockState.OFF)
            lock.turnOn("a password".toCharArray())
            assertThat(awaitItem()).isEqualTo(BackupLockState.ON)

            vault.showsNothing = true
            assertThat(errorOf { seal() }).isEqualTo(DomainError.BACKUP_LOCK_NEEDS_PASSWORD)
            assertThat(awaitItem()).isEqualTo(BackupLockState.NEEDS_PASSWORD)
            vault.showsNothing = false
            seal()
            assertThat(awaitItem()).isEqualTo(BackupLockState.ON)

            vault.error = ProviderException("Keystore operation failed")
            errorOf { seal() }
            assertThat(awaitItem()).isEqualTo(BackupLockState.NEEDS_PASSWORD)
            vault.error = null
            assertThat(lock.confirm("a password".toCharArray())).isTrue()
            assertThat(awaitItem()).isEqualTo(BackupLockState.ON)

            lock.turnOff()
            assertThat(awaitItem()).isEqualTo(BackupLockState.OFF)
        }
        lock.isOn.test {
            assertThat(awaitItem()).isFalse()
            lock.turnOn("a password".toCharArray())
            assertThat(awaitItem()).isTrue()
            lock.turnOff()
            assertThat(awaitItem()).isFalse()
        }
    }

    @Test
    fun `a damaged lock file does not turn the lock off`() = runBlocking {
        lock.turnOn("a password".toCharArray())
        // Its header says that a later version made it
        lockFile.writeBytes(lockFile.readBytes().also { it[1 + 16 + 20] = 9 })
        assertThat(lock.confirm("a password".toCharArray())).isFalse()
        lockFile.writeBytes(ByteArray(10))
        assertThat(lock.isOn.first()).isTrue()
        assertThat(newLock().state.first()).isEqualTo(BackupLockState.NEEDS_PASSWORD)
        assertThat(errorOf { seal() }).isEqualTo(DomainError.BACKUP_LOCK_NEEDS_PASSWORD)
        assertThat(lock.confirm("a password".toCharArray())).isFalse()

        lock.turnOn("a password".toCharArray())
        assertThat(read(seal(), "a password")).isEqualTo("my records")
    }

    @Test
    fun `lost settings do not turn the lock off`() = runBlocking {
        lock.turnOn("a password".toCharArray())
        settings.edit { it.clear() }
        assertThat(lock.isOn.first()).isTrue()
        assertThat(read(seal(), "a password")).isEqualTo("my records")
        // It is not known any more when the password was entered last, so the question is due
        assertThat(lock.askAgainAt.first()).isEqualTo(0)
    }

    @Test
    fun `when a later version makes guessing slower, the next right password brings that to new backups`() = runBlocking {
        lock.turnOn("a password".toCharArray())
        val before = seal()
        val later = newLock(rounds = 7)
        suspend fun sealed() = ByteArrayOutputStream().also { out -> later.seal(out).use { it.write("new".toByteArray()) } }.toByteArray()
        assertThat(LockedCopy.Header.read(sealed().inputStream()).rounds).isEqualTo(3)

        assertThat(later.confirm("a wrong one".toCharArray())).isFalse()
        assertThat(LockedCopy.Header.read(sealed().inputStream()).rounds).isEqualTo(3)
        assertThat(later.confirm("a password".toCharArray())).isTrue()

        assertThat(LockedCopy.Header.read(sealed().inputStream()).rounds).isEqualTo(7)
        assertThat(read(sealed(), "a password")).isEqualTo("new")
        assertThat(read(before, "a password")).isEqualTo("my records")
    }

    @Test
    fun `a password that was sent off is stored, also when the user leaves the screen meanwhile`() = runBlocking {
        launch(start = CoroutineStart.UNDISPATCHED) { lock.turnOn("a password".toCharArray()) }.cancelAndJoin()
        assertThat(lock.isOn.first()).isTrue()
        assertThat(read(seal(), "a password")).isEqualTo("my records")
    }

    @Test
    fun `a password that could not be stored changes nothing`() = runBlocking {
        lock.turnOn("a password".toCharArray())
        vault.error = ProviderException("Keystore operation failed")
        assertThat(runCatching { lock.turnOn("another password".toCharArray()) }.isFailure).isTrue()
        vault.error = null
        assertThat(read(seal(), "a password")).isEqualTo("my records")
    }

    @Test
    fun `a wrong password and a damaged header end in the same error, which says nothing else`() = runBlocking {
        lock.turnOn("a password".toCharArray())
        val file = seal()
        val damaged = file.copyOf().also { it[60] = (it[60] + 1).toByte() }
        val errors = listOf(file to "another password", damaged to "a password").map { (content, password) ->
            runCatching { read(content, password) }.exceptionOrNull() as DomainException
        }
        assertThat(errors.map { it.error }.toSet()).containsExactly(DomainError.WRONG_PASSWORD)
        assertThat(errors.map { it.message }.toSet()).hasSize(1)
        assertThat(errors.mapNotNull { it.cause }).isEmpty()
    }

    @Test
    fun `a file of a newer version is refused before anybody types a password`() = runBlocking {
        lock.turnOn("a password".toCharArray())
        val newer = seal().also { it[20] = 2 }
        assertThat(errorOf { read(newer, null) }).isEqualTo(DomainError.BACKUP_FROM_NEWER_VERSION)
    }

    @Test
    fun `the user is asked after 60 days, and after a right answer half a year later`() = runBlocking {
        val day = 24 * 60 * 60 * 1000L
        lock.turnOn("a password".toCharArray())
        assertThat(lock.askAgainAt.first()).isEqualTo(now + 60 * day)

        now += 60 * day
        assertThat(lock.confirm("a wrong one".toCharArray())).isFalse()
        assertThat(lock.askAgainAt.first()).isEqualTo(now)
        lock.askLater()
        assertThat(lock.askAgainAt.first()).isEqualTo(now + 60 * day)
        assertThat(lock.confirm("a password".toCharArray())).isTrue()
        assertThat(lock.askAgainAt.first()).isEqualTo(now + 180 * day)

        lock.turnOn("another password".toCharArray())
        assertThat(lock.askAgainAt.first()).isEqualTo(now + 60 * day)
    }
}
