package com.youssefsolh.personalwallet.domain.exporting

/** The tables of the export, in the order they have in the file. */
enum class ExportTable { TRANSACTIONS, WALLETS, GOALS, BUDGETS, RECURRING, DEBTS, DEBT_PAYMENTS, CATEGORIES, CURRENCIES }

/** Everything a column can be about. What is written above it comes from [ExportWords]. */
enum class ExportColumn {
    DATE,
    TIME,
    TYPE,
    WALLET,

    /** With a minus when it left the wallet. */
    AMOUNT,
    CURRENCY,
    CATEGORY,
    SUBCATEGORY,
    DESCRIPTION,

    /** The other end of a transfer. */
    OTHER_WALLET,
    OTHER_AMOUNT,
    OTHER_CURRENCY,

    /** What the amount was worth on its day in the currency that was the default one then. */
    AMOUNT_IN_DEFAULT,
    DEFAULT_CURRENCY,

    /** What was written about a part of a transaction in several categories. */
    PART_NOTE,

    /** Separated by commas, which no tag has in it. */
    TAGS,

    /** Only when there are any: what it was paid with. */
    DEBIT_CARD,

    /** The names of the pictures that belong to it. */
    PHOTOS,
    ID,

    // Wallets and savings goals
    GOAL,
    STARTING_BALANCE,
    BALANCE_BEFORE,
    BALANCE_AFTER,
    CURRENT_BALANCE,
    IS_IN_TOTAL,

    // Only when somebody has said so
    ACCOUNT_TYPE,
    IS_EVERYDAY,
    LOW_BALANCE,
    INTEREST_RATE,

    // Only when there are credit cards
    CREDIT_LIMIT,
    STATEMENT_DAY,
    CARD_DUE_DAY,
    TARGET,
    TARGET_DATE,
    IS_FINISHED,

    // Budgets
    LIMIT,
    PERIOD,
    COUNTED_FROM,
    CARRIES_OVER,

    // Recurring transactions
    REPEATS,
    FIRST_DATE,
    NEXT_DATE,
    LAST_DAY,
    ASKS_FIRST,
    IS_PAUSED,

    /** Only when something is paid in instalments: what it costs altogether. */
    PRICE_IN_ALL,

    // Debts
    PERSON,
    PAID_BACK,
    STILL_OPEN,
    DUE_DATE,

    // Categories
    ICON,
    COLOR,

    // Currencies
    CODE,
    NAME,
    SYMBOL,
    DECIMALS,
    RATE,
    RATE_DATE,
    SECOND_RATE,
    USES_SECOND_RATE,
    IS_DEFAULT
}

/**
 * The columns of a table from left to right, each with what it holds for one [T]. Above and in the
 * columns can't get out of step this way.
 */
class TableLayout<T> private constructor(private val cells: Map<ExportColumn, (T) -> ExportCell>) {

    val columns: List<ExportColumn> = cells.keys.toList()
    private val inOrder = cells.values.toList()

    fun row(item: T): List<ExportCell> = inOrder.map { it(item) }

    /** The same table with only these columns. */
    fun only(columns: Collection<ExportColumn>): TableLayout<T> = TableLayout(cells.filterKeys { it in columns })

    class Builder<T> {
        private val cells = LinkedHashMap<ExportColumn, (T) -> ExportCell>()

        fun column(name: ExportColumn, cell: (T) -> ExportCell) {
            check(cells.put(name, cell) == null) { "$name is there twice" }
        }

        fun build() = TableLayout(cells)
    }

    companion object {
        fun <T> of(columns: Builder<T>.() -> Unit): TableLayout<T> = Builder<T>().apply(columns).build()
    }
}
