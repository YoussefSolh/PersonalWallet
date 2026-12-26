package com.youssefsolh.personalwallet.screenshot

import android.net.Uri
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.backup.AutoBackupInterval
import com.youssefsolh.personalwallet.data.backup.AutoBackupSettings
import com.youssefsolh.personalwallet.data.backup.BackupRecords
import com.youssefsolh.personalwallet.data.backup.PhotoReturn
import com.youssefsolh.personalwallet.data.backup.StoredBackup
import com.youssefsolh.personalwallet.data.backup.folder.ChosenFolder
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.model.BackupFlaw
import com.youssefsolh.personalwallet.domain.model.BackupHealth
import com.youssefsolh.personalwallet.domain.model.BackupPlace
import com.youssefsolh.personalwallet.domain.model.BackupRecord
import com.youssefsolh.personalwallet.domain.model.BackupWarning
import com.youssefsolh.personalwallet.domain.model.OtherAccount
import com.youssefsolh.personalwallet.domain.model.RecordKind
import com.youssefsolh.personalwallet.presentation.backup.FinishedRestore
import com.youssefsolh.personalwallet.presentation.backup.OpenedFolder
import com.youssefsolh.personalwallet.presentation.backup.PickedBackup
import com.youssefsolh.personalwallet.presentation.backup.RestoreJob
import com.youssefsolh.personalwallet.presentation.backup.RestoreUiState
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.BackupUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.PlaceProblem
import com.youssefsolh.personalwallet.presentation.viewmodel.PlaceUiState
import com.youssefsolh.personalwallet.screenshot.SampleData.NOW

/** Backups for the pictures: how the user is doing with them, and restoring them. */
object BackupSampleData {

    private const val HOUR = 60L * 60 * 1000
    private const val DAY = 24 * HOUR
    private const val ACCOUNT = "alex@example.com"

    private fun record(place: BackupPlace, madeAt: Long, photosToCome: Int = 0) =
        BackupRecord(place, madeAt, everyDays = 1, automaticSince = NOW - 60 * DAY, photosToCome = photosToCome)

    private fun place(
        madeAt: Long? = null,
        interval: AutoBackupInterval = AutoBackupInterval.DAILY,
        photosToCome: Int = 0,
        problem: PlaceProblem? = null
    ) = PlaceUiState(AutoBackupSettings(interval), BackupRecords.Times(madeAt, photosToCome = photosToCome), problem)

    private fun folder(name: String, isOnThisPhone: Boolean = false) = ChosenFolder(Uri.EMPTY, name, isOnThisPhone)

    /** Nothing is saved anywhere yet. */
    val nothing = BackupUiState(health = BackupHealth(warning = BackupWarning.None))

    /** All is well: the app makes backups by itself, in two places. */
    val allWell = BackupUiState(
        health = BackupHealth(newest = record(BackupPlace.FOLDER, NOW - HOUR), isChangedSince = true),
        chosenFolder = folder("Documents"),
        folder = place(madeAt = NOW - HOUR),
        driveAccount = ACCOUNT,
        drive = place(madeAt = NOW - 5 * DAY, interval = AutoBackupInterval.WEEKLY),
        lastFile = NOW - 80 * DAY
    )

    /** A backup that could not take everything as it is stored. */
    val withFlaws = allWell.copy(
        flaws = listOf(
            BackupFlaw(RecordKind.TRANSACTION, "Rent", isLeftOut = true), BackupFlaw(RecordKind.LOAN, "Car", isLeftOut = false),
            BackupFlaw(RecordKind.BUDGET, "", isLeftOut = true)
        )
    )

    /** The folder is on the phone itself, and there is nothing else. */
    val onlyOnThisPhone = BackupUiState(
        health = BackupHealth(newest = record(BackupPlace.FOLDER, NOW - 2 * HOUR)),
        chosenFolder = folder("Download", isOnThisPhone = true),
        folder = place(madeAt = NOW - 2 * HOUR)
    )

    /** A backup by hand a long time ago, and nothing since. */
    val old = BackupUiState(
        health = BackupHealth(
            newest = BackupRecord(BackupPlace.FILE, NOW - 43 * DAY),
            isChangedSince = true,
            warning = BackupWarning.Old(NOW - 43 * DAY)
        ),
        lastFile = NOW - 43 * DAY,
        hasPhotos = true
    )

    /** The memory card is out, and has been for days. */
    val folderGone = BackupUiState(
        health = BackupHealth(
            newest = record(BackupPlace.FOLDER, NOW - 6 * DAY),
            isChangedSince = true,
            warning = BackupWarning.NotWorking(BackupPlace.FOLDER, NOW - 6 * DAY, DomainError.FOLDER_GONE)
        ),
        chosenFolder = folder("Backups"),
        folder = place(
            madeAt = NOW - 6 * DAY,
            problem = PlaceProblem(uiText(R.string.error_folder_gone), DomainError.FOLDER_GONE)
        )
    )

    /** A restored backup whose photos are not all back, and new ones that wait for Wi-Fi. */
    val photosOnTheirWay = BackupUiState(
        health = BackupHealth(newest = record(BackupPlace.DRIVE, NOW - DAY, photosToCome = 14)),
        chosenFolder = folder("Download", isOnThisPhone = true),
        folder = place(madeAt = NOW - 2 * DAY, interval = AutoBackupInterval.MONTHLY),
        driveAccount = ACCOUNT,
        drive = place(madeAt = NOW - DAY, photosToCome = 14),
        hasPhotos = true,
        undoableRestore = NOW - 2 * DAY,
        photoReturn = PhotoReturn.State(toCome = 86, problem = DomainError.FOLDER_NO_ANSWER)
    )

    /** Data was lost on this phone, and Google wants to ask the user again. */
    val onHold = BackupUiState(
        health = BackupHealth(
            newest = record(BackupPlace.DRIVE, NOW - 12 * DAY),
            isChangedSince = true,
            warning = BackupWarning.NotWorking(BackupPlace.DRIVE, NOW - 12 * DAY, DomainError.BACKUPS_ON_HOLD)
        ),
        chosenFolder = folder("Backups"),
        folder = place(madeAt = NOW - 13 * DAY),
        driveAccount = ACCOUNT,
        drive = place(madeAt = NOW - 12 * DAY),
        needsPermission = true,
        isAutoBackupHeld = true
    )

    val fileDamaged = allWell.copy(health = allWell.health?.copy(warning = BackupWarning.DamagedFile), driveAccount = null)

    /** Google Drive was disconnected by an update, and an earlier version left the data of another account. */
    val notConnectedAnyMore = BackupUiState(
        health = BackupHealth(
            newest = record(BackupPlace.DRIVE, NOW - 40 * DAY),
            isChangedSince = true,
            warning = BackupWarning.NotWorking(BackupPlace.DRIVE, NOW - 40 * DAY, DomainError.DRIVE_NOT_CONNECTED)
        ),
        drive = place(madeAt = NOW - 40 * DAY, interval = AutoBackupInterval.WEEKLY),
        otherAccounts = listOf(OtherAccount("someone-else", walletCount = 3, lastChange = NOW - 400 * DAY))
    )

    /** Its data was saved to a file that could not take all of it. */
    val otherWithFlaws = notConnectedAnyMore.copy(
        otherFlaws = mapOf(
            "someone-else" to listOf(BackupFlaw(RecordKind.TRANSACTION, "Rent", isLeftOut = true), BackupFlaw(RecordKind.DEBT, "Sam", isLeftOut = false))
        )
    )

    // Restoring

    private fun stored(name: String, time: Long, size: Long, isOwn: Boolean = true) = StoredBackup(name, name, time, size, isOwn)

    private val backups = listOf(
        stored("b3", NOW, 48_000),
        stored("b2", NOW - 9 * DAY, 45_000, isOwn = false),
        stored("b1", NOW - 10 * DAY, 44_600, isOwn = false)
    )

    val restore = RestoreUiState()

    val restoreFound = RestoreUiState(
        folder = OpenedFolder("Backups", backups, hasParts = true),
        driveAccount = ACCOUNT,
        driveBackups = backups.take(2)
    )

    val restoreNothingFound = RestoreUiState(folder = OpenedFolder("Holiday 2025", emptyList()), driveAccount = ACCOUNT)

    val restoreFailed = RestoreUiState(
        folderError = uiText(R.string.error_folder_no_answer),
        driveAccount = ACCOUNT,
        driveError = uiText(R.string.error_drive_permission),
        needsPermission = true
    )

    val restoring = restoreFound.copy(job = RestoreJob.RESTORING)

    val restoreQuestion = restoreFound.copy(
        opened = PickedBackup(NOW - 9 * DAY, walletCount = 4, transactionCount = 1_240, photoCount = 86, photosComeAlong = false)
    )

    /** On a new phone, from a folder with locked backups. */
    val restoreOpen = restoreFound.copy(
        opened = PickedBackup(NOW - 9 * DAY, walletCount = 4, transactionCount = 1_240, replacesData = false, isUnexpectedlyOpen = true)
    )

    /** On a new phone, whose photos wait for Wi-Fi. */
    val restored = restoreFound.copy(finished = FinishedRestore(goOnIn = BackupPlace.FOLDER), photosToCome = 86, photosWaitForWifi = true)

    val restoredQuieter = restoreFound.copy(
        finished = FinishedRestore(silencedReminders = listOf(R.string.reminders_bills, R.string.reminders_low_balance, R.string.reminders_added))
    )

    /** On a new phone that has not been asked for notifications yet. */
    val restoredBlocked = restoreFound.copy(
        finished = FinishedRestore(
            changedReminders = listOf(R.string.reminders_cards, R.string.reminders_time), areRemindersBlocked = true, goOnIn = BackupPlace.FOLDER
        )
    )

    val restoredWithoutPhotos = restoreFound.copy(finished = FinishedRestore(photosMissing = 86, isFileWithoutPhotos = true))
}
