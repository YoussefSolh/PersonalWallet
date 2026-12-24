package com.youssefsolh.personalwallet.domain.repository

import kotlinx.coroutines.flow.Flow

/**
 * The Google account whose Drive holds the backups. It is only a place for copies: the app has no
 * accounts, and nothing in it depends on this one.
 */
interface DriveAccount {
    /** Its email address, or null while none is connected. */
    val address: Flow<String?>

    /**
     * Forgets the account. The backups stay in its Drive, and the permission stays with them:
     * Google may delete the app's folder there once the app has no permission any more.
     */
    suspend fun disconnect()

    /**
     * Forgets the account and gives the permission back to Google. Only for when no backup there
     * is to be kept. Returns false when the permission may still be there, because Google could
     * not be told.
     */
    suspend fun giveBackPermission(): Boolean
}
