package com.youssefsolh.personalwallet.domain.exporting

/** Words that stand in the cells. */
enum class ExportWord {
    YES,
    NO,

    // What kind of transaction it is. The last two are neither income nor spending, as in reports
    INCOME,
    EXPENSE,
    TRANSFER,
    ADJUSTMENT,
    DEBT,

    /** A transfer between two of the user's wallets that is to be paid back, and one that has been. */
    OPEN_TRANSFER_DEBT,
    SETTLED_TRANSFER_DEBT,

    /** What the fee of a transfer is called, because nobody writes a description for it. */
    TRANSFER_FEE,

    /** For a wallet that nobody knows the name of any more. */
    DELETED_WALLET,

    CASH,
    BANK_ACCOUNT,
    SAVINGS_ACCOUNT,
    CREDIT_CARD,
    PREPAID_CARD,
    E_WALLET,
    OTHER_ACCOUNT,

    ALL_SPENDING,
    MONTH,
    WEEK,
    TWO_WEEKS,

    EVERY_DAY,
    EVERY_WEEK,
    EVERY_TWO_WEEKS,
    EVERY_MONTH,
    EVERY_YEAR,

    I_LENT,
    I_BORROWED,

    PAID_INTO_CIRCLE,
    POT_OF_CIRCLE,

    EQUAL_PAYMENTS,
    EQUAL_PRINCIPAL,
    NO_INTEREST,

    GOLD,
    CAR,
    PROPERTY,
    INVESTMENT,
    OTHER_BELONGING
}

/** Everything the export has to say, in the language of the app. */
interface ExportWords {
    /** The name of the file with this table, without the ending. */
    fun of(table: ExportTable): String

    /** What stands above the column. */
    fun of(column: ExportColumn): String

    fun of(word: ExportWord): String

    /** The name the user sees for a category: translated for one that comes with the app, otherwise [storedName]. */
    fun ofCategory(id: String, storedName: String?): String

    /** Sorts names the way the language does. */
    val nameOrder: Comparator<String>

    /** The name of the folder with the pictures. */
    val photoFolder: String

    /** The name of the file that explains the tables, and what is in it. */
    val explanationName: String
    fun explanation(summary: ExportSummary): String
}

/** What an export was about and what came of it. */
data class ExportSummary(
    /** When it was made. */
    val time: Long,
    val choice: ExportChoice,
    val style: CsvStyle,
    /** The names of the wallets it is about, or empty when it is about all. */
    val wallets: List<String>,
    /** How many rows each table has. Tables that are not in the file are not here either. */
    val rows: Map<ExportTable, Int>,
    val photoCount: Int = 0,
    /** Photos that are named in a table, but could not be opened. */
    val missingPhotoCount: Int = 0
)
