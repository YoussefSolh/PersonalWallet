package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import org.junit.Assert.assertThrows
import org.junit.Test
import java.math.BigDecimal

class BackupFormatTest {

    private fun transfer(id: String, amount: String, from: String, to: String) = Transaction(
        id = id, amount = BigDecimal(amount), type = TransactionType.TRANSFER, description = "",
        categoryId = "system_transfer", fromWalletId = from, toWalletId = to
    )

    private val backup = BackupData(
        wallets = listOf(
            Wallet(id = "usd", name = "Bank", balance = BigDecimal("10.50")),
            Wallet(id = "lbp", name = "Cash", balance = BigDecimal("5"), currency = "LBP", currencySymbol = "LL")
        ),
        transactions = listOf(
            transfer("t1", "100.00", "usd", "lbp").copy(isDebt = true, debtSettled = true, relatedTransactionId = "t2"),
            transfer("t2", "8950000.00", "lbp", "usd").copy(destinationAmount = BigDecimal("99.00")),
            transfer("t3", "5.00", "usd", "deleted"),
            Transaction(
                id = "e", amount = BigDecimal("3.00"), type = TransactionType.EXPENSE, description = "Tea",
                categoryId = "tea", fromWalletId = "usd", toWalletId = null
            )
        ),
        categories = listOf(
            Category(id = "tea", name = "Tea", icon = "T", color = "#000000", type = TransactionType.EXPENSE, isCustom = true),
            Category(id = "food", name = "Food", icon = "F", color = "#000000", type = TransactionType.EXPENSE, isDefault = true)
        ),
        currencies = listOf(
            Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true),
            Currency(code = "LBP", name = "Pound", symbol = "LL", exchangeRateToDefault = BigDecimal("89500"))
        )
    )

    @Test
    fun `a backup survives being written and read`() {
        assertThat(BackupFormat.decode(BackupFormat.encode(backup))).isEqualTo(backup)
    }

    @Test
    fun `the version is always in the file`() {
        assertThat(BackupFormat.encode(backup)).contains("\"version\": \"${BackupData.CURRENT_VERSION}\"")
    }

    @Test
    fun `a file without a version is from this format or older`() {
        val decoded = BackupFormat.decode("""{"wallets": [], "transactions": [], "categories": []}""")
        assertThat(decoded.version).isEqualTo(BackupData.CURRENT_VERSION)
        assertThat(decoded.currencies).isEmpty()
    }

    @Test
    fun `a newer format is refused for its version, whatever it looks like inside`() {
        val error = assertThrows(DomainException::class.java) { BackupFormat.decode("""{"version": "3", "accounts": {}}""") }
        assertThat(error.error).isEqualTo(DomainError.BACKUP_FROM_NEWER_VERSION)
    }

    @Test
    fun `old transfers get the amount they credited`() {
        val credited = backup.withDestinationAmounts(emptyList()).transactions.associate { it.id to it.destinationAmount }

        assertThat(credited["t1"]).isEqualTo(BigDecimal("8950000.00"))
        assertThat(credited["t2"]).isEqualTo(BigDecimal("99.00")) // already known
        assertThat(credited["t3"]).isEqualTo(BigDecimal("5.00")) // one wallet is gone
        assertThat(credited["e"]).isNull()
    }

    @Test
    fun `the oldest backups convert at the device's rates`() {
        val device = listOf(
            Currency(code = "USD", name = "", symbol = "", isDefault = true),
            Currency(code = "LBP", name = "", symbol = "", exchangeRateToDefault = BigDecimal("1500"))
        )
        val upgraded = backup.copy(currencies = emptyList()).withDestinationAmounts(device)
        assertThat(upgraded.transactions.first().destinationAmount).isEqualTo(BigDecimal("150000.00"))
    }

    @Test
    fun `fresh ids keep every reference and leave built-in categories alone`() {
        var next = 0
        val fresh = backup.withFreshIds { "new${next++}" }

        val (usd, lbp) = fresh.wallets.map { it.id }
        val (t1, t2, t3, expense) = fresh.transactions
        assertThat(t1.fromWalletId to t1.toWalletId).isEqualTo(usd to lbp)
        assertThat(t1.relatedTransactionId).isEqualTo(t2.id)
        assertThat(t3.toWalletId).isEqualTo("deleted")
        assertThat(expense.categoryId).isEqualTo(fresh.categories[0].id)
        assertThat(fresh.categories.map { it.id }.last()).isEqualTo("food")
        val oldIds = backup.wallets.map { it.id } + backup.transactions.map { it.id } + "tea"
        assertThat(fresh.wallets.map { it.id } + fresh.transactions.map { it.id }).containsNoneIn(oldIds)
    }
}
