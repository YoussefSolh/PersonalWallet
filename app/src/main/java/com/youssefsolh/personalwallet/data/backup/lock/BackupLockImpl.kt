package com.youssefsolh.personalwallet.data.backup.lock

import com.youssefsolh.personalwallet.domain.repository.BackupLock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import java.io.BufferedInputStream
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton

/** Locks nothing yet. */
@Singleton
class BackupLockImpl @Inject constructor() : BackupLock {
    override val isOn: Flow<Boolean> = flowOf(false)

    override suspend fun seal(out: OutputStream): OutputStream = out

    override fun isLocked(stream: BufferedInputStream): Boolean = false

    override suspend fun open(stream: InputStream, password: CharArray?): InputStream = stream
}
