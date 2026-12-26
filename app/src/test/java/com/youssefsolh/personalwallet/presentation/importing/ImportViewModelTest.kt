package com.youssefsolh.personalwallet.presentation.importing

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.importing.ImportFiles
import com.youssefsolh.personalwallet.data.importing.PickedFile
import com.youssefsolh.personalwallet.domain.importing.CategoryUse
import com.youssefsolh.personalwallet.domain.importing.CategoryChoice
import com.youssefsolh.personalwallet.domain.importing.DateOrder
import com.youssefsolh.personalwallet.domain.importing.FileCategory
import com.youssefsolh.personalwallet.domain.importing.FileWallet
import com.youssefsolh.personalwallet.domain.importing.GetImportSurroundingsUseCase
import com.youssefsolh.personalwallet.domain.importing.ImportException
import com.youssefsolh.personalwallet.domain.importing.ImportFailure
import com.youssefsolh.personalwallet.domain.importing.ImportField
import com.youssefsolh.personalwallet.domain.importing.ImportSamples
import com.youssefsolh.personalwallet.domain.importing.ImportState
import com.youssefsolh.personalwallet.domain.importing.ImportSurroundings
import com.youssefsolh.personalwallet.domain.importing.LastImport
import com.youssefsolh.personalwallet.domain.importing.RowKind
import com.youssefsolh.personalwallet.domain.importing.SaveImportUseCase
import com.youssefsolh.personalwallet.domain.importing.SavedEntry
import com.youssefsolh.personalwallet.domain.importing.SourceApp
import com.youssefsolh.personalwallet.domain.importing.UndoImportUseCase
import com.youssefsolh.personalwallet.domain.importing.UndoableImport
import com.youssefsolh.personalwallet.domain.importing.UndoneImport
import com.youssefsolh.personalwallet.domain.importing.WalletChoice
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.ChoreSignal
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import com.youssefsolh.personalwallet.testutil.finish
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.io.IOException
import java.math.BigDecimal
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ImportViewModelTest {

    private val zone = TimeZone.getDefault()
    private val locale = Locale.getDefault()

    private val files: ImportFiles = mockk()
    private val app = InMemoryWalletStore()
    private val getSurroundings: GetImportSurroundingsUseCase = mockk()
    private val saveImport: SaveImportUseCase = mockk()
    private val undoImport: UndoImportUseCase = mockk()
    private val chores = ChoreSignal()
    private var savedState = SavedStateHandle()

    private val uri: Uri = Uri.parse("content://files/export.csv")
    private val cash = Wallet(id = "w", name = "Cash", balance = BigDecimal("100.00"), currency = "USD")
    private val import = LastImport(id = "i", time = 5L, count = 3)

    private val viewModels = mutableListOf<ImportViewModel>()

    private fun viewModel() = ImportViewModel(
        files, app.currencyRepository, getSurroundings, saveImport, undoImport, { ImportSamples.builtInNames }, chores, savedState
    ).also { viewModels += it }

    @Before
    fun setup() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        Locale.setDefault(Locale.US)
        app.addCurrency("USD", "1", isDefault = true)
        coEvery { undoImport.find() } returns null
        coEvery { getSurroundings(any()) } returns
            ImportSurroundings(listOf(cash), DefaultCategories.getDefaultCategories(), app.currencies.values.toList(), emptyList())
    }

    @After
    fun tearDown() {
        viewModels.forEach { it.finish() }
        Dispatchers.resetMain()
        TimeZone.setDefault(zone)
        Locale.setDefault(locale)
    }

    private fun give(text: String) = give(text.trimIndent().toByteArray())
    private fun give(bytes: ByteArray) = coEvery { files.read(uri) } returns Result.success(PickedFile("export.csv", bytes))

    /** The reading happens on another thread, so the test waits for what it leads to. */
    private fun ImportViewModel.await(isThere: (ImportUiState) -> Boolean): ImportUiState =
        runBlocking { withTimeout(20_000) { uiState.first { it.work == null && isThere(it) } } }

    private fun ImportViewModel.awaitStep(step: ImportStep) = await { it.step == step }

    private val known = """
        Date,Wallet,Type,Category name,Amount,Currency,Note,Labels,Author
        2026-01-15T14:30:00+01:00,Cash,Expense,Food & Drink,-8.4,USD,Pizza,,Me
        2026-01-16T09:00:00+01:00,Bank,Income,Salary,1800,USD,,,Me
    """
    private val unknown = "Day,What,Sum\n13/01/2026,Tea,-5\n14/01/2026,Pay,100\n"

    @Test
    fun `a file of a known app goes straight to the preview`() {
        give(known)
        val viewModel = viewModel()
        viewModel.openFile(uri)
        val state = viewModel.awaitStep(ImportStep.PREVIEW)
        assertThat(state.fileName).isEqualTo("export.csv")
        assertThat(state.preview?.app).isEqualTo(SourceApp.SPENDEE)
        assertThat(state.preview?.plan?.entries).hasSize(2)
        assertThat(state.preview?.plan?.wallets?.map { it.choice })
            .containsExactly(WalletChoice.Existing("w", keepsBalance = true), WalletChoice.Create("Bank")).inOrder()
        assertThat(state.preview?.categories?.map { it.id }).contains("expense_food")

        // There were no questions to go back to
        viewModel.goBack()
        assertThat(viewModel.uiState.value.step).isEqualTo(ImportStep.START)
        assertThat(viewModel.uiState.value.preview).isNull()
    }

    @Test
    fun `an unknown file asks for its columns first and remembers the answers on the way back`() {
        give(unknown)
        val viewModel = viewModel()
        viewModel.openFile(uri)
        val columns = viewModel.awaitStep(ImportStep.COLUMNS).columns!!
        assertThat(columns.reading.columns).containsExactly(ImportField.DATE, 0, ImportField.DESCRIPTION, 1, ImportField.AMOUNT, 2)
        assertThat(columns.isComplete).isTrue()

        viewModel.chooseColumn(ImportField.CATEGORY, 1)
        viewModel.await { it.columns?.reading?.columns?.get(ImportField.CATEGORY) == 1 }
        viewModel.choosePlainIsExpense(true)
        viewModel.await { it.columns?.reading?.plainIsExpense == true }
        viewModel.chooseDateOrder(DateOrder.MONTH_FIRST)
        viewModel.await { it.columns?.reading?.dateOrder == DateOrder.MONTH_FIRST }
        viewModel.chooseDateOrder(DateOrder.DAY_FIRST)
        viewModel.await { it.columns?.reading?.dateOrder == DateOrder.DAY_FIRST }
        viewModel.finishColumns()
        val preview = viewModel.awaitStep(ImportStep.PREVIEW).preview!!
        assertThat(preview.app).isNull()
        assertThat(preview.plan.incomeCount).isEqualTo(1)
        assertThat(preview.plan.entries.first().category).isEqualTo(FileCategory("Tea"))

        viewModel.goBack()
        assertThat(viewModel.awaitStep(ImportStep.COLUMNS).columns!!.reading.plainIsExpense).isTrue()
        viewModel.goBack()
        assertThat(viewModel.uiState.value.step).isEqualTo(ImportStep.START)
    }

    @Test
    fun `going back asks only when something that was said about the file would be lost`() {
        give(unknown)
        val viewModel = viewModel()
        viewModel.openFile(uri)
        assertThat(viewModel.awaitStep(ImportStep.COLUMNS).losesAnswers).isFalse()
        viewModel.choosePlainIsExpense(true)
        assertThat(viewModel.await { it.columns?.reading?.plainIsExpense == true }.losesAnswers).isTrue()
        viewModel.choosePlainIsExpense(false)
        assertThat(viewModel.await { it.columns?.reading?.plainIsExpense == false }.losesAnswers).isFalse()
        viewModel.choosePlainIsExpense(true)
        viewModel.await { it.columns?.reading?.plainIsExpense == true }

        // From the preview it is only one step back to the columns, and the answers are still there
        viewModel.finishColumns()
        assertThat(viewModel.awaitStep(ImportStep.PREVIEW).losesAnswers).isFalse()
        viewModel.goBack()
        assertThat(viewModel.awaitStep(ImportStep.COLUMNS).losesAnswers).isTrue()

        // The next file has nothing to do with it
        viewModel.startOver()
        assertThat(viewModel.uiState.value.losesAnswers).isFalse()
    }

    @Test
    fun `the file of a known app has no step before the preview, so its choices would be lost there`() {
        give(known)
        val viewModel = viewModel()
        viewModel.openFile(uri)
        val plan = viewModel.awaitStep(ImportStep.PREVIEW).preview!!.plan
        assertThat(viewModel.uiState.value.losesAnswers).isFalse()
        viewModel.chooseWallet(plan.wallets.first().file, WalletChoice.LeaveOut)
        assertThat(viewModel.await { it.preview?.plan?.wallets?.first()?.choice == WalletChoice.LeaveOut }.losesAnswers).isTrue()
    }

    @Test
    fun `two columns for the amounts, and words that have to be explained`() {
        give("Day,What,Sum,Other,Way\n13/01/2026,Tea,5,,S\n14/01/2026,Pay,,100,H\n15/01/2026,Milk,4,,S\n16/01/2026,Refund,3,,H\n")
        val viewModel = viewModel()
        viewModel.openFile(uri)
        viewModel.awaitStep(ImportStep.COLUMNS)
        viewModel.chooseTwoAmounts(true)
        assertThat(viewModel.await { it.columns?.hasTwoAmounts == true }.columns!!.isComplete).isFalse()
        viewModel.chooseColumn(ImportField.MONEY_OUT, 2)
        viewModel.await { it.columns?.isComplete == true }
        viewModel.chooseColumn(ImportField.MONEY_IN, 3)
        val results = viewModel.await { it.columns?.reading?.columns?.get(ImportField.MONEY_IN) == 3 }.columns!!.sample.results
        assertThat(results.map { it.entry?.let(ImportSamples::line) })
            .containsExactly("2026-01-13 EXPENSE 5 USD | Tea", "2026-01-14 INCOME 100 USD | Pay", "2026-01-15 EXPENSE 4 USD | Milk", "2026-01-16 EXPENSE 3 USD | Refund").inOrder()

        viewModel.chooseTwoAmounts(false)
        viewModel.await { it.columns?.hasTwoAmounts == false }
        viewModel.chooseColumn(ImportField.AMOUNT, 2)
        viewModel.await { it.columns?.reading?.columns?.get(ImportField.AMOUNT) == 2 }
        viewModel.chooseColumn(ImportField.TYPE, 4)
        val asked = viewModel.await { it.columns?.reading?.columns?.get(ImportField.TYPE) == 4 }.columns!!
        assertThat(asked.sample.unknownTypes).containsExactly("S", "H").inOrder()
        assertThat(asked.isComplete).isFalse()
        viewModel.chooseTypeWord("S", RowKind.EXPENSE)
        viewModel.await { it.columns?.reading?.typeWords?.size == 1 }
        viewModel.chooseTypeWord("H", RowKind.INCOME)
        assertThat(viewModel.await { it.columns?.reading?.typeWords?.size == 2 }.columns!!.isComplete).isTrue()
    }

    @Test
    fun `a file that can't be used says why, and the next one starts afresh`() {
        give("%PDF-1.7".toByteArray())
        val viewModel = viewModel()
        viewModel.openFile(uri)
        assertThat(viewModel.await { it.failure != null }.failure).isEqualTo(uiText(R.string.import_error_pdf))

        coEvery { files.read(uri) } returns Result.failure(IOException("gone"))
        viewModel.openFile(uri)
        assertThat(viewModel.await { it.failure == uiText(R.string.import_read_failed) }.step).isEqualTo(ImportStep.START)

        give(known)
        viewModel.openFile(uri)
        assertThat(viewModel.awaitStep(ImportStep.PREVIEW).failure).isNull()
    }

    @Test
    fun `choices change the plan, and saving hands it over`() {
        give(known)
        val viewModel = viewModel()
        viewModel.openFile(uri)
        viewModel.awaitStep(ImportStep.PREVIEW)
        viewModel.chooseWallet(FileWallet("Bank", "USD"), WalletChoice.Create("Savings bank", BigDecimal("2000")))
        viewModel.chooseCategory(CategoryUse(FileCategory("Salary"), isIncome = true), CategoryChoice.Existing("income_bonus"))
        val chosen = viewModel.await { state -> state.preview!!.plan.categories.any { it.category?.id == "income_bonus" } }.preview!!.plan
        assertThat(chosen.wallets.last().balance?.toPlainString()).isEqualTo("2000")

        coEvery { saveImport(any(), any(), any()) } returns Result.success(import)
        coEvery { undoImport.find() } returns UndoableImport(import, ImportState(3, 0))
        viewModel.save()
        val done = viewModel.awaitStep(ImportStep.DONE)
        coVerify(exactly = 1) { saveImport(chosen, SourceApp.SPENDEE, any()) }
        assertThat(done.addedCount).isEqualTo(3)
        assertThat(chores.finished.value).isEqualTo(1)
        assertThat(viewModel.await { it.lastImport != null }.lastImport?.import).isEqualTo(import)
        // Nothing of the file is kept
        assertThat(savedState.get<String>("import")).isNull()
    }

    @Test
    fun `thinking about a wallet tells what it would mean and chooses nothing`() {
        give("Day,What,Sum,Balance\n13/01/2026,Tea,-5.00,95.00\n14/01/2026,Pay,100.00,195.00\n")
        val other = cash.copy(id = "o", name = "Other", balance = BigDecimal("95.00"))
        val tea = SavedEntry("1", 1_768_300_000_000L, TransactionType.EXPENSE, BigDecimal("5.00"), null, "o", null, "Tea")
        coEvery { getSurroundings(any()) } returns
            ImportSurroundings(listOf(cash, other), DefaultCategories.getDefaultCategories(), app.currencies.values.toList(), listOf(tea))
        val viewModel = viewModel()
        viewModel.openFile(uri)
        viewModel.awaitStep(ImportStep.COLUMNS)
        viewModel.finishColumns()
        val file = viewModel.awaitStep(ImportStep.PREVIEW).preview!!.plan.wallets.single().file
        fun tried(wallet: Wallet) = runBlocking { viewModel.tryWallet(file, wallet) }!!.let { listOf(it.wallet, it.keepsBalance, it.balance?.toPlainString()) }

        // It has the tea already, and with the pay it comes to what the bank says
        assertThat(tried(other)).containsExactly(other, false, "195.00").inOrder()
        assertThat(tried(cash)).containsExactly(cash, false, "195.00").inOrder()
        viewModel.chooseWallet(file, WalletChoice.LeaveOut)
        viewModel.await { it.preview?.plan?.entries?.isEmpty() == true }
        assertThat(tried(other)).containsExactly(other, false, "195.00").inOrder()
        assertThat(viewModel.uiState.value.preview!!.plan.wallets.single().choice).isEqualTo(WalletChoice.LeaveOut)
    }

    @Test
    fun `a wallet has to be chosen before anything is saved`() {
        give(unknown)
        val viewModel = viewModel()
        viewModel.openFile(uri)
        viewModel.awaitStep(ImportStep.COLUMNS)
        viewModel.finishColumns()
        val plan = viewModel.awaitStep(ImportStep.PREVIEW).preview!!.plan
        assertThat(plan.isReady).isFalse()
        viewModel.save()
        assertThat(viewModel.uiState.value.work).isNull()
        coVerify(exactly = 0) { saveImport(any(), any(), any()) }

        viewModel.chooseWallet(plan.wallets.single().file, WalletChoice.Existing("w"))
        assertThat(viewModel.await { it.preview!!.plan.isReady }.preview!!.plan.wallets.single().wallet?.id).isEqualTo("w")
    }

    @Test
    fun `an import can be stopped, and a failure leaves the preview as it was`() {
        give(known)
        val viewModel = viewModel()
        viewModel.openFile(uri)
        viewModel.awaitStep(ImportStep.PREVIEW)

        val forever = CompletableDeferred<Result<LastImport>>()
        coEvery { saveImport(any(), any(), any()) } coAnswers {
            thirdArg<(Float) -> Unit>()(0.25f)
            forever.await()
        }
        viewModel.save()
        assertThat(viewModel.uiState.value.work).isEqualTo(ImportWork.SAVING)
        assertThat(viewModel.uiState.value.progress).isEqualTo(0.25f)
        viewModel.goBack()
        assertThat(viewModel.awaitStep(ImportStep.PREVIEW).progress).isNull()

        coEvery { saveImport(any(), any(), any()) } returns Result.failure(IOException("disk full"))
        viewModel.save()
        assertThat(viewModel.await { it.message != null }.message).isEqualTo(uiText(R.string.import_save_failed))
        assertThat(viewModel.uiState.value.step).isEqualTo(ImportStep.PREVIEW)

        coEvery { saveImport(any(), any(), any()) } returns Result.failure(ImportException(ImportFailure.CHOICE_OUTDATED))
        viewModel.clearMessage()
        viewModel.save()
        assertThat(viewModel.await { it.message != null }.message).isEqualTo(uiText(R.string.import_error_outdated))
        // The wallets and categories were looked up again
        coVerify(exactly = 2) { getSurroundings(any()) }
        assertThat(chores.finished.value).isEqualTo(0)
    }

    @Test
    fun `without an app for choosing files the user hears that there is none`() {
        val viewModel = viewModel()
        viewModel.onNoPicker()
        assertThat(viewModel.uiState.value.message).isEqualTo(uiText(R.string.no_app_for_choosing))
        assertThat(viewModel.uiState.value.isUnderway).isFalse()
    }

    @Test
    fun `after Android closed the app the choices are still there`() {
        give(known)
        val before = viewModel()
        before.openFile(uri)
        before.awaitStep(ImportStep.PREVIEW)
        before.chooseWallet(FileWallet("Bank", "USD"), WalletChoice.LeaveOut)
        before.await { it.preview!!.plan.leftOutCount == 1 }

        savedState = SavedStateHandle(mapOf("import" to savedState.get<String>("import")))
        val state = viewModel().awaitStep(ImportStep.PREVIEW)
        val plan = state.preview!!.plan
        assertThat(plan.leftOutCount).isEqualTo(1)
        assertThat(plan.wallets.last().choice).isEqualTo(WalletChoice.LeaveOut)
    }

    @Test
    fun `the last import is offered for undoing, and undoing says what stays`() {
        coEvery { undoImport.find() } returns UndoableImport(import, ImportState(count = 3, changed = 1))
        val viewModel = viewModel()
        assertThat(viewModel.await { it.lastImport != null }.lastImport?.state?.changed).isEqualTo(1)

        coEvery { undoImport("i") } returns Result.failure(ImportException(ImportFailure.UNDO_NOT_POSSIBLE))
        viewModel.undoLastImport()
        assertThat(viewModel.await { it.message != null }.message).isEqualTo(uiText(R.string.import_error_undo))
        viewModel.clearMessage()

        coEvery { undoImport("i") } coAnswers {
            coEvery { undoImport.find() } returns null
            Result.success(UndoneImport(3, listOf("Bank", "Trip")))
        }
        viewModel.undoLastImport()
        val undone = viewModel.await { it.message != null }
        assertThat(undone.message).isEqualTo(uiText(R.string.import_undone_staying, "Bank, Trip"))
        assertThat(undone.lastImport).isNull()
        assertThat(chores.finished.value).isEqualTo(1)
    }

    @Test
    fun `a column with something else in it leads back to the columns`() {
        give("Day,Sum,Place\n" + (1..500).joinToString("\n") { "13/01/2026,-5,Place $it" })
        val viewModel = viewModel()
        viewModel.openFile(uri)
        viewModel.awaitStep(ImportStep.COLUMNS)
        viewModel.chooseColumn(ImportField.WALLET, 2)
        viewModel.await { it.columns?.reading?.columns?.get(ImportField.WALLET) == 2 }
        viewModel.finishColumns()
        val state = viewModel.await { it.message != null }
        assertThat(state.step).isEqualTo(ImportStep.COLUMNS)
        assertThat(state.message).isEqualTo(uiText(R.string.import_error_wallets, 200))
    }
}
