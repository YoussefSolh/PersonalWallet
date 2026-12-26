package com.youssefsolh.personalwallet.presentation.viewmodel

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.backup.AutoBackupScheduler
import com.youssefsolh.personalwallet.data.crash.CrashNotes
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.DatabaseKeyException
import com.youssefsolh.personalwallet.data.local.DatabaseOpener
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.data.util.CsvExporter
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.DailyWorkTimes
import com.youssefsolh.personalwallet.domain.model.SkippedRate
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.repository.DeletionNote
import com.youssefsolh.personalwallet.domain.repository.UnfinishedDeletion
import com.youssefsolh.personalwallet.domain.usecase.AddDueTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.CheckDataUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteAllUserDataUseCase
import com.youssefsolh.personalwallet.domain.usecase.SetUpUseCase
import com.youssefsolh.personalwallet.domain.usecase.UpdateExchangeRatesUseCase
import com.youssefsolh.personalwallet.domain.util.FirstContent
import com.youssefsolh.personalwallet.testutil.FakeDailyWork
import com.youssefsolh.personalwallet.testutil.eventually
import com.youssefsolh.personalwallet.testutil.finish
import dagger.Lazy
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.math.BigDecimal
import java.net.UnknownHostException

/** In real time, because the database is opened on a real background thread. */
@OptIn(ExperimentalCoroutinesApi::class)
class StartupViewModelTest {

    private val database: Lazy<WalletDatabase> = mockk()
    private val owner: DataOwner = mockk()
    private val setUp: SetUpUseCase = mockk()
    private val addDue: AddDueTransactionsUseCase = mockk()
    private val backups: BackupRepository = mockk(relaxed = true)
    private val updateRates: UpdateExchangeRatesUseCase = mockk()
    private val preferences: UserPreferences = mockk(relaxed = true)
    private val scheduler: AutoBackupScheduler = mockk(relaxed = true)
    private val exports: CsvExporter = mockk(relaxed = true)
    private val checkData: CheckDataUseCase = mockk()
    private val chores = ChoreSignal()
    private val opener: DatabaseOpener = mockk(relaxed = true)
    private val crashNotes: CrashNotes = mockk(relaxed = true)
    private val photos: AttachmentRepository = mockk(relaxed = true)
    private val deletion: DeleteAllUserDataUseCase = mockk()
    private val note: DeletionNote = mockk()
    private val dailyWork = FakeDailyWork()

    @Before
    fun setup() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { database.get() } returns mockk(relaxed = true)
        coEvery { note.read() } returns null
        coEvery { deletion.finish() } returns Result.success(Unit)
        coEvery { owner.id() } returns "guest_1"
        coEvery { setUp.isNeeded() } returns false
        coEvery { addDue(any()) } returns Result.success(0)
        coEvery { checkData(any()) } returns Result.success(Unit)
        every { preferences.autoRates } returns flowOf(false)
        every { preferences.ratesTriedAt } returns flowOf(null)
    }

    private val viewModels = mutableListOf<StartupViewModel>()

    @After
    fun tearDown() {
        viewModels.forEach { it.finish() }
        Dispatchers.resetMain()
    }

    /** By default nothing waits for a first screen, because there is none here. */
    private fun start(firstContent: FirstContent = FirstContent(longestWait = 0, pause = 0)): StartupViewModel {
        val viewModel = StartupViewModel(database, owner, setUp, opener, crashNotes, note, { deletion }) {
            StartupChores(
                addDue, backups, updateRates, preferences, scheduler, exports, checkData, chores, mockk(relaxed = true), photos, opener,
                firstContent, dailyWork
            )
        }
        viewModels += viewModel
        return viewModel.also(::waitUntilLoaded)
    }

    private fun waitUntilLoaded(viewModel: StartupViewModel) {
        runBlocking { withTimeout(WAIT) { viewModel.state.first { it != StartupState.Loading } } }
    }

    @Test
    fun `whose data it is, is settled before any screen is shown`() {
        assertThat(start().state.value).isEqualTo(StartupState.Ready(needsSetUp = false))
        coVerifyOrder {
            database.get()
            owner.id()
            setUp.isNeeded()
        }
    }

    /** Before anybody asks whose data there is: they would hear of some that is to go. */
    @Test
    fun `a deletion of all data that was cut short is finished before any screen is shown`() {
        coEvery { note.read() } returns UnfinishedDeletion(givesBackPermission = false)
        assertThat(start().state.value).isEqualTo(StartupState.Ready(needsSetUp = false))
        coVerifyOrder {
            database.get()
            deletion.finish()
            owner.id()
            setUp.isNeeded()
        }

        coEvery { deletion.finish() } returns Result.failure(IOException("No space left on device"))
        val viewModel = start()
        assertThat(viewModel.state.value).isEqualTo(StartupState.Ready(needsSetUp = false, isSomethingLeft = true))
        viewModel.onUnfinishedDeletionSeen()
        assertThat(viewModel.state.value).isEqualTo(StartupState.Ready(needsSetUp = false))
    }

    @Test
    fun `without such a note there is nothing to finish, and nothing is made for it`() {
        start()
        coVerify(exactly = 0) { deletion.finish() }
    }

    @Test
    fun `an app that was not set up yet begins on its first screen`() {
        coEvery { setUp.isNeeded() } returns true
        assertThat(start().state.value).isEqualTo(StartupState.Ready(needsSetUp = true))
    }

    @Test
    fun `the reason is kept for a report, but not needed to go on`() {
        every { database.get() } throws IllegalStateException("file is not a database")
        every { crashNotes.record(any()) } throws IOException("No space left on device")
        assertThat(start().state.value).isEqualTo(StartupState.Failed)
        verify(exactly = 1) { crashNotes.record(match { it.message == "file is not a database" }) }
    }

    @Test
    fun `it can be tried again without starting the app anew`() {
        every { database.get() } throws DatabaseKeyException("The Keystore does not answer")
        val viewModel = start()
        viewModel.open()
        waitUntilLoaded(viewModel)
        assertThat(viewModel.state.value).isEqualTo(StartupState.Failed)

        every { database.get() } returns mockk(relaxed = true)
        viewModel.open()
        waitUntilLoaded(viewModel)
        assertThat(viewModel.state.value).isEqualTo(StartupState.Ready(needsSetUp = false))
        eventually { coVerify(exactly = 1) { addDue(any()) } }
        verify(exactly = 0) { opener.setAside() }
    }

    @Test
    fun `starting empty sets the old data aside before it opens a new database`() {
        var isSetAside = false
        val emptyDatabase: WalletDatabase = mockk(relaxed = true)
        every { opener.setAside() } answers { isSetAside = true }
        every { database.get() } answers {
            if (isSetAside) emptyDatabase else throw DatabaseKeyException("The Keystore does not answer")
        }
        coEvery { setUp.isNeeded() } returns true
        val viewModel = start()
        assertThat(viewModel.state.value).isEqualTo(StartupState.Failed)

        viewModel.startEmpty()
        waitUntilLoaded(viewModel)
        // Which is the first screen, where a backup can be restored
        assertThat(viewModel.state.value).isEqualTo(StartupState.Ready(needsSetUp = true))
    }

    @Test
    fun `a database that can not be opened is reported, and nothing else runs`() {
        every { database.get() } throws IllegalStateException("file is not a database")
        assertThat(start().state.value).isEqualTo(StartupState.Failed)
        coVerify(exactly = 0) { owner.id() }
        coVerify(exactly = 0) { addDue(any()) }
        coVerify(exactly = 0) { scheduler.scheduleAll() }
    }

    /** The rates come last. When the step before them has been seen, they would follow at once if they did. */
    private fun waitForMore() = Thread.sleep(200)

    @Test
    fun `chores run at the start and each time the app is shown again`() {
        val viewModel = start()
        eventually { coVerify(exactly = 1) { addDue(any()) } }
        viewModel.onAppShown()
        eventually { coVerify(exactly = 2) { addDue(any()) } }
    }

    @Test
    fun `automatic backups are scheduled once, and a failure there stops nothing`() {
        coEvery { scheduler.scheduleAll() } throws IllegalStateException("no work manager")
        val viewModel = start()
        eventually { coVerify(exactly = 1) { addDue(any()) } }
        viewModel.onAppShown()
        eventually { coVerify(exactly = 2) { addDue(any()) } }
        coVerify(exactly = 1) { scheduler.scheduleAll() }
    }

    @Test
    fun `what nobody sees waits for the first screen, and what is due does not`() {
        val firstContent = FirstContent(longestWait = 60_000, pause = 0)
        start(firstContent)
        coVerify(timeout = WAIT, exactly = 1) { addDue(any()) }
        coVerify(exactly = 0) { scheduler.scheduleAll() }
        coVerify(exactly = 0) { backups.deleteExpiredReplacedData(any()) }
        coVerify(exactly = 0) { checkData(any()) }

        firstContent.onReady()
        coVerify(timeout = WAIT, exactly = 1) { scheduler.scheduleAll() }
        coVerify(timeout = WAIT, exactly = 1) { checkData(any()) }
    }

    @Test
    fun `backups are scheduled by the next run when the app is shown again meanwhile`() {
        val asked = MutableStateFlow(0)
        coEvery { scheduler.scheduleAll() } coAnswers { if (asked.value++ == 0) awaitCancellation() }
        val viewModel = start()
        runBlocking { withTimeout(WAIT) { asked.first { it == 1 } } }
        viewModel.onAppShown()
        coVerify(timeout = WAIT, exactly = 1) { exports.deleteOld() }
        assertThat(asked.value).isEqualTo(2)
    }

    @Test
    fun `photos that nothing needs go after the data they belonged to`() {
        start()
        eventually { coVerify { photos.clearAway(any()) } }
        coVerifyOrder {
            backups.deleteExpiredReplacedData(any())
            photos.clearAway(any())
        }
    }

    @Test
    fun `old exports and replaced data are cleared away each time the app is shown`() {
        val viewModel = start()
        eventually { coVerify(exactly = 1) { backups.deleteExpiredReplacedData(any()) } }
        eventually { coVerify(exactly = 1) { exports.deleteOld() } }
        viewModel.onAppShown()
        eventually { coVerify(exactly = 2) { backups.deleteExpiredReplacedData(any()) } }
        eventually { coVerify(exactly = 2) { exports.deleteOld() } }
    }

    @Test
    fun `old exports go even when clearing replaced data fails`() {
        coEvery { backups.deleteExpiredReplacedData(any()) } throws IllegalStateException("database is locked")
        start()
        eventually { coVerify { exports.deleteOld() } }
    }

    @Test
    fun `screens are told when something was added`() {
        coEvery { addDue(any()) } returns Result.success(1)
        start()
        runBlocking { withTimeout(WAIT) { chores.finished.first { it == 1 } } }
    }

    @Test
    fun `the data is checked, and a check that fails does not keep the rest from running`() {
        coEvery { checkData(any()) } returns Result.failure(IllegalStateException("disk"))
        every { preferences.autoRates } returns flowOf(true)
        coEvery { updateRates(any()) } returns Result.success(mockk())
        start()
        eventually { coVerify { checkData(any()) } }
        eventually { coVerify { updateRates(any()) } }
    }

    @Test
    fun `without a rate for the default currency the service is not asked again right away`() {
        every { preferences.autoRates } returns flowOf(true)
        coEvery { updateRates(any()) } returns Result.failure(DomainException(DomainError.DEFAULT_CURRENCY_HAS_NO_ONLINE_RATE))
        start()
        eventually { coVerify { updateRates(any()) } }
        waitForMore()
        coVerify { preferences.setRatesTriedAt(any()) }
        coVerify(exactly = 0) { preferences.setRatesUpdatedAt(any(), any()) }
    }

    /** Remembers the time of the last attempt, as the real settings do. */
    private val ratesTriedAt = MutableStateFlow<Long?>(null)

    private fun turnOnAutoRates() {
        every { preferences.autoRates } returns flowOf(true)
        every { preferences.ratesTriedAt } returns ratesTriedAt
        coEvery { preferences.setRatesTriedAt(any()) } coAnswers {
            // They are written on another thread, which nobody gets to who has been stopped
            yield()
            ratesTriedAt.value = firstArg()
        }
        coEvery { preferences.setRatesUpdatedAt(any(), any()) } answers { ratesTriedAt.value = firstArg() }
    }

    @Test
    fun `an attempt is noted before there is an answer, which may be the end of the app`() {
        turnOnAutoRates()
        val notedWhenAsking = CompletableDeferred<Long?>()
        coEvery { updateRates(any()) } coAnswers {
            notedWhenAsking.complete(ratesTriedAt.value)
            awaitCancellation()
        }
        start()
        val noted = runBlocking { withTimeout(WAIT) { notedWhenAsking.await() } }
        assertThat(noted).isNotNull()

        // The app starts again, and the day is not over
        coVerify(exactly = 1) { updateRates(any()) }
        start()
        eventually { coVerify(exactly = 2) { checkData(any()) } }
        waitForMore()
        coVerify(exactly = 1) { updateRates(any()) }
    }

    @Test
    fun `without a connection the attempt does not count`() {
        turnOnAutoRates()
        ratesTriedAt.value = 7L
        coEvery { updateRates(any()) } returns Result.failure(IllegalStateException("wrapped", UnknownHostException("host")))
        val viewModel = start()
        eventually { coVerify { preferences.setRatesTriedAt(7L) } }
        assertThat(ratesTriedAt.value).isEqualTo(7L)

        viewModel.onAppShown()
        eventually { coVerify(exactly = 2) { updateRates(any()) } }
    }

    @Test
    fun `leaving the app during the download does not use up the attempt`() {
        turnOnAutoRates()
        val asked = MutableStateFlow(0)
        coEvery { updateRates(any()) } coAnswers {
            asked.value++
            awaitCancellation()
        }
        val viewModel = start()
        runBlocking { withTimeout(WAIT) { asked.first { it == 1 } } }

        viewModel.onAppShown()
        runBlocking { withTimeout(WAIT) { asked.first { it == 2 } } }
    }

    @Test
    fun `any other failure waits for the next day`() {
        turnOnAutoRates()
        coEvery { updateRates(any()) } returns Result.failure(IOException("The rates service answered 503"))
        val viewModel = start()
        runBlocking { withTimeout(WAIT) { ratesTriedAt.first { it != null } } }

        viewModel.onAppShown()
        eventually { coVerify(exactly = 2) { checkData(any()) } }
        waitForMore()
        coVerify(exactly = 1) { updateRates(any()) }
    }

    @Test
    fun `rates that were skipped are kept for the screen with the currencies`() {
        turnOnAutoRates()
        val skipped = listOf(SkippedRate("LBP", "USD", BigDecimal("89500")))
        coEvery { updateRates(any()) } returns
            Result.success(UpdateExchangeRatesUseCase.Outcome(updated = 1, unknown = emptyList(), skipped = skipped))
        start()
        eventually { coVerify(exactly = 1) { preferences.setRatesUpdatedAt(any(), skipped) } }
    }

    private companion object {
        const val WAIT = 5_000L
    }

    @Test
    fun `nothing is cleared away on the day of a gap that may come from a wrong clock`() {
        dailyWork.times.value = DailyWorkTimes(gapSeenAt = System.currentTimeMillis() - 1_000)
        start()
        // The backups are planned right before
        coVerify(timeout = WAIT) { opener.replacePassword() }
        coVerify(timeout = WAIT) { preferences.autoRates }
        coVerify(exactly = 0) { backups.deleteExpiredReplacedData(any()) }
        coVerify(exactly = 0) { checkData(any()) }
        coVerify(exactly = 0) { photos.clearAway(any()) }
    }
}
