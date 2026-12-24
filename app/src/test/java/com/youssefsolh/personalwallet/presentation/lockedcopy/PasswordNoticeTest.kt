package com.youssefsolh.personalwallet.presentation.lockedcopy

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.presentation.home.HomeNotice
import com.youssefsolh.personalwallet.testutil.FakeBackupLockControl
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PasswordNoticeTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val lock = FakeBackupLockControl()
    private var time = 1_000_000_000_000L
    private val notice by lazy {
        PasswordNotice(lock, PreferenceDataStoreFactory.create { File(folder.root, "settings.preferences_pb") }).also { it.now = { time } }
    }
    private val day = 24 * 60 * 60 * 1000L

    private suspend fun shown(): HomeNotice? = notice.observe().first()

    @Test
    fun `without a password there is nothing to ask`() = runBlocking {
        assertThat(shown()).isNull()
    }

    @Test
    fun `it asks quietly when the time has come, and stops with an answer`() = runBlocking {
        lock.turnOn("a password".toCharArray())
        lock.askAgainAt.value = time + 1
        assertThat(shown()).isNull()

        time += 1
        assertThat(shown()?.importance).isEqualTo(HomeNotice.Importance.HINT)
        assertThat(shown()?.destination).isEqualTo(BackupLockRoute)

        lock.askAgainAt.value = time + 180 * day
        assertThat(shown()).isNull()
    }

    @Test
    fun `closed, the question comes back later`() = runBlocking {
        lock.turnOn("a password".toCharArray())
        lock.askAgainAt.value = time
        assertThat(shown()).isNotNull()
        notice.onDismissed()
        assertThat(lock.askAgainAt.value).isEqualTo(FakeBackupLockControl.LATER)
    }

    @Test
    fun `it also asks when the clock had been years ahead`() = runBlocking {
        lock.turnOn("a password".toCharArray())
        lock.askAgainAt.value = time + 3_000 * day
        assertThat(shown()).isNotNull()
    }

    @Test
    fun `a lost key is more than a hint, and comes back after another week without backups`() = runBlocking {
        lock.turnOn("a password".toCharArray())
        lock.askAgainAt.value = time + 60 * day
        lock.loseKey()
        assertThat(shown()?.importance).isEqualTo(HomeNotice.Importance.DATA_AT_RISK)

        notice.onDismissed()
        assertThat(shown()).isNull()
        // Closing it does not put off the other question
        assertThat(lock.askAgainAt.value).isEqualTo(time + 60 * day)
        time += 7 * day
        assertThat(shown()).isNotNull()

        lock.confirm("a password".toCharArray())
        lock.askAgainAt.value = time + 180 * day
        assertThat(shown()).isNull()
    }
}
