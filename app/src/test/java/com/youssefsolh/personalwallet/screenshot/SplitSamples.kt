package com.youssefsolh.personalwallet.screenshot

import com.youssefsolh.personalwallet.domain.model.ListedTransaction
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionPart
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.TransactionWithCategory
import com.youssefsolh.personalwallet.presentation.entry.PartInput
import com.youssefsolh.personalwallet.presentation.entry.checkParts
import com.youssefsolh.personalwallet.presentation.viewmodel.ByHand
import java.math.BigDecimal

/** A receipt with things from several categories, on the form, in a list and by itself. */
object SplitSamples {

    val form = EntrySampleData.withSuggestions.copy(
        amount = "55",
        description = "Market hall",
        byHand = ByHand(amount = true, description = true, category = true),
        parts = listOf(
            PartInput("expense_groceries", "40"),
            PartInput("expense_home", "9.50", "Soap and sponges"),
            PartInput("expense_gifts", amount = null)
        )
    )

    val withProblems = form.copy(parts = form.parts.take(2) + PartInput(amount = "3")).checkParts()

    private val categories = EntrySampleData.expense.associateBy { it.id }

    private val receipt = Transaction(
        id = "receipt", amount = BigDecimal("55.00"), type = TransactionType.EXPENSE, description = "Market hall",
        categoryId = "expense_groceries", fromWalletId = "w1", toWalletId = null, timestamp = SampleData.NOW,
        parts = listOf(
            TransactionPart("expense_groceries", BigDecimal("40.00")),
            TransactionPart("expense_home", BigDecimal("9.50"), "Soap and sponges"),
            TransactionPart("expense_gifts", BigDecimal("5.50"))
        )
    )

    private fun row(transaction: Transaction) = ListedTransaction(
        item = TransactionWithCategory(
            transaction = transaction, category = categories[transaction.categoryId], currentWalletId = "w1",
            unit = SampleData.wallets.first { it.id == "w1" }.unit, partCategories = transaction.parts.map { categories[it.categoryId] }
        ),
        fromWalletName = "Everyday account"
    )

    val listed = row(receipt)
    val withoutDescription = row(receipt.copy(description = ""))

    /** In a list that is only about the household. */
    val partly = row(receipt).copy(countedAmount = BigDecimal("9.50"))
}
