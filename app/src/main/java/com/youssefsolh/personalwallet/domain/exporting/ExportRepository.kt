package com.youssefsolh.personalwallet.domain.exporting

import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.Wallet

/** What only the export reads. Everything else comes from the repositories that the screens use as well. */
interface ExportRepository {

    /** In the order they were made, also those the user has deleted. */
    suspend fun getWalletsEvenIfDeleted(): List<Wallet>

    /** How many transactions there are from [start] on. */
    suspend fun countTransactions(start: Long): Int

    /**
     * The next [limit] transactions from [start] on, the oldest first. [after] is the last one of
     * those that were read before, or null at the beginning.
     */
    suspend fun getTransactions(start: Long, after: Transaction?, limit: Int): List<Transaction>

    /** The wallet of each of these transactions, by the id of the transaction. Those that were deleted are not there. */
    suspend fun getWalletsOf(transactionIds: List<String>): Map<String, String>

    /** The photos of transactions and debts that were not deleted, in the order they were added. */
    suspend fun getPhotos(): List<Attachment>
}

/** A file that takes in the tables one after the other. */
interface ExportTarget {

    /** [write] hands the rows over, and may take its time in between. */
    suspend fun addTable(name: String, headings: List<String>, write: suspend (addRow: (List<ExportCell>) -> Unit) -> Unit)

    suspend fun addText(name: String, text: String)

    /** [picture] is a JPEG file. */
    suspend fun addPicture(folder: String, name: String, picture: ByteArray)
}
