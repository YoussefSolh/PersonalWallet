package com.youssefsolh.personalwallet.data.repository

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.exporting.CsvStyle
import com.youssefsolh.personalwallet.domain.exporting.ExportCell
import com.youssefsolh.personalwallet.domain.exporting.ExportChoice
import com.youssefsolh.personalwallet.domain.exporting.ExportColumn
import com.youssefsolh.personalwallet.domain.exporting.ExportTable
import com.youssefsolh.personalwallet.domain.exporting.ExportTarget
import com.youssefsolh.personalwallet.domain.exporting.PlainWords
import com.youssefsolh.personalwallet.domain.left.PayDay
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.pdf.PdfChoice
import com.youssefsolh.personalwallet.domain.pdf.PdfReportTarget
import com.youssefsolh.personalwallet.domain.pdf.PdfSummary
import com.youssefsolh.personalwallet.domain.pdf.PdfTransaction
import com.youssefsolh.personalwallet.domain.usecase.Sharing
import com.youssefsolh.personalwallet.domain.util.BackupFormat
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import com.youssefsolh.personalwallet.testutil.AppWithoutScreens
import java.math.BigDecimal
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Somebody else has paid, so the user's part of the bill is in no wallet. It is in euros here, while the default currency and the
 * only wallet are in dollars: whoever takes the currency from a wallet, or falls back to the default one, gets another number.
 */
@RunWith(RobolectricTestRunner::class)
class ExpenseWithoutWalletTest {

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var app: AppWithoutScreens
    private val now = System.currentTimeMillis()
    private val period = ReportBuckets.Range(now - 1_000, now + 1_000)
    private val dinner = Transaction(
        id = "dinner", amount = BigDecimal("15.00"), type = TransactionType.EXPENSE, description = "Dinner", categoryId = "expense_food", fromWalletId = null,
        toWalletId = null, timestamp = now, createdAt = now, updatedAt = now, originalCurrency = "EUR", sharedTotal = BigDecimal("60.00")
    )

    @Before
    fun open() = runBlocking<Unit> {
        app = AppWithoutScreens(folder.newFolder())
        app.currencies.insertCurrency(Currency("USD", "US Dollar", "$", isDefault = true))
        app.currencies.insertCurrency(Currency("EUR", "Euro", "€", BigDecimal("0.50")))
        app.wallets.insertWallet(Wallet("w", "Cash", BigDecimal("100.00"), openingBalance = BigDecimal("100.00")))
        val stamped = app.balances.withCurrencyStamp(dinner)
        assertThat(listOf(stamped.originalCurrency, stamped.amountInDefaultCurrency)).containsExactly("EUR", BigDecimal("30.00"))
        app.transactions.insertTransaction(stamped)
    }

    @After
    fun close() = app.close()

    private fun assertWorth(what: String, amount: BigDecimal?, expected: String) =
        assertWithMessage(what).that(amount).isEquivalentAccordingToCompareTo(BigDecimal(expected))

    @Test
    fun `it is spent in its own currency, and in no wallet`() = runBlocking<Unit> {
        val list = app.listTransactions(TransactionFilter()).first()
        assertThat(list.rows.single().item.unit.symbol).isEqualTo("€")
        assertWorth("The day", list.days.single().total, "-30")
        assertThat(app.listTransactions(TransactionFilter(text = "dinner")).first().rows).hasSize(1)
        assertThat(app.listTransactions(TransactionFilter(walletId = "w")).first().rows).isEmpty()
        assertWorth("Sum", app.sumTransactions(TransactionFilter()).first().moneyOut, "30")

        val report = app.report(period.start, period.end).getOrThrow()
        assertWorth("Report", report.totalExpense, "30")
        assertThat(report.withoutRate).isEmpty()
        app.saveBudget(Budget("b", "expense_food", BigDecimal("100"), "USD"), now).getOrThrow()
        assertWorth("Budget", app.budgetStatus(now).getOrThrow().budgets.single().spent, "30")
        assertThat(app.checkBalances().getOrThrow()).isEmpty()
        assertThat(app.compare.observe("w", now).first()!!.openCount).isEqualTo(0)
    }

    /** What somebody else has paid is spent, and no money has left. Only a budget knows of it. */
    @Test
    fun `until pay day it takes from a budget and from no wallet`() = runBlocking<Unit> {
        app.payDaySettings.setPayDay(PayDay.EveryWeeks(weeks = 1, countedFrom = LocalDays.number(now)))
        app.saveBudget(Budget("b", "expense_food", BigDecimal("100"), "USD"), now).getOrThrow()
        val with = app.observeLeft { now }.first().left!!
        assertWorth("Money", with.money, "100")
        assertThat(with.planned).isEmpty()

        app.sql("UPDATE transactions SET categoryId = 'expense_health'")
        val without = app.observeLeft { now }.first().left!!
        assertWorth("Money", without.money, "100")
        assertWorth("Kept for the budget", without.reserved - with.reserved, "30")

        // Dated after today it is not a payment to come either
        app.sql("UPDATE transactions SET timestamp = ?", now + 24L * 60 * 60 * 1000)
        assertThat(app.observeLeft { now }.first().left!!.planned).isEmpty()
        assertWorth("Money", app.observeLeft { now }.first().left!!.money, "100")
    }

    @Test
    fun `the average of the forecast has it, and the money of today does not`() = runBlocking<Unit> {
        val day = 24L * 60 * 60 * 1000
        app.sql("UPDATE transactions SET timestamp = ?", now - 40 * day)
        // The month in which somebody began does not count, so there has to be one before
        app.transactions.insertTransaction(dinner.copy(id = "first", timestamp = now - 100 * day))
        val forecast = app.observeForecast { now }.first()
        assertWorth("Money", forecast.balance, "100")
        val estimate = forecast.estimate!!
        val months = Math.round((estimate.end - estimate.start).toDouble() / (30.4 * day))
        assertThat((estimate.perMonth * BigDecimal(months) - BigDecimal("30")).abs()).isLessThan(BigDecimal("0.05"))
    }

    @Test
    fun `changing and deleting it changes no balance`() = runBlocking<Unit> {
        fun assertUntouched(what: String) = runBlocking {
            assertWorth(what, app.wallets.getWalletById("w")!!.balance, "100")
            assertThat(app.checkBalances().getOrThrow()).isEmpty()
        }
        // Whoever does not know about the debt that belongs to it may not do either
        for (refused in listOf(app.deleteTransaction(dinner), app.updateTransaction(dinner, dinner.copy(amount = BigDecimal("20.00"))))) {
            assertThat((refused.exceptionOrNull() as DomainException).error).isEqualTo(DomainError.EXPENSE_IS_SHARED)
        }

        val saved = app.sharedExpense.save(dinner, dinner.copy(amount = BigDecimal("20.00")), Sharing.PaidBy("Sam")).getOrThrow()
        assertThat(saved.expense.originalCurrency).isEqualTo("EUR")
        assertWorth("Worth in dollars", saved.expense.amountInDefaultCurrency, "40")
        assertThat(saved.debts.single().debt.run { listOf(direction, amount, currency) })
            .containsExactly(DebtDirection.BORROWED, BigDecimal("20.00"), "EUR").inOrder()
        assertUntouched("After a change")

        val deleted = app.sharedExpense.delete(saved.expense).getOrThrow()!!
        assertThat(app.debts.getAll().first()).isEmpty()
        assertUntouched("After deleting it")
        app.sharedExpense.undoDelete(deleted).getOrThrow()
        assertThat(app.transactions.getTransactionById("dinner")!!.originalCurrency).isEqualTo("EUR")
        assertThat(app.debts.getOfExpense("dinner")).hasSize(1)
        assertUntouched("After bringing it back")

        app.sharedExpense.delete(saved.expense).getOrThrow()
        app.maintenance.clearDeleted(System.currentTimeMillis() + 31L * 24 * 60 * 60 * 1000)
        assertThat(app.rows("SELECT id FROM transactions") + app.rows("SELECT id FROM person_debts")).isEmpty()
    }

    @Test
    fun `a backup brings it back as it was`() = runBlocking<Unit> {
        app.backups.restoreBackup(BackupFormat.decode(BackupFormat.encode(app.backups.createBackup().getOrThrow()))).getOrThrow()
        val restored = app.transactions.getAllTransactions().first().single()
        assertThat(listOf(restored.originalCurrency, restored.fromWalletId, restored.sharedTotal)).containsExactly("EUR", null, BigDecimal("60.00")).inOrder()
        assertThat(app.checkBalances().getOrThrow()).isEmpty()
    }

    @Test
    fun `the export and the report on paper have it, unless they are about some wallets`() = runBlocking<Unit> {
        suspend fun exported(choice: ExportChoice): List<Map<String, ExportCell>> {
            val rows = ArrayList<Map<String, ExportCell>>()
            val target = object : ExportTarget {
                override suspend fun addTable(name: String, headings: List<String>, write: suspend (addRow: (List<ExportCell>) -> Unit) -> Unit) =
                    write { if (name == ExportTable.TRANSACTIONS.name) rows += headings.zip(it).toMap() }
                override suspend fun addText(name: String, text: String) = Unit
                override suspend fun addPicture(folder: String, name: String, picture: ByteArray) = Unit
            }
            app.exportEverything(choice, PlainWords, CsvStyle.WITH_POINT, target)
            return rows
        }
        val row = exported(ExportChoice()).single()
        assertThat(row[ExportColumn.WALLET.name]).isEqualTo(ExportCell.Empty)
        assertThat(row[ExportColumn.CURRENCY.name]).isEqualTo(ExportCell.Text("EUR"))
        assertWorth("Export", (row[ExportColumn.AMOUNT.name] as ExportCell.Number).value, "-15")
        assertThat(exported(ExportChoice(walletIds = setOf("w")))).isEmpty()

        suspend fun paper(walletIds: Set<String>?): Pair<PdfSummary, List<PdfTransaction>> {
            lateinit var begun: PdfSummary
            val rows = ArrayList<PdfTransaction>()
            val target = object : PdfReportTarget {
                override fun begin(summary: PdfSummary) { begun = summary }
                override fun add(transactions: List<PdfTransaction>) { rows += transactions }
            }
            app.writePdfReport(PdfChoice(period, null, walletIds, withTransactions = true), PlainWords, target, now)
            return begun to rows
        }
        val (summary, rows) = paper(null)
        assertThat(summary.transactionCount).isEqualTo(1)
        assertWorth("Spent on paper", summary.report.totalExpense, "30")
        val change = rows.single().changes.single()
        assertThat(listOf(change.wallet, change.amount, change.unit.symbol)).containsExactly("", BigDecimal("-15.00"), "€").inOrder()
        val (ofWallet, none) = paper(setOf("w"))
        assertThat(ofWallet.transactionCount).isEqualTo(0)
        assertThat(none).isEmpty()
    }
}
