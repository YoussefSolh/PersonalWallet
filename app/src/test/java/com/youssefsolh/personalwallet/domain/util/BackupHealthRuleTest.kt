package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.model.BackupPlace
import com.youssefsolh.personalwallet.domain.model.BackupRecord
import com.youssefsolh.personalwallet.domain.model.BackupWarning
import com.youssefsolh.personalwallet.domain.model.DataUse
import kotlinx.coroutines.runBlocking
import org.junit.Test

class BackupHealthRuleTest {

    private val day = 86_400_000L
    private val now = 1_000 * day

    /** When something was entered last. */
    private var lastChange = now - day / 2

    private fun daysAgo(days: Number) = now - (days.toDouble() * day).toLong()

    private fun judge(vararg records: BackupRecord, restored: BackupRecord? = null, replacedAt: Long? = null, isFileDamaged: Boolean = false) =
        runBlocking { BackupHealthRule.judge(records.toList(), now, restored, replacedAt, isFileDamaged) { lastChange > it } }

    private fun file(daysAgo: Number) = BackupRecord(BackupPlace.FILE, madeAt = daysAgo(daysAgo))
    private fun folder(madeAt: Long? = null, everyDays: Int? = 1, since: Long? = daysAgo(100), checkedAt: Long? = null, problem: DomainError? = null) =
        BackupRecord(BackupPlace.FOLDER, madeAt, checkedAt, everyDays, since, hasFailed = problem != null, problem = problem)

    // Is there a backup, and does it have everything?

    @Test
    fun `without any backup the data is in danger`() {
        val health = judge(BackupRecord(BackupPlace.FILE), BackupRecord(BackupPlace.FOLDER), BackupRecord(BackupPlace.DRIVE))
        assertThat(health.newest).isNull()
        assertThat(health.warning).isEqualTo(BackupWarning.None)
    }

    @Test
    fun `the newest backup counts, whatever kind it is`() {
        val health = judge(file(20), folder(daysAgo(3), everyDays = null), BackupRecord(BackupPlace.DRIVE, madeAt = daysAgo(9)))
        assertThat(health.newest?.place).isEqualTo(BackupPlace.FOLDER)
        assertThat(health.isChangedSince).isTrue()
        assertThat(health.warning).isNull()
    }

    @Test
    fun `after thirty days a backup is old, but only if there is something it does not have`() {
        assertThat(judge(file(29.9)).warning).isNull()
        assertThat(judge(file(30.1)).warning).isEqualTo(BackupWarning.Old(daysAgo(30.1)))

        lastChange = daysAgo(31)
        val health = judge(file(30.1))
        assertThat(health.warning).isNull()
        assertThat(health.isChangedSince).isFalse()
    }

    @Test
    fun `a backup from the future was made with a wrong clock, and proves nothing`() {
        assertThat(judge(file(-400)).warning).isEqualTo(BackupWarning.None)
        assertThat(judge(file(-400), folder(daysAgo(2), everyDays = null)).newest?.place).isEqualTo(BackupPlace.FOLDER)
    }

    // Automatic backups that have stopped

    @Test
    fun `an automatic backup may be late once, but not twice`() {
        for (pace in listOf(1, 7, 28)) {
            assertWithMessage("$pace").that(judge(folder(daysAgo(2 * pace - 0.1), pace), file(1)).warning).isNull()
            assertWithMessage("$pace").that(judge(folder(daysAgo(2 * pace + 0.1), pace, problem = DomainError.FOLDER_FULL), file(1)).warning)
                .isEqualTo(BackupWarning.NotWorking(BackupPlace.FOLDER, daysAgo(2 * pace + 0.1), DomainError.FOLDER_FULL))
        }
    }

    @Test
    fun `it is noticed too when nothing has failed, because the phone never let the app work`() {
        fun reason(record: BackupRecord) = (judge(record).warning as BackupWarning.NotWorking).problem
        assertThat(reason(folder(daysAgo(5)))).isEqualTo(DomainError.BACKUPS_NOT_RUN)
        assertThat(reason(folder(daysAgo(5)).copy(place = BackupPlace.DRIVE, needsWifi = true))).isEqualTo(DomainError.BACKUPS_WITHOUT_WIFI)
        // One that failed without a reason that has a name
        assertThat(reason(folder(daysAgo(5)).copy(hasFailed = true))).isEqualTo(DomainError.BACKUPS_FAILED)
    }

    @Test
    fun `after a phone was off for a while there is only trouble when something is not saved`() {
        lastChange = daysAgo(6)
        assertThat(judge(folder(daysAgo(5))).warning).isNull()
        // But a folder that is gone took the backups with it
        assertThat(judge(folder(daysAgo(5), problem = DomainError.FOLDER_GONE)).warning).isNotNull()
    }

    @Test
    fun `counting begins when they are switched on, or set to another pace`() {
        assertThat(judge(folder(madeAt = null, since = daysAgo(1.5)), file(1)).warning).isNull()
        assertThat(judge(folder(madeAt = null, since = daysAgo(2.5)), file(1)).warning)
            .isEqualTo(BackupWarning.NotWorking(BackupPlace.FOLDER, daysAgo(2.5), DomainError.BACKUPS_NOT_RUN))
        // Weekly until this morning
        assertThat(judge(folder(daysAgo(6), everyDays = 1, since = daysAgo(0.1))).warning).isNull()
    }

    @Test
    fun `a run that finds nothing to add is as good as a new backup`() {
        lastChange = daysAgo(50)
        val problem = DomainError.FOLDER_GONE
        assertThat(judge(folder(daysAgo(40), checkedAt = daysAgo(1), problem = problem)).warning).isNull()
        assertThat(judge(folder(daysAgo(40), checkedAt = daysAgo(3), problem = problem)).warning)
            .isEqualTo(BackupWarning.NotWorking(BackupPlace.FOLDER, daysAgo(3), problem))
    }

    @Test
    fun `switched off, they can't be late`() {
        assertThat(judge(folder(daysAgo(20), everyDays = null)).warning).isNull()
    }

    // After a restore

    @Test
    fun `the backup that the data came from is a backup of it, others are not any more`() {
        // Yesterday this phone still had other data. Then an old file was restored
        lastChange = daysAgo(61)
        val source = BackupRecord(BackupPlace.DRIVE, madeAt = daysAgo(60))
        val health = judge(folder(daysAgo(1), everyDays = null), restored = source, replacedAt = daysAgo(0.5))
        assertThat(health.newest).isEqualTo(source)
        assertThat(health.isChangedSince).isFalse()
        assertThat(health.warning).isNull()

        // As soon as something is entered it is an old backup like any other
        lastChange = now - 1
        assertThat(judge(restored = source, replacedAt = daysAgo(0.5)).warning).isEqualTo(BackupWarning.Old(daysAgo(60)))
    }

    @Test
    fun `after an undo nothing claims that everything is saved`() {
        lastChange = daysAgo(10)
        assertThat(judge(file(2)).isChangedSince).isFalse()
        assertThat(judge(file(2), replacedAt = daysAgo(1)).isChangedSince).isTrue()
    }

    @Test
    fun `a restore is no failure of automatic backups`() {
        assertThat(judge(folder(daysAgo(90)), restored = file(60), replacedAt = daysAgo(1)).warning).isNotInstanceOf(BackupWarning.NotWorking::class.java)
    }

    @Test
    fun `a damaged file is more urgent than everything else`() {
        assertThat(judge(folder(daysAgo(90)), isFileDamaged = true).warning).isEqualTo(BackupWarning.DamagedFile)
    }

    // Whether Home speaks of it

    private fun isNotice(entries: Int, days: Number, warning: BackupWarning = BackupWarning.None, isEmpty: Boolean = false, closed: Number? = null) =
        BackupHealthRule.isWorthANotice(warning, DataUse(entries, since = daysAgo(days), isEmpty), closed?.let { daysAgo(it) }, now)

    @Test
    fun `a missing backup is mentioned after ten entries or a week, and never on the first day`() {
        assertThat(isNotice(entries = 9, days = 6)).isFalse()
        assertThat(isNotice(entries = 10, days = 2)).isTrue()
        assertThat(isNotice(entries = 1, days = 7)).isTrue()
        // Somebody has just brought everything along from another app
        assertThat(isNotice(entries = 100, days = 0.9)).isFalse()
    }

    @Test
    fun `an empty app has nothing to lose`() {
        assertThat(isNotice(entries = 0, days = 300, isEmpty = true)).isFalse()
        assertThat(isNotice(entries = 0, days = 300, warning = BackupWarning.Old(1), isEmpty = true)).isFalse()
    }

    @Test
    fun `not now means not for a week`() {
        assertThat(isNotice(entries = 50, days = 100, closed = 0)).isFalse()
        assertThat(isNotice(entries = 50, days = 100, closed = 6.9)).isFalse()
        assertThat(isNotice(entries = 50, days = 100, closed = 7.1)).isTrue()
        // Closed with a clock that was ahead
        assertThat(isNotice(entries = 50, days = 100, closed = -300)).isTrue()
    }

    @Test
    fun `an app that was begun in the future is no new app`() {
        assertThat(isNotice(entries = 1, days = -400)).isTrue()
    }

    @Test
    fun `old backups and those that have stopped are always worth a word, and a damaged file has its own notice`() {
        assertThat(isNotice(entries = 1, days = 40, warning = BackupWarning.Old(1))).isTrue()
        assertThat(isNotice(entries = 1, days = 3, warning = BackupWarning.NotWorking(BackupPlace.DRIVE, 1, DomainError.DRIVE_FULL))).isTrue()
        assertThat(isNotice(entries = 50, days = 40, warning = BackupWarning.DamagedFile)).isFalse()
    }
}
