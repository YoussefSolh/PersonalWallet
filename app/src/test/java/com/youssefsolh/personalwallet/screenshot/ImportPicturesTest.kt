package com.youssefsolh.personalwallet.screenshot

import com.youssefsolh.personalwallet.domain.importing.ImportSurroundings
import com.youssefsolh.personalwallet.domain.importing.FileReading
import com.youssefsolh.personalwallet.domain.importing.FileWallet
import com.youssefsolh.personalwallet.domain.importing.ImportChoices
import com.youssefsolh.personalwallet.domain.importing.ImportFailure
import com.youssefsolh.personalwallet.domain.importing.ImportPlanner
import com.youssefsolh.personalwallet.domain.importing.ImportSamples
import com.youssefsolh.personalwallet.domain.importing.ImportState
import com.youssefsolh.personalwallet.domain.importing.LastImport
import com.youssefsolh.personalwallet.domain.importing.OpenedFile
import com.youssefsolh.personalwallet.domain.importing.SavedEntry
import com.youssefsolh.personalwallet.domain.importing.SourceApp
import com.youssefsolh.personalwallet.domain.importing.UndoableImport
import com.youssefsolh.personalwallet.domain.importing.WalletChoice
import com.youssefsolh.personalwallet.domain.importing.WalletPlan
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.presentation.importing.ColumnsUiState
import com.youssefsolh.personalwallet.presentation.importing.ImportActions
import com.youssefsolh.personalwallet.presentation.importing.ImportContent
import com.youssefsolh.personalwallet.presentation.importing.ImportStep
import com.youssefsolh.personalwallet.presentation.importing.ImportUiState
import com.youssefsolh.personalwallet.presentation.importing.ImportWork
import com.youssefsolh.personalwallet.presentation.importing.PreviewUiState
import com.youssefsolh.personalwallet.presentation.importing.UndoDialog
import com.youssefsolh.personalwallet.presentation.importing.WalletDialog
import com.youssefsolh.personalwallet.presentation.importing.message
import org.junit.Test
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.util.Locale

/** Every step of an import. A long page is drawn on a tall screen. */
class ImportPicturesTest : ScreenPictures() {

    private val currencies = listOf(
        Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true),
        Currency(code = "EUR", name = "Euro", symbol = "€", exchangeRateToDefault = BigDecimal("0.92"))
    )
    private val cash = Wallet(id = "cash", name = "Cash", balance = BigDecimal("84.20"), currency = "USD", currencySymbol = "$")
    private val bank = Wallet(id = "bank", name = "Everyday account", balance = BigDecimal("2310.55"), currency = "USD", currencySymbol = "$")
    private val lastImport = UndoableImport(
        LastImport(id = "i", time = ImportSamples.NOW, count = 1_204, app = SourceApp.MONEY_LOVER), ImportState(count = 1_204, changed = 3)
    )

    private val known = """
        Date,Wallet,Type,Category name,Amount,Currency,Note,Labels,Author
        2026-12-28T14:30:00Z,Cash,Expense,Food & Drink,-8.40,USD,Pizza with friends,,Me
        2026-12-27T14:30:00Z,Cash,Expense,Groceries,-31.05,USD,,,Me
        2026-12-26T09:00:00Z,Bank card,Income,Salary,1800.00,USD,December,,Me
        2026-12-24T10:00:00Z,Bank card,Outgoing Transfer,Transfer,-50.00,USD,,,Me
        2026-12-24T10:00:00Z,Trip to Osaka,Incoming Transfer,Transfer,7400,JPY,,,Me
        2026-12-20T10:00:00Z,Trip to Osaka,Expense,Souvenirs,-1200,JPY,Paper fans,,Me
        2027-01-01T08:00:00Z,Bank card,Expense,Rent,-700.00,USD,January,,Me
        someday,Bank card,Expense,Rent,-700.00,USD,A row without a date,,Me
    """
    private val unknown = """
        Buchung,Verwendungszweck,Betrag,Art
        03/04/2026,Bakery at the market,"1,500",S
        04/04/2026,Bookshop,"2,000",S
        05/04/2026,Refund,"3,250",H
    """

    private fun open(text: String) =
        OpenedFile.open(text.trimIndent().toByteArray(), null, currencies, ImportSamples.NOW, ImportSamples.utc, Locale.US)

    private fun columns(text: String, change: (OpenedFile, FileReading) -> FileReading = { _, reading -> reading }): ImportUiState {
        val file = open(text)
        val reading = change(file, file.findReading())
        return ImportUiState(
            step = ImportStep.COLUMNS, fileName = "statement.csv", currencies = currencies, columns = ColumnsUiState(reading, file.sample(reading))
        )
    }

    private fun preview(text: String, wallets: List<Wallet>, choices: ImportChoices = ImportChoices(), saved: List<SavedEntry> = emptyList()): ImportUiState {
        val file = open(text)
        val reading = file.findReading()
        val content = file.read(reading)
        val categories = DefaultCategories.getDefaultCategories()
        val planner = ImportPlanner(
            content, reading, ImportSurroundings(wallets, categories, currencies, saved), ImportSamples.builtInNames, "statement.csv",
            ImportSamples.NOW, ImportSamples.utc, Locale.US
        )
        return ImportUiState(
            step = ImportStep.PREVIEW,
            fileName = "statement.csv",
            currencies = currencies,
            preview = PreviewUiState(planner.plan(choices), reading.app, categories, content.unreadable, content.unreadableCount)
        )
    }

    /** What the app has already: the pizza. */
    private val pizza = SavedEntry("p", 1_798_466_400_000L, TransactionType.EXPENSE, BigDecimal("8.40"), null, "cash", null, "Pizza with friends")

    private fun show(name: String, state: ImportUiState) = capture(name) { ImportContent(state, ImportActions()) }
    private fun showArabic(name: String, state: ImportUiState) = captureArabic(name) { ImportContent(state, ImportActions()) }

    @Test
    fun start() = show("import_start", ImportUiState())

    @Test
    @Config(qualifiers = "+h1300dp")
    fun `start with an import to undo`() = show(
        "import_start_again", ImportUiState(lastImport = lastImport, failure = ImportFailure.SPREADSHEET.message())
    )

    @Test
    @Config(qualifiers = "+h1100dp")
    fun `start in Arabic`() = showArabic("import_start", ImportUiState(lastImport = lastImport))

    @Test
    @Config(qualifiers = "+h2300dp")
    fun `columns with every question`() = show("import_columns", columns(unknown))

    @Test
    @Config(qualifiers = "+h1800dp")
    fun `columns of an Arabic bank`() = showArabic(
        "import_columns",
        ImportUiState().let {
            val file = OpenedFile.open(ImportSamples.bytes("bank_ar.csv"), null, currencies, ImportSamples.NOW, ImportSamples.utc, Locale.US)
            val reading = file.findReading()
            it.copy(step = ImportStep.COLUMNS, currencies = currencies, columns = ColumnsUiState(reading, file.sample(reading), hasTwoAmounts = true))
        }
    )

    @Test
    @Config(qualifiers = "+h2100dp")
    fun `preview of a known file`() = show("import_preview", preview(known, listOf(cash), saved = listOf(pizza)))

    @Test
    @Config(qualifiers = "+h2100dp")
    fun `preview in Arabic`() = showArabic("import_preview", preview(known, listOf(cash), saved = listOf(pizza)))

    @Test
    @Config(qualifiers = "+h1100dp")
    fun `preview that needs an answer`() = show("import_preview_wallet", preview("Date,Description,Amount\n13/12/2026,Tea,-5.00\n14/12/2026,Pay,100.00\n", listOf(cash, bank)))

    @Test
    @Config(qualifiers = "+h1300dp")
    fun `where the categories go`() = show("import_categories", preview(known, listOf(cash)).copy(step = ImportStep.CATEGORIES))

    /** With the balance of the bank, which the everyday account has after these two. */
    private fun nameless(choice: WalletChoice): WalletPlan = preview(
        "Date,Description,Amount,Balance\n13/12/2026,Tea,-5.00,2305.55\n14/12/2026,Pay,100.00,2405.55\n",
        listOf(cash, bank),
        ImportChoices(wallets = mapOf(FileWallet("", "USD") to choice))
    ).preview!!.plan.wallets.single()

    @Test
    fun `choosing one of the wallets`() = capture("import_wallet_existing") {
        WalletDialog(nameless(WalletChoice.Existing("bank")), currencies, onTry = { null }, onChosen = {}, onDismiss = {})
    }

    @Test
    fun `a new wallet`() = capture("import_wallet_new") {
        WalletDialog(nameless(WalletChoice.Create("Statement", BigDecimal("1250.00"))), currencies, onTry = { null }, onChosen = {}, onDismiss = {})
    }

    @Test
    fun `before an import is undone`() = capture("import_undo") { UndoDialog(lastImport, onConfirm = {}, onClose = {}) }

    @Test
    fun `before an import is undone, in Arabic`() = captureArabic("import_undo") { UndoDialog(lastImport, onConfirm = {}, onClose = {}) }

    @Test
    fun saving() = show("import_saving", ImportUiState(step = ImportStep.PREVIEW, work = ImportWork.SAVING, progress = 0.45f))

    @Test
    fun done() = show("import_done", ImportUiState(step = ImportStep.DONE, addedCount = 1_204, lastImport = lastImport))

    @Test
    fun `done with large text`() = captureLargeText("import_done") {
        ImportContent(ImportUiState(step = ImportStep.DONE, addedCount = 1_204, lastImport = lastImport), ImportActions())
    }

    @Test
    fun `limits are written with the digits of the language`() = captureArabic("import_too_large") {
        ImportContent(ImportUiState(failure = ImportFailure.TOO_MANY_ROWS.message()), ImportActions())
    }
}
