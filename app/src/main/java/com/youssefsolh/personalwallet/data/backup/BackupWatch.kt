package com.youssefsolh.personalwallet.data.backup

import com.youssefsolh.personalwallet.data.backup.folder.FolderStorage
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.model.BackupHealth
import com.youssefsolh.personalwallet.domain.model.BackupPlace
import com.youssefsolh.personalwallet.domain.model.BackupRecord
import com.youssefsolh.personalwallet.domain.model.DataUse
import com.youssefsolh.personalwallet.domain.repository.CheckRecord
import com.youssefsolh.personalwallet.domain.repository.UserDataRepository
import com.youssefsolh.personalwallet.domain.util.BackupHealthRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.mapLatest
import javax.inject.Inject
import javax.inject.Singleton

/** Watches over the backups in all places: whether the user's data would survive the loss of the phone. */
@Singleton
class BackupWatch @Inject constructor(
    private val records: BackupRecords,
    private val preferences: UserPreferences,
    private val owner: DataOwner,
    private val userData: UserDataRepository,
    private val checkRecord: CheckRecord
) {
    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    /** What is known about each place, in the order of [BackupPlace]. */
    fun places(): Flow<List<BackupRecord>> = flow {
        emitAll(
            combine(
                observe(BackupPlace.FILE, BackupRecords.FILE, hasSchedule = false),
                observe(BackupPlace.FOLDER, FolderStorage.RECORD_ID),
                observe(BackupPlace.DRIVE, owner.id())
            ) { it.toList() }
        )
    }

    private fun observe(place: BackupPlace, id: String, hasSchedule: Boolean = true): Flow<BackupRecord> =
        combine(records.times(id), if (hasSchedule) preferences.autoBackup(id) else flowOf(AutoBackupSettings())) { times, settings ->
            val isAutomatic = settings.interval != AutoBackupInterval.OFF
            BackupRecord(
                place = place,
                madeAt = times.madeAt,
                checkedAt = times.checkedAt,
                everyDays = settings.interval.days.takeIf { isAutomatic },
                automaticSince = settings.since,
                needsWifi = place == BackupPlace.DRIVE && settings.wifiOnly,
                hasFailed = settings.lastFailed,
                problem = if (isAutomatic && preferences.isAutoBackupHeld()) DomainError.BACKUPS_ON_HOLD else settings.problem,
                photosToCome = times.photosToCome
            )
        }

    /** How much has been written down on this phone. */
    fun use(): Flow<DataUse> = flow { emitAll(userData.observeUse(owner.id())) }

    /** Follows the backups, and what is entered and changed. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun health(): Flow<BackupHealth> = combine(places(), records.replacement, checkRecord.result, use()) { places, replacement, check, _ ->
        Triple(places, replacement, check)
    }
        .mapLatest { (places, replacement, check) ->
            val ownerId = owner.id()
            BackupHealthRule.judge(
                records = places,
                now = now(),
                restored = replacement?.from?.let { BackupRecord(it.place, madeAt = it.madeAt) },
                replacedAt = replacement?.at,
                isFileDamaged = check?.isFileDamaged == true,
                // The names of files show the time without its part of a second
                isChangedAfter = { userData.wasChangedAfter(ownerId, it + ONE_SECOND) }
            )
        }
        .distinctUntilChanged()

    private companion object {
        const val ONE_SECOND = 1_000L
    }
}
