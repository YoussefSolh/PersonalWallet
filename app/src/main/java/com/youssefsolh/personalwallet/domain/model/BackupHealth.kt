package com.youssefsolh.personalwallet.domain.model

import com.youssefsolh.personalwallet.domain.error.DomainError

/** Where a backup can be: in a file the user has saved, in a folder the user has chosen, or in a Google Drive. */
enum class BackupPlace { FILE, FOLDER, DRIVE }

/** What the app remembers about the backups in one place. */
data class BackupRecord(
    val place: BackupPlace,
    /** When the newest good one was made, or null when there is none. */
    val madeAt: Long? = null,
    /** When the app last found that there was nothing to add to it. */
    val checkedAt: Long? = null,
    /** After how many days the app makes the next one by itself. Null while it does not. */
    val everyDays: Int? = null,
    /** Since when it does so at this pace. */
    val automaticSince: Long? = null,
    /** It only does so on Wi-Fi. */
    val needsWifi: Boolean = false,
    /** Whether the last one failed that the app made by itself. */
    val hasFailed: Boolean = false,
    /** Why there are none at the moment. Null also when nobody knows. */
    val problem: DomainError? = null,
    /** How many photos that belong to the newest one have not arrived yet. */
    val photosToCome: Int = 0
)

/** Whether the user's data would survive the loss of the phone. */
data class BackupHealth(
    /** The newest good backup of all. */
    val newest: BackupRecord? = null,
    /** Something was entered or changed since it was made. */
    val isChangedSince: Boolean = false,
    /** What the user should do something about, the most urgent first. Null when all is well. */
    val warning: BackupWarning? = null
)

sealed interface BackupWarning {
    /** The app's own data file is damaged. What is saved now may not have everything, and older backups are worth more. */
    data object DamagedFile : BackupWarning

    /** There is no backup at all. */
    data object None : BackupWarning

    /** The newest one is old, and does not have what came after it. */
    data class Old(val madeAt: Long) : BackupWarning

    /** The app should make backups there by itself, but none has worked for too long. */
    data class NotWorking(val place: BackupPlace, val since: Long, val problem: DomainError) : BackupWarning
}

/** How much somebody has written down, to judge whether a missing backup is worth a word. */
data class DataUse(
    /** Transactions and debts with people. Not counted any further than is needed here. */
    val entries: Int,
    /** When the first wallet was made. */
    val since: Long?,
    /** Nothing but the empty wallet that every new app begins with. */
    val isEmpty: Boolean
)
