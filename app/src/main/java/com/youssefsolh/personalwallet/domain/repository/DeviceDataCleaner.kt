package com.youssefsolh.personalwallet.domain.repository

/** Removes what the app keeps about a user outside the database. */
interface DeviceDataCleaner {
    /** Exported files, photos, files set aside because they could not be read, and what the settings hold about [userId]. */
    suspend fun forget(userId: String)
}
