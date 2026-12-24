package com.youssefsolh.personalwallet.domain.model

/**
 * An account whose data an earlier version of the app left on this phone, next to the data that is
 * shown. The user can save it as a backup or delete it.
 */
data class OtherAccount(
    val owner: String,
    val walletCount: Int,
    val lastChange: Long
)
