package com.youssefsolh.personalwallet.data.backup

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.domain.model.BackupData
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.TimeUnit

/** What the system is told about automatic backups. */
@RunWith(RobolectricTestRunner::class)
class AutoBackupSchedulerTest {

    private class Target(override val name: String) : AutoBackupTarget {
        override suspend fun settingsId() = "owner of $name"
        override fun network(settings: AutoBackupSettings) =
            if (settings.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
        override suspend fun save(backup: BackupData) = Result.success(Unit)
    }

    private val drive = Target(DriveBackupTarget.NAME)
    private val folder = Target("folder")
    private val settings = MutableStateFlow(emptyMap<String, AutoBackupSettings>())

    private val workManager: WorkManager = mockk(relaxed = true)
    private val context: Context = mockk()
    private val preferences: UserPreferences = mockk()
    private val scheduler = AutoBackupScheduler(context, setOf(drive, folder), preferences)

    private val periodic = mutableMapOf<String, PeriodicWorkRequest>()
    private val once = mutableMapOf<String, OneTimeWorkRequest>()

    @Before
    fun setup() {
        mockkObject(WorkManager.Companion)
        every { WorkManager.getInstance(context) } returns workManager
        every { workManager.enqueueUniquePeriodicWork(any(), ExistingPeriodicWorkPolicy.UPDATE, any()) } answers {
            periodic[firstArg()] = thirdArg()
            mockk()
        }
        every { workManager.enqueueUniqueWork(any(), ExistingWorkPolicy.REPLACE, any<OneTimeWorkRequest>()) } answers {
            once[firstArg()] = thirdArg()
            mockk()
        }
        every { preferences.autoBackup(any()) } answers {
            val id = firstArg<String>()
            settings.map { it[id] ?: AutoBackupSettings() }
        }
        coEvery { preferences.setAutoBackup(any(), any()) } answers { settings.value += firstArg<String>() to secondArg() }
    }

    @After
    fun tearDown() = unmockkObject(WorkManager.Companion)

    private val driveSettings get() = settings.value.getValue("owner of auto_backup")

    @Test
    fun `at the start each target is scheduled as it is set, or not at all`() = runTest {
        settings.value = mapOf("owner of auto_backup" to AutoBackupSettings(AutoBackupInterval.WEEKLY, wifiOnly = false))

        scheduler.scheduleAll()

        // The name that earlier versions used, so that the schedule they made goes on instead of a second one
        val request = periodic.getValue("auto_backup")
        assertThat(periodic).hasSize(1)
        assertThat(request.workSpec.workerClassName).isEqualTo("com.youssefsolh.personalwallet.data.backup.AutoBackupWorker")
        assertThat(request.workSpec.intervalDuration).isEqualTo(TimeUnit.DAYS.toMillis(7))
        assertThat(request.workSpec.constraints.requiredNetworkType).isEqualTo(NetworkType.CONNECTED)
        assertThat(request.workSpec.input.getString(AutoBackupWorker.TARGET)).isEqualTo("auto_backup")
        verify { workManager.cancelUniqueWork("folder") }
    }

    @Test
    fun `a change is stored and scheduled, for the one target it is about`() = runTest {
        scheduler.change("folder") { it.copy(interval = AutoBackupInterval.DAILY) }
        assertThat(settings.value.keys).containsExactly("owner of folder")
        assertThat(periodic.getValue("folder").workSpec.constraints.requiredNetworkType).isEqualTo(NetworkType.UNMETERED)

        scheduler.change("folder") { it.copy(interval = AutoBackupInterval.OFF) }
        verify(exactly = 1) { workManager.cancelUniqueWork("folder") }
    }

    @Test
    fun `a backup that failed is made up for once it can work again`() = runTest {
        settings.value = mapOf("owner of auto_backup" to AutoBackupSettings(AutoBackupInterval.DAILY, lastFailed = true))

        scheduler.catchUp("auto_backup")

        assertThat(driveSettings.lastFailed).isFalse()
        assertThat(once.values.single().workSpec.input.getString(AutoBackupWorker.TARGET)).isEqualTo("auto_backup")

        // Nothing to make up for
        once.clear()
        scheduler.catchUp("auto_backup")
        settings.value = mapOf("owner of auto_backup" to AutoBackupSettings(AutoBackupInterval.OFF, lastFailed = true))
        scheduler.catchUp("auto_backup")
        assertThat(once).isEmpty()
    }

    @Test
    fun `it can all be called off`() {
        scheduler.cancelAll()
        verify { workManager.cancelUniqueWork("auto_backup") }
        verify { workManager.cancelUniqueWork("folder") }
    }
}
