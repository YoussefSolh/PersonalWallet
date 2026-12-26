package com.youssefsolh.personalwallet.domain.importing

import kotlinx.serialization.Serializable
import java.math.BigDecimal

/**
 * A wallet as the file names it. A wallet of this app has one currency, so a name that comes with
 * two currencies stands for two wallets. The name is empty where the file has none.
 */
@Serializable
data class FileWallet(val name: String, val currency: String)

/** A category as the file names it, with the category above it where the file has two levels. */
@Serializable
data class FileCategory(val name: String, val parent: String? = null)

enum class EntryKind {
    INCOME,
    EXPENSE,
    TRANSFER,

    /** The balance was set or corrected, or half a transfer: nothing was earned or spent. */
    BALANCE_UP,
    BALANCE_DOWN
}

/** A transaction as the file tells it. */
data class FileEntry(
    /** The line of the file it is on. Of a transfer in two rows, the line of the first. */
    val line: Int,
    val time: Long,
    val kind: EntryKind,
    /** Above zero. */
    val amount: BigDecimal,
    val wallet: FileWallet,
    /** Of a transfer: where the money went, and how much arrived when that is another amount. */
    val toWallet: FileWallet? = null,
    val receivedAmount: BigDecimal? = null,
    /** Null when the file says nothing about it, and for transfers and balances. */
    val category: FileCategory? = null,
    val description: String = "",
    val tags: List<String> = emptyList(),
    /** The id of the transaction, in an export of this app. */
    val id: String? = null,
    /** What it is made of when it is in several categories. The first one has the same category as the whole. */
    val parts: List<FilePart> = emptyList(),
    /** The bank has not booked it yet. */
    val isPending: Boolean = false,
    /** What was paid for everybody, when it was shared with friends. Only an export of this app says so. */
    val sharedTotal: BigDecimal? = null,
    /** Somebody else has paid, so it is in no wallet. The [wallet] has no name then, and only tells the currency. */
    val isPaidByOthers: Boolean = false
)

/** One row of a transaction in several categories. */
data class FilePart(val category: FileCategory?, val amount: BigDecimal, val note: String = "")

/** Why a row is not a transaction. */
enum class RowProblem {
    NO_DATE,
    BAD_DATE,
    NO_AMOUNT,
    BAD_AMOUNT,
    ZERO_AMOUNT,
    AMOUNT_TOO_LARGE,

    /** Neither a minus nor a known word says whether the money came or went. */
    UNKNOWN_TYPE,
    UNKNOWN_CURRENCY,

    /** A transfer from a wallet to itself. */
    SAME_WALLET,

    /** Struck out in the other app. */
    CANCELLED,

    /** The bank says that it did not go through. */
    DECLINED,

    /** Still to come when the file was written. */
    PLANNED
}

/** A row that is not imported, for showing it to the user. */
data class UnreadableRow(val line: Int, val problem: RowProblem, val text: String)

/** Everything a file holds. */
class FileContent(
    /** In the order of the file. */
    val entries: List<FileEntry>,
    /** The first of the rows that can't be read. */
    val unreadable: List<UnreadableRow>,
    val unreadableCount: Int,
    /** What was in the wallets at the end, where the file says so. */
    val balances: Map<FileWallet, BigDecimal>,
    /** Words of the type column that the user still has to explain. An empty one stands for the amounts without a word or a sign. */
    val unknownTypes: List<String>,
    /** The same with those that the user has explained already. */
    val askedTypes: List<String> = unknownTypes
)
