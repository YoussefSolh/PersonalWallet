package com.youssefsolh.personalwallet.screenshot

import com.youssefsolh.personalwallet.domain.model.ListedTransaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.usecase.DeletedEntry
import com.youssefsolh.personalwallet.presentation.deleted.DeletedUiState
import java.math.BigDecimal

/** Some transactions of [HomeSamples] that were deleted on several days. */
object DeletedSamples {
    private val transfer = HomeSamples.listed("saved")

    /** What the transfer of [HomeSamples] cost. */
    val fee = ListedTransaction(
        item = transfer.item.copy(
            transaction = transfer.item.transaction.copy(
                id = "fee", type = TransactionType.EXPENSE, amount = BigDecimal("1.50"), categoryId = "expense_other",
                toWalletId = null, relatedTransactionId = "saved"
            ),
            category = HomeSamples.categories.first { it.id == "expense_other" },
            otherWalletName = null
        ),
        fromWalletName = transfer.fromWalletName
    )

    val page = DeletedUiState(
        entries = listOf(
            DeletedEntry(HomeSamples.listed("shop"), daysLeft = 30),
            DeletedEntry(transfer, daysLeft = 30, fee = fee),
            DeletedEntry(HomeSamples.listed("dinner"), daysLeft = 24),
            DeletedEntry(HomeSamples.listed("salary"), daysLeft = 24),
            DeletedEntry(HomeSamples.listed("concert"), daysLeft = 1)
        ),
        lostIds = listOf("a", "b", "c"),
        today = SampleData.NOW,
        isLoading = false
    )

    val chosen = page.copy(chosen = setOf("shop", "saved"))
}
