package com.youssefsolh.personalwallet.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The owner of all data in the app.
 *
 * There are no accounts, so there is one owner for as long as the app is installed. Records still
 * name theirs, because earlier versions kept the data of several accounts apart, and because data
 * that a restore replaced is set aside under an owner of its own.
 */
@Singleton
class DataOwner(
    settings: DataStore<Preferences>,
    folder: File,
    private val formerAccounts: FormerAccounts
) {
    @Inject constructor(
        settings: DataStore<Preferences>,
        @ApplicationContext context: Context,
        formerAccounts: FormerAccounts
    ) : this(settings, context.noBackupFilesDir, formerAccounts)

    // The names are from the time when people without an account were guests
    private val installation = KeptId(settings, "guest_user_id", File(folder, "guest_id"))
    private val owner = KeptId(settings, "data_owner", File(folder, "data_owner"))

    private val mutex = Mutex()

    @Volatile
    private var found: String? = null

    /** Found once, at the first start, and the same from then on. */
    suspend fun id(): String = found ?: mutex.withLock {
        found ?: (owner.read() ?: findOwner()).also { found = it }
    }

    /** A random id of this installation. It tells the backups of several phones apart in one Google Drive. */
    suspend fun installationId(): String = mutex.withLock { readInstallationId() }

    /**
     * For after all data was deleted: whoever uses the app next begins with new ids. They are
     * found at once. Left for later, that could be in the middle of someone else's transaction,
     * and the two would wait for each other.
     */
    suspend fun startOver() {
        mutex.withLock {
            owner.forget()
            installation.forget()
            found = findOwner()
        }
    }

    private suspend fun findOwner(): String {
        formerAccounts.settle(ownerKey = owner.key, installationId = readInstallationId())
        return checkNotNull(owner.read()) { "No owner was stored" }
    }

    private suspend fun readInstallationId(): String =
        installation.read() ?: "guest_${UUID.randomUUID()}".also { installation.write(it) }
}
