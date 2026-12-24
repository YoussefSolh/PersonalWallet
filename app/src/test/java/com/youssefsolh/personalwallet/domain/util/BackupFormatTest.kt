package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import kotlinx.serialization.json.Json
import org.junit.Assert.assertThrows
import org.junit.Test
import java.math.BigDecimal

class BackupFormatTest {

    private val indenting = Json {
        prettyPrint = true
        encodeDefaults = true
    }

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
        assertThat(BackupFormat.encode(backup)).contains("\"version\":\"${BackupData.CURRENT_VERSION}\"")
    }

    @Test
    fun `the file takes up no more room than it needs, and older files with indents are still read`() {
        assertThat(BackupFormat.encode(backup)).doesNotContain("\n")

        val indented = indenting.encodeToString(BackupData.serializer(), backup)
        assertThat(indented).contains("\n        ")
        assertThat(BackupFormat.decode(indented)).isEqualTo(backup)
    }

    @Test
    fun `a file from the first version of the app is read`() {
        val decoded = BackupFormat.decodeFile(
            """
            {
                "wallets": [
                    {
                        "id": "4a3c5c3e-0b1d-4f0e-9a51-6d2f6f0f5d11",
                        "name": "Cash",
                        "balance": "1234.5600000000001",
                        "createdAt": 1764240000000,
                        "updatedAt": 1764240000000
                    }
                ],
                "transactions": [
                    {
                        "id": "9f1b2d9e-7c55-4d5b-8a10-0d4e3f1a2b3c",
                        "amount": "12.5",
                        "type": "EXPENSE",
                        "description": "Lunch",
                        "categoryId": "expense_food",
                        "fromWalletId": "4a3c5c3e-0b1d-4f0e-9a51-6d2f6f0f5d11",
                        "toWalletId": null,
                        "timestamp": 1764244800000
                    }
                ],
                "categories": [],
                "timestamp": 1764250000000
            }
            """.trimIndent()
        )
        assertThat(decoded.wallets.single().balance).isEqualTo(BigDecimal("1234.5600000000001"))
        assertThat(decoded.transactions.single().amount).isEqualTo(BigDecimal("12.5"))
        assertThat(decoded.timestamp).isEqualTo(1_764_250_000_000L)
    }

    @Test
    fun `a file without a version is of the first format, not of today's`() {
        val decoded = BackupFormat.decode("""{"wallets": [], "transactions": [], "categories": []}""")
        assertThat(BackupData.majorVersion(decoded.version)).isEqualTo(1)
        assertThat(decoded.currencies).isEmpty()
    }

    @Test
    fun `a newer format is refused for its version, whatever it looks like inside`() {
        val error = assertThrows(DomainException::class.java) { BackupFormat.decode("""{"version": "99", "accounts": {}}""") }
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
    fun `what arrived in another currency is left open where no rate is known`() {
        val upgraded = backup.copy(currencies = emptyList()).withDestinationAmounts(deviceCurrencies = emptyList())
        val credited = upgraded.transactions.associate { it.id to it.destinationAmount }
        assertThat(credited["t1"]).isEqualTo(BigDecimal.ZERO)
        // Of a wallet that is gone nobody knows the currency. Most transfers stay in one
        assertThat(credited["t3"]).isEqualTo(BigDecimal("5.00"))
    }

    @Test
    fun `transactions of the first format are in the currency of their wallet`() {
        val income = backup.transactions.last().copy(id = "i", type = TransactionType.INCOME, fromWalletId = null, toWalletId = "lbp")
        val first = backup.copy(transactions = backup.transactions + income, version = BackupData.FIRST_VERSION)

        val upgraded = first.withTransactionCurrencies().transactions.associateBy { it.id }
        assertThat(upgraded.mapValues { it.value.originalCurrency })
            .containsExactly("t1", "USD", "t2", "LBP", "t3", "USD", "e", "USD", "i", "LBP")
        assertThat(upgraded.getValue("e").amountInDefaultCurrency).isEqualTo(BigDecimal("3.00"))
        // What pounds were worth is not known, so they are not taken for dollars
        assertThat(upgraded.getValue("i").amountInDefaultCurrency.signum()).isEqualTo(0)
        assertThat(upgraded.getValue("i").exchangeRate.signum()).isEqualTo(0)
        // Later formats have it themselves
        assertThat(backup.withTransactionCurrencies()).isEqualTo(backup)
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

    @Test
    fun `budgets and recurring transactions survive, and follow their wallets and categories to new ids`() {
        val rule = RecurringTransaction(
            id = "r", amount = BigDecimal("5.00"), type = TransactionType.EXPENSE, description = "Tea", categoryId = "tea",
            fromWalletId = backup.wallets.first().id, toWalletId = null, frequency = RecurrenceFrequency.WEEKLY, startDate = 1L
        )
        val full = backup.copy(
            budgets = listOf(Budget(id = "b", categoryId = "tea", amount = BigDecimal("20.00"), currency = "USD")),
            recurring = listOf(rule),
            personDebts = listOf(
                PersonDebt(
                    id = "d", person = "Sam", direction = DebtDirection.LENT, amount = BigDecimal("9.00"), currency = "USD",
                    date = 1L, transactionId = backup.transactions.first().id
                )
            ),
            debtPayments = listOf(DebtPayment(id = "p", debtId = "d", amount = BigDecimal("4.00"), date = 2L))
        )
        assertThat(BackupFormat.decode(BackupFormat.encode(full))).isEqualTo(full)

        var next = 0
        val fresh = full.withFreshIds { "new${next++}" }
        assertThat(fresh.budgets.single().categoryId).isEqualTo(fresh.categories.first().id)
        assertThat(fresh.recurring.single().categoryId).isEqualTo(fresh.categories.first().id)
        assertThat(fresh.personDebts.single().transactionId).isEqualTo(fresh.transactions.first().id)
        assertThat(fresh.debtPayments.single().debtId).isEqualTo(fresh.personDebts.single().id)
        assertThat(fresh.recurring.single().fromWalletId).isEqualTo(fresh.wallets.first().id)
    }

    @Test
    fun `a file that is not a backup is recognised`() {
        for (text in listOf("", "hello", "[1, 2]", """{"a": 1}""", "{", """{"version": {}, "wallets": []}""")) {
            val error = assertThrows(DomainException::class.java) { BackupFormat.decodeFile(text) }
            assertThat(error.error).isEqualTo(DomainError.NOT_A_BACKUP_FILE)
        }
        val newer = assertThrows(DomainException::class.java) { BackupFormat.decodeFile("""{"version": "99"}""") }
        assertThat(newer.error).isEqualTo(DomainError.BACKUP_FROM_NEWER_VERSION)
        assertThat(BackupFormat.decodeFile("\uFEFF" + BackupFormat.encode(backup))).isEqualTo(backup)
    }

    @Test
    fun `an unreadable file is not quoted in the error, which ends up in the log`() {
        val error = assertThrows(DomainException::class.java) {
            BackupFormat.decode("""{"wallets": [{"name": "Secret savings"}], "transactions": 1}""")
        }
        assertThat(generateSequence<Throwable>(error) { it.cause }.joinToString { it.message.orEmpty() })
            .doesNotContain("Secret")
    }
}
