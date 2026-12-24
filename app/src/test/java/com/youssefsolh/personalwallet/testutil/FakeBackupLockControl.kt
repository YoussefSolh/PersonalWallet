package com.youssefsolh.personalwallet.testutil

import com.youssefsolh.personalwallet.domain.repository.BackupLockControl
import com.youssefsolh.personalwallet.domain.repository.BackupLockState
import kotlinx.coroutines.flow.MutableStateFlow

/** Knows the password, which the real one does not. */
class FakeBackupLockControl : BackupLockControl {
    override val state = MutableStateFlow(BackupLockState.OFF)
    override val askAgainAt = MutableStateFlow<Long?>(null)

    var password: String? = null

    /** Every call fails with it. */
    var problem: Exception? = null

    fun loseKey() {
        state.value = BackupLockState.NEEDS_PASSWORD
    }

    override suspend fun turnOn(password: CharArray) {
        problem?.let { throw it }
        this.password = String(password)
        state.value = BackupLockState.ON
        askAgainAt.value = FIRST
    }

    override suspend fun turnOff() {
        problem?.let { throw it }
        password = null
        state.value = BackupLockState.OFF
        askAgainAt.value = null
    }

    override suspend fun confirm(password: CharArray): Boolean {
        problem?.let { throw it }
        if (this.password != String(password)) return false
        state.value = BackupLockState.ON
        askAgainAt.value = AFTER_ANSWER
        return true
    }

    override suspend fun askLater() {
        askAgainAt.value = LATER
    }

    companion object {
        const val FIRST = 60L
        const val AFTER_ANSWER = 180L
        const val LATER = 61L
    }
}
