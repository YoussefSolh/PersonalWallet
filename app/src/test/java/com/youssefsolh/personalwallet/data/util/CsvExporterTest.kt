package com.youssefsolh.personalwallet.data.util

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.exporting.ExportExample
import com.youssefsolh.personalwallet.data.exporting.Spreadsheet
import com.youssefsolh.personalwallet.domain.model.TransactionWithCategory
import com.youssefsolh.personalwallet.presentation.exporting.TranslatedExportWords
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.startFileProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.math.BigDecimal
import java.util.Locale

/** The CSV file of one wallet, from its menu. */
@RunWith(RobolectricTestRunner::class)
class CsvExporterTest {

    @get:Rule
    val time = FixedTime(locale = Locale.US)

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val app = ExportExample(context, time)

    @Before
    fun setUp() {
        startFileProvider(context)
        runBlocking { app.fill() }
    }

    @After
    fun tearDown() {
        app.close()
        File(context.cacheDir, "exports").deleteRecursively()
    }

    /** What the screen of the wallet hands over: its list, the newest first. */
    private suspend fun rowsOf(walletId: String): List<TransactionWithCategory> {
        val categories = app.categories.getAllCategoriesIncludingDeleted().first().associateBy { it.id }
        val wallet = checkNotNull(app.wallets.getWalletById(walletId))
        return app.transactions.getTransactionsByWallet(walletId).first()
            .map { TransactionWithCategory(it, categories[it.categoryId], walletId, wallet.unit) }
    }

    private suspend fun export(walletId: String, detailed: Boolean): Pair<String, String> {
        val wallet = checkNotNull(app.wallets.getWalletById(walletId))
        val address = app.walletExporter(TranslatedExportWords(context)).export(rowsOf(walletId), wallet.name, detailed).getOrThrow()
        val file = File(context.cacheDir, "exports").walk().single { it.isFile }
        assertThat(address.lastPathSegment).isEqualTo(file.name)
        return (file.name to file.readText()).also { file.delete() }
    }

    private fun table(text: String) = Spreadsheet("the wallet's file", text, separator = ',', decimalSign = '.')

    @Test
    fun `the short table has one row for each transaction, the newest first`() = runBlocking<Unit> {
        val (name, text) = export("cash2", detailed = false)
        assertThat(name).matches("transactions_Cash_\\d{8}_\\d{6}\\.csv")
        val table = table(text)
        assertThat(table.headings).containsExactly("Date", "Type", "Wallet", "Amount", "Currency", "Category", "Subcategory", "Description", "Tags").inOrder()
        // The first one settles a debt between the wallets, today
        assertThat(table.rows.first().values.drop(1)).containsExactly("Transfer", "Cash (EUR)", "-10.00", "EUR", "Debt settlement", "", "", "").inOrder()
        assertThat(table.rows.drop(1).map { it.values.toList() }).containsExactly(
            listOf("2026-02-14", "Debt", "Cash (EUR)", "20.50", "EUR", "Debt paid back to you", "", "Sam: Concert, \"front row\"", ""),
            listOf("2025-12-02", "Transfer", "Cash (EUR)", "10.00", "EUR", "Debt, settled", "", "", ""),
            listOf("2025-12-01", "Transfer", "Cash (EUR)", "24.00", "EUR", "Debt", "", "Until Friday", ""),
            listOf("2025-09-01", "Expense", "Cash (EUR)", "-9.99", "EUR", "Cigars", "", "A category that was deleted later", "Holiday 2027, '=1+1")
        ).inOrder()
    }

    @Test
    fun `the detailed table has the columns of the one with everything, and the id`() = runBlocking<Unit> {
        val (name, text) = export("osaka", detailed = true)
        assertThat(name).matches("transactions_detailed_大阪_Trip_\\d{8}_\\d{6}\\.csv")
        val table = table(text)
        assertThat(table.headings).containsExactly(
            "Date", "Time", "Type", "Wallet", "Amount", "Currency", "Category", "Subcategory", "Description", "Other wallet", "Amount in other wallet",
            "Currency of other wallet", "Amount in default currency", "Default currency", "Note on the part", "Tags", "Transaction code"
        ).inOrder()
        // Money coming in is positive, and an incoming transfer has the credited amount
        assertThat(table.rows.last().values.toList()).containsExactly(
            "2025-06-30", "17:45:00", "Transfer", "大阪 Trip", "41230", "JPY", "Transfer", "", "旅行 🍜", "Bank; \"old\", main", "-250.00", "EUR", "312.50", "USD", "", "Holiday 2027", "t06"
        ).inOrder()
    }

    @Test
    fun `its amounts add up to what changed in the wallet`() = runBlocking<Unit> {
        for (wallet in app.allWallets()) {
            for (detailed in listOf(true, false)) {
                val table = table(export(wallet.id, detailed).second)
                val sum = table.rows.fold(BigDecimal.ZERO) { sum, row -> sum + table.number(row, "Amount") }
                assertThat(wallet.openingBalance + sum).isEquivalentAccordingToCompareTo(wallet.balance)
            }
        }
    }

    @Test
    fun `the columns have their names in the language of the app`() = runBlocking<Unit> {
        RuntimeEnvironment.setQualifiers("+ru")
        // Russians write 12,50, so the columns are separated by something else
        val table = Spreadsheet("the wallet's file", export("points", detailed = false).second, separator = ';', decimalSign = ',')
        assertThat(table.headings).containsExactly("Дата", "Тип", "Кошелёк", "Сумма", "Валюта", "Категория", "Подкатегория", "Описание", "Метки").inOrder()
        assertThat(table.rows.map { it["Тип"] }.toSet()).containsExactly("Доход", "Расход")
    }
}
