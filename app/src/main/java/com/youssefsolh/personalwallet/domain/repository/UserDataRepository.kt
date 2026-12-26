package com.youssefsolh.personalwallet.domain.repository

import com.youssefsolh.personalwallet.domain.model.DataUse
import kotlinx.coroutines.flow.Flow

/**
 * Operations on everything that belongs to one owner, across wallets, transactions, debts and the rest.
 *
 * The app shows the data of one owner. Others can be in the database too: data that a restore
 * replaced, and that of accounts from the time when the app had some.
 */
interface UserDataRepository {
    /** Number of active wallets of [owner]. */
    suspend fun countWallets(owner: String): Int

    /** Whether [owner] has anything worth keeping: a wallet, a debt with a person, a savings circle, a loan or a belonging. */
    suspend fun hasRecords(owner: String): Boolean

    /** Every owner in the database, with the time when something of theirs was changed last. */
    suspend fun lastChanges(): Map<String, Long>

    /** How much [owner] has written down. Also emits when it changes in a way that does not show there. */
    fun observeUse(owner: String): Flow<DataUse>

    /** Whether [owner] has entered or changed anything after [time]. What was deleted for good is not noticed. */
    suspend fun wasChangedAfter(owner: String, time: Long): Boolean

    /** Under whose names there is data that a restore has replaced. Quick, and asked for at every start. */
    suspend fun ownersOfReplacedData(): List<String>

    /** Moves everything of [fromOwners] to [toOwner]. Call inside a transaction. */
    suspend fun moveData(fromOwners: List<String>, toOwner: String)

    /** Deletes everything of [owner] for good. Call inside a transaction. */
    suspend fun deleteAllData(owner: String)

    /** Deletes the data of every owner for good, and the currencies. Call inside a transaction. */
    suspend fun deleteEverything()

    companion object {
        /** Owns records from before there were owners. */
        const val ORPHANED = "ORPHANED_DATA"

        /** With the owner's id behind it: owns the data that a restore replaced. */
        const val REPLACED_PREFIX = "replaced_by_restore:"
    }
}
