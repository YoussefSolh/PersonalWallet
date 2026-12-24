package com.youssefsolh.personalwallet.presentation.backup

import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.model.BackupPlace
import com.youssefsolh.personalwallet.domain.model.BackupWarning
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.messageRes
import com.youssefsolh.personalwallet.presentation.ui.common.ownDirection
import com.youssefsolh.personalwallet.presentation.ui.common.uiText

/** What a sentence calls a place for backups, such as "in the folder “Documents”". [folderName] is that of the folder it speaks of. */
fun placeName(place: BackupPlace, folderName: String?): UiText = when (place) {
    BackupPlace.FILE -> uiText(R.string.backup_place_file)
    BackupPlace.FOLDER ->
        if (folderName.isNullOrBlank()) uiText(R.string.backup_place_some_folder) else uiText(R.string.backup_place_folder, ownDirection(folderName))
    BackupPlace.DRIVE -> uiText(R.string.backup_place_drive)
}

/** "today", "yesterday" or a date, for the middle of a sentence. */
fun dayName(moment: Long, now: Long): UiText = when (LocalDays.number(now) - LocalDays.number(moment)) {
    0L -> uiText(R.string.backup_day_today)
    1L -> uiText(R.string.backup_day_yesterday)
    else -> UiText.Plain(formatDate(moment))
}

/** Where the app should have made a backup by itself and has not, and since when. */
fun BackupWarning.NotWorking.sentence(folderName: String?): UiText =
    uiText(R.string.backup_health_not_working, placeName(place, folderName), formatDate(since))

/** Why it has not, and what can be done about it. */
fun BackupWarning.NotWorking.reason(): UiText =
    uiText(if (problem == DomainError.DRIVE_NOT_CONNECTED) R.string.drive_auto_stopped else problem.messageRes())
