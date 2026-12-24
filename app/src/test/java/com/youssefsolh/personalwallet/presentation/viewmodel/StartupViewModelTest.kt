package com.youssefsolh.personalwallet.presentation.viewmodel

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.backup.AutoBackupInterval
import com.youssefsolh.personalwallet.data.backup.AutoBackupScheduler
import com.youssefsolh.personalwallet.data.backup.AutoBackupSettings
import com.youssefsolh.personalwallet.data.local.DatabaseKeyException
import com.youssefsolh.personalwallet.data.local.DatabaseOpener
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.data.util.CsvExporter
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.SkippedRate
import com.youssefsolh.personalwallet.domain.model.User
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.domain.repository.AuthRepository
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.usecase.AddDueTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.CheckDataUseCase
import com.youssefsolh.personalwallet.domain.usecase.UpdateExchangeRatesUseCase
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
    private val session = MutableStateFlow<User?>(null)
    private val auth: AuthRepository = mockk()
    private val addDue: AddDueTransactionsUseCase = mockk()
    private val backups: BackupRepository = mockk(relaxed = true)
    private val updateRates: UpdateExchangeRatesUseCase = mockk()
    private val preferences: UserPreferences = mockk(relaxed = true)
    private val scheduler: AutoBackupScheduler = mockk(relaxed = true)
    private val exports: CsvExporter = mockk(relaxed = true)
    private val checkData: CheckDataUseCase = mockk()
    private val chores = ChoreSignal()
    private val opener: DatabaseOpener = mockk(relaxed = true)
    private val photos: AttachmentRepository = mockk(relaxed = true)

    private val alex = User(id = "alex", email = "", displayName = null)
    private val weekly = AutoBackupSettings(AutoBackupInterval.WEEKLY)

    @Before
    fun setup() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { database.get() } returns mockk(relaxed = true)
        every { auth.getCurrentUser() } returns session
        coEvery { auth.restoreSession() } answers { session.value }
        coEvery { addDue(any()) } returns Result.success(0)
        coEvery { checkData(any()) } returns Result.success(Unit)
        every { preferences.autoRates } returns flowOf(false)
        every { preferences.ratesTriedAt } returns flowOf(null)
        every { preferences.autoBackup(any()) } returns flowOf(AutoBackupSettings())
        every { preferences.autoBackup("alex") } returns flowOf(weekly)
    }

    private val viewModels = mutableListOf<StartupViewModel>()

    @After
    fun tearDown() {
        viewModels.forEach { it.finish() }
        Dispatchers.resetMain()
    }

    private fun start(): StartupViewModel {
        val viewModel = StartupViewModel(
            database, auth, addDue, backups, updateRates, preferences, scheduler, exports, checkData, chores,
            mockk(relaxed = true), opener, photos
        )
        viewModels += viewModel
        return viewModel.also(::waitUntilLoaded)
    }

    private fun waitUntilLoaded(viewModel: StartupViewModel) {
        runBlocking { withTimeout(WAIT) { viewModel.state.first { it != StartupState.Loading } } }
    }

    @Test
    fun `a database that can not be opened is reported, and nothing else runs`() {
        every { database.get() } throws IllegalStateException("file is not a database")
        session.value = alex
        assertThat(start().state.value).isEqualTo(StartupState.Failed)
        coVerify(exactly = 0) { addDue(any()) }
    }

    @Test
    fun `it can be tried again without starting the app anew`() {
        every { database.get() } throws DatabaseKeyException("The Keystore does not answer")
        session.value = alex
        val viewModel = start()
        viewModel.open()
        waitUntilLoaded(viewModel)
        assertThat(viewModel.state.value).isEqualTo(StartupState.Failed)

        every { database.get() } returns mockk(relaxed = true)
        viewModel.open()
        waitUntilLoaded(viewModel)
        assertThat(viewModel.state.value).isEqualTo(StartupState.Ready(signedIn = true))
        coVerify(timeout = WAIT, exactly = 1) { addDue(any()) }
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
        val viewModel = start()
        assertThat(viewModel.state.value).isEqualTo(StartupState.Failed)

        viewModel.startEmpty()
        waitUntilLoaded(viewModel)
        assertThat(viewModel.state.value).isEqualTo(StartupState.Ready(signedIn = false))
    }

    @Test
    fun `chores run for whoever is signed in, and each time the app is shown`() {
        val viewModel = start()
        assertThat(viewModel.state.value).isEqualTo(StartupState.Ready(signedIn = false))
        coVerify(exactly = 0) { addDue(any()) }

        session.value = alex
        coVerify(timeout = WAIT, exactly = 1) { addDue(any()) }
        viewModel.onAppShown()
        coVerify(timeout = WAIT, exactly = 2) { addDue(any()) }
    }

    @Test
    fun `old exports and replaced data are cleared away, whether or not someone is signed in`() {
        every { preferences.autoRates } returns flowOf(true)
        val viewModel = start()
        coVerify(timeout = WAIT, exactly = 1) { backups.deleteExpiredReplacedData(any()) }
        coVerify(timeout = WAIT, exactly = 1) { exports.deleteOld() }
        viewModel.onAppShown()
        coVerify(timeout = WAIT, exactly = 2) { exports.deleteOld() }
        coVerify(exactly = 0) { addDue(any()) }
        coVerify(exactly = 0) { updateRates(any()) }

        session.value = alex
        coVerify(timeout = WAIT, exactly = 3) { backups.deleteExpiredReplacedData(any()) }
        coVerify(timeout = WAIT, exactly = 3) { exports.deleteOld() }
    }

    @Test
    fun `photos that nothing needs go after the data they belonged to, whether or not someone is signed in`() {
        start()
        coVerify(timeout = WAIT) { photos.clearAway(any()) }
        coVerifyOrder {
            backups.deleteExpiredReplacedData(any())
            photos.clearAway(any())
        }
    }

    @Test
    fun `old exports go even when clearing replaced data fails`() {
        coEvery { backups.deleteExpiredReplacedData(any()) } throws IllegalStateException("database is locked")
        start()
        coVerify(timeout = WAIT) { exports.deleteOld() }
    }

    @Test
    fun `automatic backups follow the account`() {
        session.value = alex
        start()
        verify(timeout = WAIT) { scheduler.apply(weekly) }
        session.value = null
        verify(timeout = WAIT) { scheduler.apply(AutoBackupSettings()) }
    }

    @Test
    fun `screens are told when something was added`() {
        coEvery { addDue(any()) } returns Result.success(1)
        session.value = alex
        start()
        runBlocking { withTimeout(WAIT) { chores.finished.first { it == 1 } } }
    }

    @Test
    fun `the data is checked, and a check that fails does not keep the rest from running`() {
        coEvery { checkData(any()) } returns Result.failure(IllegalStateException("disk"))
        every { preferences.autoRates } returns flowOf(true)
        coEvery { updateRates(any()) } returns Result.success(mockk())
        session.value = alex
        start()
        coVerify(timeout = WAIT) { checkData(any()) }
        coVerify(timeout = WAIT) { updateRates(any()) }
    }

    @Test
    fun `without a rate for the default currency the service is not asked again right away`() {
        every { preferences.autoRates } returns flowOf(true)
        coEvery { updateRates(any()) } returns Result.failure(DomainException(DomainError.DEFAULT_CURRENCY_HAS_NO_ONLINE_RATE))
        session.value = alex
        start()
        coVerify(timeout = WAIT) { preferences.setRatesTriedAt(any()) }
        coVerify(exactly = 0) { preferences.setRatesUpdatedAt(any(), any()) }
    }

    /** Remembers the time of the last attempt, as the real settings do. */
    private val ratesTriedAt = MutableStateFlow<Long?>(null)

    private fun turnOnAutoRates() {
        every { preferences.autoRates } returns flowOf(true)
        every { preferences.ratesTriedAt } returns ratesTriedAt
        coEvery { preferences.setRatesTriedAt(any()) } answers { ratesTriedAt.value = firstArg() }
        coEvery { preferences.setRatesUpdatedAt(any(), any()) } answers { ratesTriedAt.value = firstArg() }
        session.value = alex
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
        coVerify(timeout = WAIT, exactly = 2) { addDue(any()) }
        coVerify(exactly = 1) { updateRates(any()) }
    }

    @Test
    fun `without a connection the attempt does not count`() {
        turnOnAutoRates()
        ratesTriedAt.value = 7L
        coEvery { updateRates(any()) } returns Result.failure(IllegalStateException("wrapped", UnknownHostException("host")))
        val viewModel = start()
        coVerify(timeout = WAIT) { preferences.setRatesTriedAt(7L) }
        assertThat(ratesTriedAt.value).isEqualTo(7L)

        viewModel.onAppShown()
        coVerify(timeout = WAIT, exactly = 2) { updateRates(any()) }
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
        coVerify(timeout = WAIT, exactly = 2) { addDue(any()) }
        coVerify(exactly = 1) { updateRates(any()) }
    }

    @Test
    fun `rates that were skipped are kept for the screen with the currencies`() {
        turnOnAutoRates()
        val skipped = listOf(SkippedRate("LBP", "USD", BigDecimal("89500")))
        coEvery { updateRates(any()) } returns
            Result.success(UpdateExchangeRatesUseCase.Outcome(updated = 1, unknown = emptyList(), skipped = skipped))
        start()
        coVerify(timeout = WAIT, exactly = 1) { preferences.setRatesUpdatedAt(any(), skipped) }
    }

    private companion object {
        const val WAIT = 5_000L
    }
}
