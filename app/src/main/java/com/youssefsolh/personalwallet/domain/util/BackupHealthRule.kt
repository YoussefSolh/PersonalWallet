package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.model.BackupHealth
import com.youssefsolh.personalwallet.domain.model.BackupRecord
import com.youssefsolh.personalwallet.domain.model.BackupWarning
import com.youssefsolh.personalwallet.domain.model.DataUse
import com.youssefsolh.personalwallet.domain.util.LocalDays.DAY_MILLIS

/**
 * Judges by the clock whether the backups are as they should be, and not by whether something has failed. Backups can
 * also stop without a failure, for example when the phone does not let the app work in the background.
 */
object BackupHealthRule {
    private const val OLD_AFTER_DAYS = 30
    private const val PACES_MISSED = 2

    private const val ENTRIES_WORTH_A_BACKUP = 10
    private const val DAYS_WORTH_A_BACKUP = 7
    private const val DAYS_IN_PEACE = 1
    private const val QUIET_DAYS = 7

    /**
     * [records] are those of all places. [restored] is the backup that the data was restored from, if it was, and
     * [replacedAt] when it was replaced by that or by undoing it: what was saved before holds other data. With
     * [isFileDamaged] the app knows that it can't trust its own data file. [isChangedAfter] says whether anything was
     * entered or changed after a moment.
     */
    suspend fun judge(
        records: List<BackupRecord>,
        now: Long,
        restored: BackupRecord? = null,
        replacedAt: Long? = null,
        isFileDamaged: Boolean = false,
        isChangedAfter: suspend (Long) -> Boolean
    ): BackupHealth {
        // One from the future was made while the clock was wrong. Nobody knows how old it is, so it does not count
        fun newestOf(some: List<BackupRecord>) =
            some.filter { it.madeAt != null && it.madeAt <= now + DAY_MILLIS }.maxByOrNull { it.madeAt!! }

        val own = newestOf(records)
        val isOwnComplete = own?.madeAt != null && own.madeAt >= (replacedAt ?: own.madeAt) && !isChangedAfter(own.madeAt)
        val isRestoredComplete = !isOwnComplete && restored?.madeAt != null && !isChangedAfter(restored.madeAt)
        // One that has everything is worth more than a newer one that does not
        val newest = when {
            isOwnComplete -> own
            isRestoredComplete -> restored
            else -> newestOf(listOfNotNull(own, restored))
        }
        val isChanged = newest != null && !isOwnComplete && !isRestoredComplete
        val warning = if (isFileDamaged) BackupWarning.DamagedFile else warningFrom(records, newest?.madeAt, isChanged, replacedAt, now)
        return BackupHealth(newest, isChanged, warning)
    }

    private fun warningFrom(records: List<BackupRecord>, newest: Long?, isChanged: Boolean, replacedAt: Long?, now: Long): BackupWarning? {
        // Before the others, because it says what is wrong and not only that something is
        records.mapNotNull { notWorking(it, isChanged, replacedAt, now) }.minByOrNull { it.since }?.let { return it }
        return when {
            newest == null -> BackupWarning.None
            // One that still has everything is as good as new
            isChanged && now - newest > OLD_AFTER_DAYS * DAY_MILLIS -> BackupWarning.Old(newest)
            else -> null
        }
    }

    private fun notWorking(record: BackupRecord, isChanged: Boolean, replacedAt: Long?, now: Long): BackupWarning.NotWorking? {
        val pace = (record.everyDays ?: return null) * DAY_MILLIS
        val lastTime = listOfNotNull(record.madeAt, record.checkedAt, record.automaticSince, replacedAt).filter { it <= now }.maxOrNull()
            ?: return null
        val problem = record.problem ?: if (record.hasFailed) DomainError.BACKUPS_FAILED else null
        // The phone was off for a while, for example, and there is nothing to save anyway
        if (now - lastTime <= PACES_MISSED * pace || problem == null && !isChanged) return null
        // When nothing has failed, the phone has not even let the app begin
        val guess = if (record.needsWifi) DomainError.BACKUPS_WITHOUT_WIFI else DomainError.BACKUPS_NOT_RUN
        return BackupWarning.NotWorking(record.place, lastTime, problem ?: guess)
    }

    /**
     * Whether Home should speak of it. [closedAt] is when the user last closed this very warning. After a week it comes
     * back: the longer there is no backup, the more there is to lose.
     */
    fun isWorthANotice(warning: BackupWarning, use: DataUse, closedAt: Long?, now: Long): Boolean {
        // Home has a notice of its own for a damaged file
        if (use.isEmpty || warning == BackupWarning.DamagedFile) return false
        if (closedAt != null && closedAt <= now && now - closedAt < QUIET_DAYS * DAY_MILLIS) return false
        if (warning != BackupWarning.None) return true
        // Begun in the future: the clock was wrong then, and it may have been long ago
        val days = use.since?.takeIf { it <= now }?.let { (now - it) / DAY_MILLIS } ?: return true
        return days >= DAYS_WORTH_A_BACKUP || days >= DAYS_IN_PEACE && use.entries >= ENTRIES_WORTH_A_BACKUP
    }
}
