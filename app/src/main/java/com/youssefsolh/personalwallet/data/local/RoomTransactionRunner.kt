package com.youssefsolh.personalwallet.data.local

import kotlinx.coroutines.withContext
import androidx.room.withTransaction
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RoomTransactionRunner @Inject constructor(
    private val database: WalletDatabase,
    private val currentUserProvider: CurrentUserProvider
) : TransactionRunner {
    override suspend fun <R> runInTransaction(block: suspend () -> R): R {
        // Inside another transaction this is the user that one is pinned to
        val user = PinnedUser(currentUserProvider.getCurrentUserId())
        return withContext(user) { database.withTransaction { block() } }
    }
}
