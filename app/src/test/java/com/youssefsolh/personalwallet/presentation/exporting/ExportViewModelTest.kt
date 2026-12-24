package com.youssefsolh.personalwallet.presentation.exporting

import android.annotation.SuppressLint
import android.app.Application
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.exporting.ExportFolder
import com.youssefsolh.personalwallet.data.exporting.ExportedFile
import com.youssefsolh.personalwallet.data.exporting.SavingPlace
import com.youssefsolh.personalwallet.data.exporting.TablesExporter
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.exporting.CsvStyle
import com.youssefsolh.personalwallet.domain.exporting.ExportChoice
import com.youssefsolh.personalwallet.domain.exporting.ExportPeriod
import com.youssefsolh.personalwallet.domain.exporting.ExportSummary
import com.youssefsolh.personalwallet.domain.exporting.ExportTable
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.domain.usecase.GetPeriodsUseCase
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import com.youssefsolh.personalwallet.presentation.photos.AfterClosing
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.testutil.FakePeriodSettings
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import com.youssefsolh.personalwallet.testutil.finish
import com.youssefsolh.personalwallet.testutil.startFileProvider
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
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
import java.util.concurrent.CountDownLatch

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ExportViewModelTest {

    @get:Rule
    val time = FixedTime(locale = Locale.US)

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val exports = File(context.cacheDir, "exports")
    private val folder = ExportFolder(context)
    private val app = InMemoryWalletStore()
    private val records = MutableStateFlow(emptySet<String>())
    private val attachments: AttachmentRepository = mockk { every { observeRecordsWithPhotos() } returns records }
    private val periods = FakePeriodSettings(startDay = 25)
    private val toldLater = CopyOnWriteArrayList<UiText>()
    private val dispatcher = UnconfinedTestDispatcher()
    private val afterClosing = AfterClosing(CoroutineScope(SupervisorJob() + dispatcher)) { toldLater += it }

    /** Writes a file, but none of what is in the real ones. */
    private val exporter: TablesExporter = mockk()
    private val choices = mutableListOf<ExportChoice>()
    private var writingWaitsFor: CompletableDeferred<Unit>? = null
    private var failure: Exception? = null
    private var missingPhotos = 0

    private val viewModels = mutableListOf<ExportViewModel>()

    private fun viewModel(savedState: SavedStateHandle = SavedStateHandle()) =
        ExportViewModel(exporter, folder, app.walletRepository, attachments, GetPeriodsUseCase(periods), afterClosing, savedState)
            .also { viewModels += it }
            .also { it.onShown() }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        startFileProvider(context)
        app.addWallet("cash", "10")
        app.addWallet("holiday", "20")
        app.wallets["holiday"] = app.wallets.getValue("holiday").copy(kind = WalletKind.SAVINGS)
        app.addWallet("bank", "30")
        coEvery { exporter.export(any(), any()) } coAnswers {
            val choice = firstArg<ExportChoice>().also { choices += it }
            secondArg<(Float) -> Unit>()(0.25f)
            writingWaitsFor?.await()
            failure?.let { return@coAnswers Result.failure(it) }
            val file = folder.create("tables.zip") { it.write("tables".toByteArray()) }
            val rows = mapOf(ExportTable.TRANSACTIONS to 1_234, ExportTable.WALLETS to 3)
            Result.success(ExportedFile(file, ExportSummary(1L, choice, CsvStyle.WITH_POINT, emptyList(), rows, 2, missingPhotos)))
        }
    }

    @After
    fun tearDown() {
        viewModels.forEach { it.finish() }
        Dispatchers.resetMain()
        exports.deleteRecursively()
    }

    private val ExportViewModel.state get() = uiState.value

    /** Files are written on another thread, so the test waits for what it leads to. */
    private fun ExportViewModel.await(isThere: (ExportUiState) -> Boolean): ExportUiState =
        runBlocking { withTimeout(20_000) { uiState.first(isThere) } }

    private fun ExportViewModel.createFile(): ReadyFile {
        create()
        return checkNotNull(await { it.step == ExportStep.READY }.file)
    }

    private fun files() = exports.walk().filter { it.isFile }.toList()

    private fun awaitNoFiles() = runBlocking { withTimeout(20_000) { while (files().isNotEmpty()) delay(5) } }

    private fun ExportViewModel.close() = ViewModelStore().also { it.put("export", this) }.clear()

    /** Android closes the app while another one is in front, and the user comes back. */
    @SuppressLint("RestrictedApi")
    private fun SavedStateHandle.afterProcessDeath(): SavedStateHandle =
        SavedStateHandle.createHandle(savedStateProvider().saveState(), null)

    @Test
    fun `at first everything is chosen, and a file of it can be saved`() {
        val viewModel = viewModel()
        assertThat(viewModel.state.wallets.map { it.id }).containsExactly("cash", "bank", "holiday").inOrder()
        assertThat(viewModel.state.hasPhotos).isFalse()

        val file = viewModel.createFile()
        assertThat(choices).containsExactly(ExportChoice())
        assertThat(file).isEqualTo(ReadyFile("tables.zip", size = 6, transactionCount = 1_234))

        viewModel.save(SavingPlace.prepare(context))
        assertThat(viewModel.await { !it.isSaving }.message).isEqualTo(uiText(R.string.export_saved))
        assertThat(SavingPlace.content).isEqualTo("tables")
        // It can still be sent as well
        assertThat(viewModel.state.step).isEqualTo(ExportStep.READY)
        viewModel.clearMessage()
        assertThat(viewModel.state.message).isNull()
    }

    @Test
    fun `last month is the one of the user, and years are those of the calendar`() {
        val viewModel = viewModel()
        val days = viewModel.state.ranges
        assertThat(days.keys).containsExactly(ExportPeriod.THIS_YEAR, ExportPeriod.LAST_YEAR, ExportPeriod.LAST_MONTH)
        val month = days.getValue(ExportPeriod.LAST_MONTH)
        assertThat(java.time.Instant.ofEpochMilli(month.start).atZone(java.time.ZoneOffset.UTC).dayOfMonth).isEqualTo(25)

        for (period in days.keys) {
            viewModel.choosePeriod(period)
            assertThat(viewModel.state.period).isEqualTo(period)
        }
        viewModel.createFile()
        assertThat(choices.single().period).isEqualTo(month)
    }

    @Test
    fun `dates of one's own have to be picked before they can be chosen`() {
        val viewModel = viewModel()
        viewModel.choosePeriod(ExportPeriod.OWN_DATES)
        assertThat(viewModel.state.period).isEqualTo(ExportPeriod.ALL)

        fun picked(day: String) = PickerDates.toPickerMillis(time.at(day))
        viewModel.chooseDates(picked("2026-03-05"), picked("2026-04-01"))
        assertThat(viewModel.state.period).isEqualTo(ExportPeriod.OWN_DATES)
        val range = ReportBuckets.Range(time.at("2026-03-05"), time.at("2026-04-02") - 1)
        assertThat(viewModel.state.ranges[ExportPeriod.OWN_DATES]).isEqualTo(range)

        // They are still there after a look at something else, and on another day
        viewModel.choosePeriod(ExportPeriod.LAST_YEAR)
        viewModel.onShown()
        viewModel.choosePeriod(ExportPeriod.OWN_DATES)
        viewModel.createFile()
        assertThat(choices.single().period).isEqualTo(range)

        viewModel.chooseDates(picked("2026-03-05"), null)
        assertThat(viewModel.state.ranges[ExportPeriod.OWN_DATES]).isEqualTo(ReportBuckets.Range(time.at("2026-03-05"), time.at("2026-03-06") - 1))
    }

    @Test
    fun `some wallets, or all of them again`() {
        val viewModel = viewModel()
        viewModel.chooseWallets(setOf("bank", "holiday"))
        assertThat(viewModel.state.chosenWallets?.map { it.id }).containsExactly("bank", "holiday").inOrder()
        viewModel.createFile()
        assertThat(choices.last().walletIds).containsExactly("bank", "holiday")

        // Each of them is the same as all, and then the budgets come along
        viewModel.chooseWallets(setOf("bank", "holiday", "cash"))
        assertThat(viewModel.state.chosenWallets).isNull()
        viewModel.createFile()
        assertThat(choices.last()).isEqualTo(ExportChoice())
    }

    @Test
    fun `photos come along only when the user wants them and has some`() {
        val viewModel = viewModel()
        viewModel.choosePhotos(true)
        viewModel.createFile()
        assertThat(choices.last().withPhotos).isFalse()

        records.value = setOf("t")
        assertThat(viewModel.state.hasPhotos).isTrue()
        missingPhotos = 3
        assertThat(viewModel.createFile().missingPhotoCount).isEqualTo(3)
        assertThat(choices.last().withPhotos).isTrue()
    }

    @Test
    fun `it can be stopped, and then it is as if nothing had been`() {
        val viewModel = viewModel()
        viewModel.chooseWallets(setOf("bank"))
        writingWaitsFor = CompletableDeferred()
        viewModel.create()
        assertThat(viewModel.state.step).isEqualTo(ExportStep.WRITING)
        assertThat(viewModel.state.progress).isEqualTo(0.25f)
        // A second tap that was on its way
        viewModel.create()
        assertThat(choices).hasSize(1)

        viewModel.stop()
        assertThat(viewModel.state.step).isEqualTo(ExportStep.CHOICE)
        assertThat(viewModel.state.chosenWalletIds).containsExactly("bank")
        assertThat(viewModel.state.message).isNull()
        writingWaitsFor?.complete(Unit)
        assertThat(viewModel.state.step).isEqualTo(ExportStep.CHOICE)
        assertThat(files()).isEmpty()
    }

    @Test
    fun `when it does not work out, the user can try again`() {
        val viewModel = viewModel()
        failure = IllegalStateException()
        viewModel.create()
        assertThat(viewModel.state.step).isEqualTo(ExportStep.CHOICE)
        assertThat(viewModel.state.message).isEqualTo(uiText(R.string.export_failed))

        failure = DomainException(DomainError.STORAGE_FULL)
        viewModel.create()
        assertThat(viewModel.state.message).isEqualTo(uiText(R.string.error_storage_full))

        failure = null
        viewModel.createFile()
        assertThat(viewModel.state.message).isNull()
    }

    @Test
    fun `a place that can't be written to is told, and the file is still there`() {
        val viewModel = viewModel()
        viewModel.createFile()
        viewModel.save(SavingPlace.prepare(context, isBroken = true))
        assertThat(viewModel.await { !it.isSaving }.message).isEqualTo(uiText(R.string.export_save_failed))
        assertThat(viewModel.state.step).isEqualTo(ExportStep.READY)
        assertThat(files()).hasSize(1)
    }

    @Test
    fun `the file goes with the screen, but not while another app may be reading it`() {
        val saved = viewModel()
        saved.createFile()
        val placeIsReady = CountDownLatch(1)
        saved.save(SavingPlace.prepare(context, waitsFor = placeIsReady))
        saved.close()
        assertThat(files()).hasSize(1)
        // The copy gets to its place although the screen is closed, and a message tells so
        placeIsReady.countDown()
        awaitNoFiles()
        assertThat(toldLater).containsExactly(uiText(R.string.export_saved))
        assertThat(SavingPlace.content).isEqualTo("tables")

        val sent = viewModel()
        sent.createFile()
        val address = checkNotNull(sent.send())
        assertThat(address.lastPathSegment).isEqualTo("tables.zip")
        sent.close()
        runBlocking { delay(100) }
        assertThat(files()).hasSize(1)
    }

    @Test
    fun `after Android has closed the app, the file is still there to be saved`() {
        val savedState = SavedStateHandle()
        val before = viewModel(savedState)
        before.chooseWallets(setOf("bank"))
        before.choosePeriod(ExportPeriod.LAST_YEAR)
        val file = before.createFile()
        val kept = savedState.afterProcessDeath()
        // It can also close the screen alone, and that must not take the file away
        before.close()

        val after = viewModel(kept)
        assertThat(after.state.step).isEqualTo(ExportStep.READY)
        assertThat(after.state.file).isEqualTo(file)
        assertThat(after.state.chosenWalletIds).containsExactly("bank")
        assertThat(after.state.period).isEqualTo(ExportPeriod.LAST_YEAR)
        after.save(SavingPlace.prepare(context))
        assertThat(after.await { !it.isSaving }.message).isEqualTo(uiText(R.string.export_saved))

        // Now it is the user who leaves
        after.close()
        awaitNoFiles()
    }

    @Test
    fun `a file that is gone meanwhile can be created again`() {
        val savedState = SavedStateHandle()
        val viewModel = viewModel(savedState)
        viewModel.choosePeriod(ExportPeriod.THIS_YEAR)
        viewModel.createFile()
        folder.deleteAll()

        val again = viewModel(savedState.afterProcessDeath())
        assertThat(again.state.message).isEqualTo(uiText(R.string.export_gone))
        assertThat(again.state.step).isEqualTo(ExportStep.CHOICE)
        assertThat(again.state.period).isEqualTo(ExportPeriod.THIS_YEAR)

        assertThat(viewModel.send()).isNull()
        assertThat(viewModel.state.message).isEqualTo(uiText(R.string.export_gone))
        assertThat(viewModel.state.step).isEqualTo(ExportStep.CHOICE)
        assertThat(viewModel.nameForSaving()).isNull()
        // It went while the user was choosing a place for it. No empty file stays there
        viewModel.save(SavingPlace.prepare(context))
        assertThat(viewModel.state.isSaving).isFalse()
        runBlocking { withTimeout(20_000) { while (!SavingPlace.isDeleted) delay(5) } }

        viewModel.createFile()
        assertThat(viewModel.nameForSaving()).isEqualTo("tables.zip")
    }
}
