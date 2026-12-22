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

    /** Used by older builds for transfers; kept so existing rows resolve. */
    const val LEGACY_DEFAULT = "default"

    val ids = setOf(TRANSFER, SETTLEMENT, ADJUSTMENT_INCOME, ADJUSTMENT_EXPENSE, LEGACY_DEFAULT)

    fun all(): List<Category> = listOf(
        Category(id = TRANSFER, name = "Transfer", icon = "🔁", color = "#607D8B", type = TransactionType.TRANSFER, isDefault = true),
        Category(id = SETTLEMENT, name = "Debt settlement", icon = "🤝", color = "#795548", type = TransactionType.TRANSFER, isDefault = true),
        Category(id = ADJUSTMENT_INCOME, name = "Balance adjustment", icon = "⚖️", color = "#9E9E9E", type = TransactionType.INCOME, isDefault = true),
        Category(id = ADJUSTMENT_EXPENSE, name = "Balance adjustment", icon = "⚖️", color = "#9E9E9E", type = TransactionType.EXPENSE, isDefault = true),
        Category(id = LEGACY_DEFAULT, name = "Transfer", icon = "🔁", color = "#607D8B", type = TransactionType.TRANSFER, isDefault = true)
    )
}
