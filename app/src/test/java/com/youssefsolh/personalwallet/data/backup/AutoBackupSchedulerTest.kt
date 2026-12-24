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
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.testutil.MemorySettings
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
        override suspend fun storage(): BackupStorage = throw UnsupportedOperationException()
    }

    private val drive = Target(DriveBackupTarget.NAME)
    private val folder = Target("folder")
    private val settings = MutableStateFlow(emptyMap<String, AutoBackupSettings>())

    private val workManager: WorkManager = mockk(relaxed = true)
    private val context: Context = mockk()
    private val preferences: UserPreferences = mockk()
    private val records = BackupRecords(MemorySettings())
    private val scheduler = AutoBackupScheduler(context, setOf(drive, folder), preferences, records).also { it.now = { NOW } }

    private val periodic = mutableMapOf<String, PeriodicWorkRequest>()
    private val once = mutableMapOf<String, OneTimeWorkRequest>()
    private val policies = mutableMapOf<String, ExistingWorkPolicy>()

    @Before
    fun setup() {
        mockkObject(WorkManager.Companion)
        every { WorkManager.getInstance(context) } returns workManager
        every { workManager.enqueueUniquePeriodicWork(any(), ExistingPeriodicWorkPolicy.UPDATE, any()) } answers {
            periodic[firstArg()] = thirdArg()
            mockk()
        }
        every { workManager.enqueueUniqueWork(any(), any(), any<OneTimeWorkRequest>()) } answers {
            policies[firstArg()] = secondArg()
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
        // Also for a weekly backup: when one does not work, the next day is another chance
        assertThat(request.workSpec.intervalDuration).isEqualTo(TimeUnit.DAYS.toMillis(1))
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
    fun `it is noted since when backups are made at this pace`() = runTest {
        scheduler.change("folder") { it.copy(interval = AutoBackupInterval.DAILY) }
        assertThat(settings.value.getValue("owner of folder").since).isEqualTo(NOW)

        // Another setting is no new beginning, another interval is
        scheduler.now = { NOW + 5 }
        scheduler.change("folder") { it.copy(wifiOnly = false) }
        assertThat(settings.value.getValue("owner of folder").since).isEqualTo(NOW)
        scheduler.change("folder") { it.copy(interval = AutoBackupInterval.MONTHLY) }
        assertThat(settings.value.getValue("owner of folder").since).isEqualTo(NOW + 5)
    }

    @Test
    fun `a time that is missing or in the future is put right at the start of the app`() = runTest {
        settings.value = mapOf(
            // From a version that did not note it, and from a clock that was wrong
            "owner of auto_backup" to AutoBackupSettings(AutoBackupInterval.WEEKLY),
            "owner of folder" to AutoBackupSettings(AutoBackupInterval.DAILY, since = NOW + 1_000)
        )
        scheduler.scheduleAll()
        assertThat(settings.value.values.map { it.since }).containsExactly(NOW, NOW)
    }

    @Test
    fun `what the phone has not let the app do is made up for when it is opened`() = runTest {
        val hour = TimeUnit.HOURS.toMillis(1)
        settings.value = mapOf("owner of folder" to AutoBackupSettings(AutoBackupInterval.DAILY, since = 1))
        records.noteTime("owner of folder", NOW - 35 * hour)
        scheduler.scheduleAll()
        assertThat(once).isEmpty()

        records.noteTime("owner of folder", NOW - 37 * hour)
        scheduler.scheduleAll()
        val (name, request) = once.entries.single()
        assertThat(request.workSpec.input.getString(AutoBackupWorker.TARGET)).isEqualTo("folder")
        assertThat(request.workSpec.input.getBoolean(AutoBackupWorker.PHOTOS_ONLY, false)).isFalse()
        // The app has enough to do in its first seconds
        assertThat(request.workSpec.initialDelay).isEqualTo(TimeUnit.MINUTES.toMillis(1))
        // One that waits already, for Wi-Fi perhaps, goes on waiting
        assertThat(policies[name]).isEqualTo(ExistingWorkPolicy.KEEP)
    }

    @Test
    fun `the photos of a backup by hand follow as soon as there is a network for them, one run after the other`() = runTest {
        settings.value = mapOf("owner of auto_backup" to AutoBackupSettings(wifiOnly = true))
        scheduler.copyPhotosSoon("auto_backup")

        val (name, request) = once.entries.single()
        assertThat(request.workSpec.input.getString(AutoBackupWorker.TARGET)).isEqualTo("auto_backup")
        assertThat(request.workSpec.input.getBoolean(AutoBackupWorker.PHOTOS_ONLY, false)).isTrue()
        assertThat(request.workSpec.constraints.requiredNetworkType).isEqualTo(NetworkType.UNMETERED)
        assertThat(policies[name]).isEqualTo(ExistingWorkPolicy.APPEND_OR_REPLACE)
    }

    @Test
    fun `a backup that failed is made up for once it can work again`() = runTest {
        settings.value = mapOf(
            "owner of auto_backup" to AutoBackupSettings(AutoBackupInterval.DAILY, lastFailed = true, problem = DomainError.DRIVE_NOT_CONNECTED)
        )

        scheduler.catchUp("auto_backup")

        assertThat(driveSettings.lastFailed).isFalse()
        assertThat(driveSettings.problem).isNull()
        assertThat(policies.values.single()).isEqualTo(ExistingWorkPolicy.REPLACE)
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
        verify { workManager.cancelUniqueWork("folder.photos") }
        verify { workManager.cancelUniqueWork("folder.catch_up") }
    }

    private companion object {
        const val NOW = 1_798_101_015_000L
    }
}
