package com.youssefsolh.personalwallet.domain.exporting

/** The tables of the export, in the order they have in the file. */
enum class ExportTable {
    TRANSACTIONS, WALLETS, GOALS, BUDGETS, RECURRING, DEBTS, DEBT_PAYMENTS,
    CIRCLES, CIRCLE_SHARES, CIRCLE_PAYMENTS, LOANS, LOAN_PAYMENTS, BELONGINGS, BELONGING_VALUES,
    CATEGORIES, CURRENCIES;

    /** The others are there also when they are empty, so that nobody takes them for missing. Most people never have any of these. */
    val isOnlyForUsers: Boolean get() = this in CIRCLES..BELONGING_VALUES
}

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

    /** Only when a bill was shared with friends: what was paid for all of them. */
    SHARED_TOTAL,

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

    CHECKED_UNTIL,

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

    // Only when something is a subscription, has a trial, or costs something else than before
    IS_SUBSCRIPTION,
    TRIAL_UNTIL,
    PREVIOUS_PRICE,
    PRICE_SINCE,

    // Debts
    PERSON,
    PAID_BACK,
    STILL_OPEN,

    /** Only when something was set off: the same code in both halves. */
    SET_OFF,
    DUE_DATE,

    // Savings circles
    CIRCLE,
    CONTRIBUTION,
    ROUNDS,
    PAID_IN,
    RECEIVED,
    IS_ME,
    PLACE,
    IS_HALF,
    ROUND,

    // Loans
    LOAN,
    LENDER,
    BORROWED,
    OWED_AT_START,
    PAYMENT,
    NUMBER_OF_PAYMENTS,
    FIRST_PAYMENT,
    PRINCIPAL,
    INTEREST,
    PAID_EXTRA,
    IS_CORRECTION,

    // Belongings
    BELONGING,
    QUANTITY,
    UNIT,
    VALUE,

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
