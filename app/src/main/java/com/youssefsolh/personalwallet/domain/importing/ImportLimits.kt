package com.youssefsolh.personalwallet.domain.importing

/** What a file may have. Enough for many years of a large household, and not too much for a small phone. */
object ImportLimits {
    const val MAX_BYTES = 20 * 1024 * 1024
    const val MAX_ROWS = 100_000

    /** Cells of a row after these are not looked at. */
    const val MAX_COLUMNS = 100

    /** Characters of a cell after these are cut off. */
    const val MAX_CELL_LENGTH = 20_000

    /** A file with more of them has something else in the column for wallets or categories. */
    const val MAX_NEW_WALLETS = 200
    const val MAX_NEW_CATEGORIES = 1_000

    const val NAME_LENGTH = 200
    const val DESCRIPTION_LENGTH = 5_000

    /** Digits before the decimal point of an amount. */
    const val WHOLE_DIGITS = 15
}

/** Why a file can't be imported, or an import can't be undone. The screens turn this into a message. */
enum class ImportFailure {
    EMPTY,
    TOO_LARGE,
    TOO_MANY_ROWS,

    /** From Excel or a program like it. It has to be saved as CSV there first. */
    SPREADSHEET,
    PDF,

    /** A backup of this app, which is restored elsewhere. */
    OWN_BACKUP,

    /** Text without columns, or no text at all. */
    NOT_A_TABLE,
    TOO_MANY_WALLETS,
    TOO_MANY_CATEGORIES,

    /** A wallet or a category that was chosen has been changed or deleted since the preview was made. */
    CHOICE_OUTDATED,

    /** The import is gone, or the data was replaced by a backup since. */
    UNDO_NOT_POSSIBLE
}

class ImportException(val failure: ImportFailure, message: String? = null) : Exception(message ?: failure.name)
