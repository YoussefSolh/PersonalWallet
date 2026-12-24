package com.youssefsolh.personalwallet.presentation.viewmodel

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.backup.AutoBackupInterval
import com.youssefsolh.personalwallet.data.backup.AutoBackupScheduler
import com.youssefsolh.personalwallet.data.backup.AutoBackupSettings
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.SkippedRate
import com.youssefsolh.personalwallet.domain.model.User
import com.youssefsolh.personalwallet.domain.repository.AuthRepository
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.usecase.AddDueTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.UpdateExchangeRatesUseCase
import dagger.Lazy
import io.mockk.coEvery
import io.mockk.coVerify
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
    private val chores = ChoreSignal()

    private val alex = User(id = "alex", email = "", displayName = null, photoUrl = null)
    private val weekly = AutoBackupSettings(AutoBackupInterval.WEEKLY)

    @Before
    fun setup() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { database.get() } returns mockk()
        every { auth.getCurrentUser() } returns session
        coEvery { auth.restoreSession() } answers { session.value }
        coEvery { addDue(any()) } returns Result.success(0)
        every { preferences.autoRates } returns flowOf(false)
        every { preferences.ratesTriedAt } returns flowOf(null)
        every { preferences.autoBackup(any()) } returns flowOf(AutoBackupSettings())
        every { preferences.autoBackup("alex") } returns flowOf(weekly)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun start(): StartupViewModel {
        val viewModel = StartupViewModel(
            database, auth, addDue, backups, updateRates, preferences, scheduler, mockk(relaxed = true), chores, mockk(relaxed = true)
        )
        runBlocking { withTimeout(WAIT) { viewModel.state.first { it != StartupState.Loading } } }
        return viewModel
    }

    @Test
    fun `a database that can not be opened is reported, and nothing else runs`() {
        every { database.get() } throws IllegalStateException("file is not a database")
        session.value = alex
        assertThat(start().state.value).isEqualTo(StartupState.Failed)
        coVerify(exactly = 0) { addDue(any()) }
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
