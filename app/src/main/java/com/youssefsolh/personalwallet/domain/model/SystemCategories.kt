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

    /** Used by older builds for transfers; kept so existing rows resolve. */
    const val LEGACY_DEFAULT = "default"

    /** Money moved between two wallets, and nothing more. */
    val plainTransferIds = setOf(TRANSFER, LEGACY_DEFAULT)

    /** Transactions that belong to a debt with a person, and change only together with it. */
    val personDebtIds = setOf(DEBT_LENT, DEBT_BORROWED, DEBT_REPAID_TO_ME, DEBT_REPAID_BY_ME)

    /** Recorded as income or expense because a balance changed, though nothing was earned or spent. */
    val notInReports = personDebtIds + ADJUSTMENT_INCOME + ADJUSTMENT_EXPENSE

    val ids = setOf(TRANSFER, SETTLEMENT, ADJUSTMENT_INCOME, ADJUSTMENT_EXPENSE, LEGACY_DEFAULT) + personDebtIds

    fun all(): List<Category> = listOf(
        Category(id = DEBT_LENT, name = "Money lent", icon = "🤝", color = "#795548", type = TransactionType.EXPENSE, isDefault = true),
        Category(id = DEBT_BORROWED, name = "Money borrowed", icon = "🤝", color = "#795548", type = TransactionType.INCOME, isDefault = true),
        Category(id = DEBT_REPAID_TO_ME, name = "Debt paid back to you", icon = "🤝", color = "#795548", type = TransactionType.INCOME, isDefault = true),
        Category(id = DEBT_REPAID_BY_ME, name = "Debt you paid back", icon = "🤝", color = "#795548", type = TransactionType.EXPENSE, isDefault = true),
        Category(id = TRANSFER, name = "Transfer", icon = "🔁", color = "#607D8B", type = TransactionType.TRANSFER, isDefault = true),
        Category(id = SETTLEMENT, name = "Debt settlement", icon = "🤝", color = "#795548", type = TransactionType.TRANSFER, isDefault = true),
        Category(id = ADJUSTMENT_INCOME, name = "Balance adjustment", icon = "⚖️", color = "#9E9E9E", type = TransactionType.INCOME, isDefault = true),
        Category(id = ADJUSTMENT_EXPENSE, name = "Balance adjustment", icon = "⚖️", color = "#9E9E9E", type = TransactionType.EXPENSE, isDefault = true),
        Category(id = LEGACY_DEFAULT, name = "Transfer", icon = "🔁", color = "#607D8B", type = TransactionType.TRANSFER, isDefault = true)
    )
}
