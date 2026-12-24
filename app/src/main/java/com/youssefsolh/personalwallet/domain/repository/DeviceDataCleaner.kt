package com.youssefsolh.personalwallet.domain.repository

/** Removes what the app keeps outside the database. */
interface DeviceDataCleaner {
    /**
     * Exported files, photos, files set aside because they could not be read, schedules, the key for
     * locked backups, the ids of this installation, and all settings but those for how the app looks
     * and is locked.
     */
    suspend fun forgetEverything()
}
