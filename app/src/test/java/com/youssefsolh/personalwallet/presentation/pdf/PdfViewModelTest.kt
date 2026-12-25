package com.youssefsolh.personalwallet.presentation.pdf

import android.annotation.SuppressLint
import android.app.Application
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.google.common.collect.Range
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.exporting.ExportFolder
import com.youssefsolh.personalwallet.data.exporting.SavingPlace
import com.youssefsolh.personalwallet.data.pdf.PdfFile
import com.youssefsolh.personalwallet.data.pdf.PdfReportMaker
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import com.youssefsolh.personalwallet.domain.pdf.PdfChoice
import com.youssefsolh.personalwallet.domain.usecase.GetPeriodsUseCase
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import com.youssefsolh.personalwallet.presentation.exporting.ExportStep
import com.youssefsolh.personalwallet.presentation.photos.AfterClosing
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.ReportPeriod
import com.youssefsolh.personalwallet.testutil.FakePeriodSettings
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import com.youssefsolh.personalwallet.testutil.finish
import com.youssefsolh.personalwallet.testutil.startFileProvider
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

/** Choosing what the report is about, and what becomes of the file. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PdfViewModelTest {

    @get:Rule
    val time = FixedTime(locale = Locale.US)

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val exports = File(context.cacheDir, "exports")
    private val folder = ExportFolder(context)
    private val app = InMemoryWalletStore()
    private val toldLater = CopyOnWriteArrayList<UiText>()
    private val dispatcher = UnconfinedTestDispatcher()
    private val afterClosing = AfterClosing(CoroutineScope(SupervisorJob() + dispatcher)) { toldLater += it }

    private val maker: PdfReportMaker = mockk()
    private val choices = mutableListOf<PdfChoice>()
    private var waitsFor: CompletableDeferred<Unit>? = null
    private var failure: Exception? = null
    private val viewModels = mutableListOf<PdfViewModel>()

    private val march = PdfRoute(ReportPeriod.MONTH, time.at("2026-03-01"), time.at("2026-04-01") - 1)

    private fun viewModel(asked: PdfRoute = march, savedState: SavedStateHandle = SavedStateHandle()) =
        PdfViewModel(maker, folder, app.walletRepository, GetPeriodsUseCase(FakePeriodSettings(startDay = 25)), afterClosing, savedState)
            .also { viewModels += it }
            .also { it.onShown(asked) }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        startFileProvider(context)
        app.addWallet("cash", "10")
        app.addWallet("bank", "30")
        coEvery { maker.make(any(), any()) } coAnswers {
            choices += firstArg<PdfChoice>()
            secondArg<(Float) -> Unit>()(0.5f)
            waitsFor?.await()
            failure?.let { return@coAnswers Result.failure(it) }
            Result.success(PdfFile(folder.create("report.pdf") { it.write("pages".toByteArray()) }, pageCount = 3))
        }
    }

    @After
    fun tearDown() {
        viewModels.forEach { it.finish() }
        Dispatchers.resetMain()
        exports.deleteRecursively()
    }

    private val PdfViewModel.state get() = uiState.value

    private fun PdfViewModel.await(isThere: (PdfUiState) -> Boolean): PdfUiState =
        runBlocking { withTimeout(20_000) { uiState.first(isThere) } }

    private fun PdfViewModel.createFile(): ReadyPdf {
        create()
        return checkNotNull(await { it.step == ExportStep.READY }.file)
    }

    private fun files() = exports.walk().filter { it.isFile }.toList()

    @SuppressLint("RestrictedApi")
    private fun SavedStateHandle.afterProcessDeath(): SavedStateHandle =
        SavedStateHandle.createHandle(savedStateProvider().saveState(), null)

    @Test
    fun `the period of the reports page is the one of the report`() {
        val viewModel = viewModel()
        assertThat(viewModel.state.range).isEqualTo(ReportBuckets.Range(march.start!!, march.end!!))
        assertThat(viewModel.state.canGoForward).isTrue()
        viewModel.chooseTransactions(true)
        viewModel.onTitleChanged("  Household ")
        assertThat(viewModel.createFile()).isEqualTo(ReadyPdf("report.pdf", size = 5, pageCount = 3))
        assertThat(choices).containsExactly(
            PdfChoice(viewModel.state.range!!, ReportGranularity.MONTH, null, withTransactions = true, title = "Household")
        )

        // Free dates stay free, also when they are a month by chance
        val free = viewModel(PdfRoute(ReportPeriod.CUSTOM, march.start, march.end))
        free.createFile()
        assertThat(choices.last().unit).isNull()
    }

    @Test
    fun `without a period it is this month as the user counts, and arrows lead to others`() {
        val viewModel = viewModel(PdfRoute())
        val now = viewModel.state.range!!
        assertThat(System.currentTimeMillis()).isIn(Range.closed(now.start, now.end))
        assertThat(viewModel.state.canGoForward).isFalse()
        viewModel.onNextPeriod()
        assertThat(viewModel.state.range).isEqualTo(now)

        viewModel.onPreviousPeriod()
        assertThat(viewModel.state.range!!.end).isEqualTo(now.start - 1)
        // Two taps at once are two steps
        viewModel.onPreviousPeriod()
        viewModel.onNextPeriod()
        viewModel.onNextPeriod()
        assertThat(viewModel.state.range).isEqualTo(now)

        viewModel.onPeriodSelected(ReportPeriod.YEAR)
        assertThat(viewModel.state.period).isEqualTo(ReportPeriod.YEAR)
        // The screen comes back to the front, and what was chosen stays
        val year = viewModel.state.range
        viewModel.onShown(PdfRoute())
        assertThat(viewModel.state.range).isEqualTo(year)
    }

    @Test
    fun `free dates`() {
        val viewModel = viewModel()
        fun picked(day: String) = PickerDates.toPickerMillis(time.at(day))
        viewModel.onDatesSelected(picked("2026-02-10"), picked("2026-02-12"))
        assertThat(viewModel.state.range).isEqualTo(ReportBuckets.Range(time.at("2026-02-10"), time.at("2026-02-13") - 1))
        assertThat(viewModel.state.canGoForward).isFalse()
        val range = viewModel.state.range
        viewModel.onPreviousPeriod()
        assertThat(viewModel.state.range).isEqualTo(range)
    }

    @Test
    fun `some wallets, or all of them again`() {
        val viewModel = viewModel()
        viewModel.chooseWallets(setOf("bank"))
        assertThat(viewModel.state.chosenWallets?.map { it.id }).containsExactly("bank")
        viewModel.chooseWallets(setOf("bank", "cash"))
        assertThat(viewModel.state.chosenWallets).isNull()
    }

    @Test
    fun `it can be stopped, and it can fail`() {
        val viewModel = viewModel()
        waitsFor = CompletableDeferred()
        viewModel.create()
        assertThat(viewModel.state.step).isEqualTo(ExportStep.WRITING)
        assertThat(viewModel.state.progress).isEqualTo(0.5f)
        viewModel.create()
        assertThat(choices).hasSize(1)
        viewModel.stop()
        waitsFor?.complete(Unit)
        waitsFor = null
        assertThat(viewModel.state.step).isEqualTo(ExportStep.CHOICE)
        assertThat(files()).isEmpty()

        failure = IllegalStateException()
        viewModel.create()
        assertThat(viewModel.state.message).isEqualTo(uiText(R.string.pdf_failed))
        failure = DomainException(DomainError.STORAGE_FULL)
        viewModel.create()
        assertThat(viewModel.state.message).isEqualTo(uiText(R.string.error_storage_full))
        assertThat(viewModel.state.step).isEqualTo(ExportStep.CHOICE)
    }

    @Test
    fun `the file is saved, also after Android has closed the app, and goes with the page`() {
        val savedState = SavedStateHandle()
        val before = viewModel(savedState = savedState)
        before.onTitleChanged("Household")
        val file = before.createFile()

        val after = viewModel(PdfRoute(), savedState.afterProcessDeath())
        assertThat(after.state.file).isEqualTo(file)
        assertThat(after.state.title).isEqualTo("Household")
        assertThat(after.nameForSaving()).isEqualTo("report.pdf")
        after.save(SavingPlace.prepare(context))
        assertThat(after.await { !it.isSaving }.message).isEqualTo(uiText(R.string.export_saved))
        assertThat(SavingPlace.content).isEqualTo("pages")

        ViewModelStore().also { it.put("pdf", after) }.clear()
        runBlocking { withTimeout(20_000) { while (files().isNotEmpty()) delay(5) } }
    }

    @Test
    fun `one that was sent stays, and one that is gone is told`() {
        val sent = viewModel()
        sent.createFile()
        assertThat(sent.send()?.lastPathSegment).isEqualTo("report.pdf")
        ViewModelStore().also { it.put("pdf", sent) }.clear()
        runBlocking { delay(100) }
        assertThat(files()).hasSize(1)

        val viewModel = viewModel()
        viewModel.createFile()
        folder.deleteAll()
        assertThat(viewModel.send()).isNull()
        assertThat(viewModel.state.message).isEqualTo(uiText(R.string.export_gone))
        assertThat(viewModel.state.step).isEqualTo(ExportStep.CHOICE)
        viewModel.save(SavingPlace.prepare(context))
        assertThat(viewModel.state.isSaving).isFalse()
    }
}
