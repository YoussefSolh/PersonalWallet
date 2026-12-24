package com.youssefsolh.personalwallet.testutil

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.youssefsolh.personalwallet.data.backup.lock.BackupLockImpl
import java.io.File

/**
 * The lock for backups of one phone, whose files are in [folder]. It is the real one, only quicker, and off until
 * somebody calls turnOn().
 */
fun backupLockIn(folder: File, vault: FakeKeyVault = FakeKeyVault(), onNewPassword: suspend () -> Unit = {}) = BackupLockImpl(
    folder = folder.apply { mkdirs() },
    vault = vault,
    settings = PreferenceDataStoreFactory.create { File(folder, "lock.preferences_pb") },
    rounds = 3,
    pausesMs = emptyList(),
    onNewPassword = onNewPassword
)
