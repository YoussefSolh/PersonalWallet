package com.youssefsolh.personalwallet.domain.repository

/** Keeps the database small and healthy over the years. */
interface DataMaintenance {
    /**
     * Removes for good what was deleted more than [KEEP_DELETED_DAYS] days before [now], and
     * checks the database file. Returns false when the file is damaged.
     */
    suspend fun tidyUp(now: Long): Boolean

    companion object {
        const val KEEP_DELETED_DAYS = 30
    }
}
