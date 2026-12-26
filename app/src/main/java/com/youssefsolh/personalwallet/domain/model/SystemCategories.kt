package com.youssefsolh.personalwallet.domain.model

/**
 * Category ids the app assigns itself. They are seeded as shared categories
 * (migration 7 to 8 and on database creation) so lists can always show a name,
 * and they are hidden from the category pickers.
 */
object SystemCategories {
    const val TRANSFER = "transfer"
    const val SETTLEMENT = "settlement"
    const val ADJUSTMENT_INCOME = "adjustment_income"
    const val ADJUSTMENT_EXPENSE = "adjustment_expense"

    // Money lent to and borrowed from people, and its repayment
    const val DEBT_LENT = "debt_lent"
    const val DEBT_BORROWED = "debt_borrowed"
    const val DEBT_REPAID_TO_ME = "debt_repaid_to_me"
    const val DEBT_REPAID_BY_ME = "debt_repaid_by_me"

    // Paid into a savings circle, and the pot that came out of it
    const val CIRCLE_PAID_IN = "circle_paid_in"
    const val CIRCLE_POT = "circle_pot"

    // The money of a loan, and paying it back. Its interest is spent, and in an ordinary category
    const val LOAN_RECEIVED = "loan_received"
    const val LOAN_REPAID = "loan_repaid"

    /** Used by older builds for transfers; kept so existing rows resolve. */
    const val LEGACY_DEFAULT = "default"

    /** Transactions that belong to a debt with a person, and change only together with it. */
    val personDebtIds = setOf(DEBT_LENT, DEBT_BORROWED, DEBT_REPAID_TO_ME, DEBT_REPAID_BY_ME)

    /** Transactions of a savings circle, which change only together with it. */
    val circleIds = setOf(CIRCLE_PAID_IN, CIRCLE_POT)

    /** Transactions of a loan, which change only together with it. */
    val loanIds = setOf(LOAN_RECEIVED, LOAN_REPAID)

    /** Transactions that belong to another record. Only that one may change or delete them. */
    val bookedElsewhereIds = personDebtIds + circleIds + loanIds

    /** Money moved between two wallets, and nothing more. */
    val plainTransferIds = setOf(TRANSFER, LEGACY_DEFAULT)

    /** Recorded as income or expense because a balance changed, though nothing was earned or spent. */
    val notInReports = bookedElsewhereIds + ADJUSTMENT_INCOME + ADJUSTMENT_EXPENSE

    val ids = setOf(TRANSFER, SETTLEMENT, ADJUSTMENT_INCOME, ADJUSTMENT_EXPENSE, LEGACY_DEFAULT) + bookedElsewhereIds

    fun all(): List<Category> = listOf(
        Category(id = DEBT_LENT, name = "Money lent", icon = "🤝", color = "#795548", type = TransactionType.EXPENSE, isDefault = true),
        Category(id = DEBT_BORROWED, name = "Money borrowed", icon = "🤝", color = "#795548", type = TransactionType.INCOME, isDefault = true),
        Category(id = DEBT_REPAID_TO_ME, name = "Debt paid back to you", icon = "🤝", color = "#795548", type = TransactionType.INCOME, isDefault = true),
        Category(id = DEBT_REPAID_BY_ME, name = "Debt you paid back", icon = "🤝", color = "#795548", type = TransactionType.EXPENSE, isDefault = true),
        Category(id = CIRCLE_PAID_IN, name = "Paid into a savings group", icon = "🤝", color = "#00897B", type = TransactionType.EXPENSE, isDefault = true),
        Category(id = CIRCLE_POT, name = "Received from a savings group", icon = "🤝", color = "#00897B", type = TransactionType.INCOME, isDefault = true),
        Category(id = LOAN_RECEIVED, name = "Loan received", icon = "🏦", color = "#424242", type = TransactionType.INCOME, isDefault = true),
        Category(id = LOAN_REPAID, name = "Loan paid back", icon = "🏦", color = "#424242", type = TransactionType.EXPENSE, isDefault = true),
        Category(id = TRANSFER, name = "Transfer", icon = "🔁", color = "#607D8B", type = TransactionType.TRANSFER, isDefault = true),
        Category(id = SETTLEMENT, name = "Debt settlement", icon = "🤝", color = "#795548", type = TransactionType.TRANSFER, isDefault = true),
        Category(id = ADJUSTMENT_INCOME, name = "Balance adjustment", icon = "⚖️", color = "#9E9E9E", type = TransactionType.INCOME, isDefault = true),
        Category(id = ADJUSTMENT_EXPENSE, name = "Balance adjustment", icon = "⚖️", color = "#9E9E9E", type = TransactionType.EXPENSE, isDefault = true),
        Category(id = LEGACY_DEFAULT, name = "Transfer", icon = "🔁", color = "#607D8B", type = TransactionType.TRANSFER, isDefault = true)
    )
}
