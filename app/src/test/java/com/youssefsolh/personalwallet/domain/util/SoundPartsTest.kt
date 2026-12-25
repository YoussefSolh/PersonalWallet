package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionPart
import com.youssefsolh.personalwallet.domain.model.TransactionType
import org.junit.Test
import java.math.BigDecimal

/** What a restore makes of split transactions in a file, which can say anything. */
class SoundPartsTest {

    private val receipt = Transaction(
        id = "t", amount = BigDecimal("55.00"), type = TransactionType.EXPENSE, description = "Market", categoryId = "food",
        fromWalletId = "w", toWalletId = null, timestamp = 1, createdAt = 1, updatedAt = 1,
        parts = listOf(TransactionPart("food", BigDecimal("40.00")), TransactionPart("home", BigDecimal("15.00"), "Soap"))
    )

    private fun backup(vararg transactions: Transaction) =
        BackupData(wallets = emptyList(), transactions = transactions.toList(), categories = emptyList())

    private fun afterRepair(transaction: Transaction) = backup(transaction).withSoundParts().transactions.single()

    @Test
    fun `sound parts stay, others go and leave the transaction as it is`() {
        assertThat(afterRepair(receipt)).isEqualTo(receipt)
        val unsound = listOf(
            receipt.copy(amount = BigDecimal("55.01")),
            receipt.copy(categoryId = "home"),
            receipt.copy(type = TransactionType.TRANSFER, toWalletId = "other"),
            receipt.copy(parts = receipt.parts.take(1)),
            receipt.copy(relatedTransactionId = "a transfer"),
            receipt.copy(parts = listOf(TransactionPart("food", BigDecimal("60.00")), TransactionPart("home", BigDecimal("-5.00")))),
            receipt.copy(parts = listOf(receipt.parts.first(), TransactionPart(SystemCategories.ADJUSTMENT_EXPENSE, BigDecimal("15.00")))),
            receipt.copy(parts = listOf(receipt.parts.first(), TransactionPart("x".repeat(1_000), BigDecimal("15.00")))),
            receipt.copy(amount = BigDecimal(101), parts = List(101) { TransactionPart("food", BigDecimal.ONE) })
        )
        for (transaction in unsound) assertThat(afterRepair(transaction)).isEqualTo(transaction.copy(parts = emptyList()))
    }

    @Test
    fun `parts follow their categories to new ids`() {
        val home = Category(id = "home", name = "Home", icon = "", color = "", type = TransactionType.EXPENSE)
        val moved = backup(receipt).copy(categories = listOf(home)).withFreshIds(newId = { "new" }).transactions.single()
        assertThat(moved.parts.map { it.categoryId }).containsExactly("food", "new").inOrder()
    }

    @Test
    fun `parts are in the file, and notes that are too long are cut`() {
        val long = receipt.copy(parts = receipt.parts.map { it.copy(description = "a".repeat(Limits.DESCRIPTION_LENGTH + 1)) })
        assertThat(BackupFormat.decode(BackupFormat.encode(backup(receipt))).transactions).containsExactly(receipt)
        val read = BackupFormat.decode(BackupFormat.encode(backup(long))).transactions.single()
        assertThat(read.parts.map { it.description.length }).containsExactly(Limits.DESCRIPTION_LENGTH, Limits.DESCRIPTION_LENGTH)
    }
}
