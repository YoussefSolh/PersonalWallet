package com.youssefsolh.personalwallet.domain.importing

import com.youssefsolh.personalwallet.domain.model.Transaction
import kotlinx.serialization.Serializable

/** What an import and undoing it need from the database, on top of the other repositories. */
interface ImportRepository {

    /** The transactions from [start] to [end], both included. */
    suspend fun getEntriesBetween(start: Long, end: Long): List<SavedEntry>

    suspend fun insertTransactions(transactions: List<Transaction>)

    /** What is left of an import. */
    suspend fun getEntriesOf(importId: String): List<SavedEntry>

    /** What has become of the transactions of an import, or null when there is no trace of it. */
    suspend fun getStateOf(importId: String): ImportState?

    /** Whether all these wallets are the user's. Ones that the user has deleted count too. */
    suspend fun hasWallets(ids: Collection<String>): Boolean

    /** The tags that transactions have, however each is written. */
    suspend fun getTags(): List<String>

    /** Removes the transactions of an import for good. */
    suspend fun deleteEntriesOf(importId: String)

    // For good too, and only what nothing refers to any more

    suspend fun deleteUnusedWallets(ids: Collection<String>)
    suspend fun deleteUnusedCategories(ids: Collection<String>)

    /** Only currencies that nobody has touched since they were added. */
    suspend fun deleteUnusedCurrencies(codes: Collection<String>)
}

/** How many transactions of an import there are now. */
data class ImportState(
    val count: Int,
    /** How many of them the user has changed. */
    val changed: Int
)

/**
 * The last import, for undoing it. The transactions carry the id of the import; this is the rest.
 * It holds no amounts, because it is not kept in the encrypted database.
 */
@Serializable
data class LastImport(
    val id: String,
    val time: Long,
    /** How many entries it had. */
    val count: Int,
    /** The app the file came from, where that was known. */
    val app: SourceApp? = null,
    val newWalletIds: List<String> = emptyList(),
    /**
     * Wallets the user had before and whose balance the import did not change. Their starting balance took
     * the difference instead, by so much, as plain text. It is noted down, because nobody can work it out any
     * more once a transaction of the import was changed, or deleted for good.
     */
    val startChanges: Map<String, String> = emptyMap(),
    val newCategoryIds: List<String> = emptyList(),
    val newCurrencyCodes: List<String> = emptyList()
)

/** Remembers the last import of the user. */
interface LastImportStore {
    suspend fun get(): LastImport?
    suspend fun set(import: LastImport?)
}
