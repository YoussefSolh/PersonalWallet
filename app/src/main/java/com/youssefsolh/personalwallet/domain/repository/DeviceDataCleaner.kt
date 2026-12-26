package com.youssefsolh.personalwallet.domain.repository

/** Removes what the app keeps outside the database. */
interface DeviceDataCleaner {
    /**
     * Exported files, photos, files set aside because they could not be read, schedules, the key for
     * locked backups, the ids of this installation, and all settings but those for how the app looks
     * and is locked. What can't be removed keeps nothing else from it: the first failure is thrown
     * when everything else is gone.
     *
     * When the records could not be deleted, [areRecordsGone] is false. The app then goes on showing them,
     * so that the user sees what is left and can delete it again.
     */
    suspend fun forgetEverything(areRecordsGone: Boolean = true)
}
