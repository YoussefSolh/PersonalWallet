package com.youssefsolh.personalwallet.domain.repository

/** Operations on all rows owned by a user id, across wallets, transactions and categories. */
interface UserDataRepository {
    /** Number of active wallets owned by any of [userIds]. */
    suspend fun countWallets(userIds: List<String>): Int

    /** Whether the user has anything a restore would replace: a wallet, or a debt with a person. */
    suspend fun hasRecords(userId: String): Boolean

    /** The owners of data whose id starts with [prefix]. */
    suspend fun ownersStartingWith(prefix: String): List<String>

    /** Moves every row owned by [fromUserIds] to [toUserId]. Call inside a transaction. */
    suspend fun moveData(fromUserIds: List<String>, toUserId: String)

    /** Permanently deletes every wallet, transaction and custom category of [userId]. */
    suspend fun deleteAllData(userId: String)
}
