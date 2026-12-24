package com.youssefsolh.personalwallet.data.backup.lock

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import com.youssefsolh.personalwallet.data.local.AndroidKeyVault
import com.youssefsolh.personalwallet.data.local.KeyVault
import com.youssefsolh.personalwallet.data.local.toHex
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.repository.BackupLock
import com.youssefsolh.personalwallet.domain.repository.BackupLockControl
import com.youssefsolh.personalwallet.domain.repository.BackupLockState
import com.youssefsolh.personalwallet.domain.util.resultOf
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BackupLockImpl(
    folder: File,
    vault: KeyVault,
    private val settings: DataStore<Preferences>,
    private val rounds: Int = LockedCopy.ROUNDS,
    private val pausesMs: List<Long> = PAUSES_MS,
    private val now: () -> Long = System::currentTimeMillis,
    private val onNewPassword: suspend () -> Unit = {}
) : BackupLock, BackupLockControl {

    @Inject constructor(@ApplicationContext context: Context, settings: DataStore<Preferences>) :
        this(context.noBackupFilesDir, AndroidKeyVault, settings)

    private val file = BackupLockFile(File(folder, "backup_lock"), vault)
    private val mutex = Mutex()

    /** What the app has found out last, null before it has looked. */
    private val found = MutableStateFlow<BackupLockState?>(null)

    /** Whether there is a lock takes no more than a look at the file. Its key does not matter here. */
    override val isOn: Flow<Boolean> =
        found.map { if (it == null) file.exists else it != BackupLockState.OFF }.distinctUntilChanged().flowOn(Dispatchers.IO)

    override val state: Flow<BackupLockState> = flow {
        mutex.withLock { if (file.exists) resultOf { readPatiently() } else found.value = BackupLockState.OFF }
        emitAll(found.filterNotNull())
    }.flowOn(Dispatchers.IO)

    override val askAgainAt: Flow<Long?> =
        combine(isOn, settings.data) { isOn, stored -> if (isOn) stored[ASK_AT] ?: 0L else null }.distinctUntilChanged()

    /** Of the header that all backups with this password begin with. It needs no Keystore, which may have lost the key. */
    override suspend fun mark(): String? = withContext(Dispatchers.IO) {
        val header = file.readHeader()
        when {
            header != null -> MessageDigest.getInstance("SHA-256").digest(header.bytes).toHex()
            file.exists -> DAMAGED
            else -> null
        }
    }

    override suspend fun seal(out: OutputStream): OutputStream = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (!file.exists) return@withContext out
            val lock = resultOf { readPatiently() }.getOrElse {
                throw DomainException(DomainError.BACKUP_LOCK_NEEDS_PASSWORD, "The key for locking backups can't be read", it)
            }
            LockedCopy.seal(out, lock.header, lock.key)
        }
    }

    /** The Keystore sometimes needs a moment, above all right after the phone was started. */
    private suspend fun readPatiently(): BackupLockFile.Lock {
        for (milliseconds in pausesMs) {
            try {
                return read()
            } catch (e: IOException) {
                break
            } catch (e: Exception) {
                Log.w(TAG, "The key for locking backups can't be read yet", e)
                delay(milliseconds)
            }
        }
        return try {
            read()
        } catch (e: Exception) {
            found.value = BackupLockState.NEEDS_PASSWORD
            throw e
        }
    }

    private fun read(): BackupLockFile.Lock = file.read().also { found.value = BackupLockState.ON }

    override fun isLocked(stream: BufferedInputStream): Boolean = LockedCopy.isLocked(stream)

    override suspend fun open(stream: InputStream, password: CharArray?): InputStream {
        // First, because no password helps when the header can't be read
        val header = withContext(Dispatchers.IO) { LockedCopy.Header.read(stream) }
        if (password == null) throw DomainException(DomainError.PASSWORD_NEEDED, "The backup is locked")
        val key = withContext(Dispatchers.Default) { header.keyFor(password) }
            ?: throw DomainException(DomainError.WRONG_PASSWORD, "The password is wrong, or the backup is damaged")
        return LockedCopy.open(stream, header, key)
    }

    /** Goes on when the user leaves the screen: whoever has set a password relies on it. */
    override suspend fun turnOn(password: CharArray) = withContext(NonCancellable) {
        // A key of its own for every password: who knows an old one can't open what came after it
        val key = ByteArray(PasswordKey.KEY_BYTES).also { SecureRandom().nextBytes(it) }
        val header = withContext(Dispatchers.Default) {
            LockCheck.run()
            LockedCopy.Header.create(password, key, rounds)
        }
        askIn(FIRST_QUESTION_MS)
        // Last. If anything fails before, nothing has changed
        store(BackupLockFile.Lock(header, key))
        onNewPassword()
    }

    override suspend fun turnOff() {
        mutex.withLock { withContext(Dispatchers.IO) { file.delete() } }
        found.value = BackupLockState.OFF
        settings.edit { it.remove(ASK_AT) }
    }

    override suspend fun confirm(password: CharArray): Boolean {
        val header = withContext(Dispatchers.IO) { file.readHeader() } ?: return false
        val key = withContext(Dispatchers.Default) { header.keyFor(password) } ?: return false
        askIn(NEXT_QUESTION_MS)
        val isLost = withContext(Dispatchers.IO) { resultOf { read() }.isFailure }
        // Computers get faster. The password is only here now, so this is the moment to keep up with them
        val isWeak = header.rounds < rounds
        if (isWeak) {
            store(BackupLockFile.Lock(withContext(Dispatchers.Default) { LockedCopy.Header.create(password, key, rounds) }, key))
        } else if (isLost) {
            store(BackupLockFile.Lock(header, key))
        }
        return true
    }

    override suspend fun askLater() = askIn(FIRST_QUESTION_MS)

    private suspend fun store(lock: BackupLockFile.Lock) {
        mutex.withLock { withContext(Dispatchers.IO) { file.write(lock) } }
        found.value = BackupLockState.ON
    }

    private suspend fun askIn(milliseconds: Long) {
        settings.edit { it[ASK_AT] = now() + milliseconds }
    }

    private companion object {
        const val TAG = "BackupLock"
        const val DAMAGED = "damaged"
        val ASK_AT = longPreferencesKey("backup_password_ask_at")
        val PAUSES_MS = listOf(500L, 1_000L, 2_000L)
        const val DAY_MS = 24 * 60 * 60 * 1000L
        const val FIRST_QUESTION_MS = 60 * DAY_MS
        const val NEXT_QUESTION_MS = 180 * DAY_MS
    }
}
