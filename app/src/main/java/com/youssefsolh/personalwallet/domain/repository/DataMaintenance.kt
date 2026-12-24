package com.youssefsolh.personalwallet.domain.repository

/** Keeps the database small and healthy over the years. */
interface DataMaintenance {
    /**
     * Checks the database file, and removes for good what was deleted more than
     * [KEEP_DELETED_DAYS] days before [now]. Returns false when the file is damaged; it is then
     * left as it is.
     */
    suspend fun tidyUp(now: Long): Boolean

    /** Only removes what was deleted too long ago. Takes no time, but must not be done to a damaged file. */
    suspend fun clearDeleted(now: Long)

    companion object {
        /** So long the user can put back what they have deleted. */
        const val KEEP_DELETED_DAYS = 30
    }
}
