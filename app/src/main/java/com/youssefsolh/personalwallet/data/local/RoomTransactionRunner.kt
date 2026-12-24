package com.youssefsolh.personalwallet.data.local

import androidx.room.withTransaction
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RoomTransactionRunner @Inject constructor(
    private val database: WalletDatabase,
    private val owner: DataOwner
) : TransactionRunner {
    override suspend fun <R> runInTransaction(block: suspend () -> R): R {
        // Finding out whose data it is takes a transaction as well. Somebody who needs to know it
        // in the middle of this one would wait for that, and that for this one
        owner.id()
        return database.withTransaction { block() }
    }
}
