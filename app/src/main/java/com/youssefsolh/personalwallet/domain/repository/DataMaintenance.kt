package com.youssefsolh.personalwallet.domain.repository

/** Keeps the database small and healthy over the years. */
interface DataMaintenance {
    /**
     * Checks the database file, and removes for good what was deleted more than
     * [KEEP_DELETED_DAYS] days before [now]. Returns false when the file is damaged; it is then
     * left as it is.
     */
    suspend fun tidyUp(now: Long): Boolean

    companion object {
        const val KEEP_DELETED_DAYS = 30
    }
}
