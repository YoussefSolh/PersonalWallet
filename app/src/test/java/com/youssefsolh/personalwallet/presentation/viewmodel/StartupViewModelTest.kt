package com.youssefsolh.personalwallet.presentation.viewmodel

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.backup.AutoBackupScheduler
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.usecase.AddDueTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.SetUpUseCase
import com.youssefsolh.personalwallet.domain.usecase.UpdateExchangeRatesUseCase
import dagger.Lazy
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
    private val chores = ChoreSignal()

    @Before
    fun setup() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { database.get() } returns mockk()
        coEvery { owner.id() } returns "guest_1"
        coEvery { setUp.isNeeded() } returns false
        coEvery { addDue(any()) } returns Result.success(0)
        every { preferences.autoRates } returns flowOf(false)
        every { preferences.ratesTriedAt } returns flowOf(null)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun start(): StartupViewModel {
        val viewModel = StartupViewModel(
            database, owner, setUp, addDue, backups, updateRates, preferences, scheduler, mockk(relaxed = true), chores, mockk(relaxed = true)
        )
        runBlocking { withTimeout(WAIT) { viewModel.state.first { it != StartupState.Loading } } }
        return viewModel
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

    @Test
    fun `an app that was not set up yet begins on its first screen`() {
        coEvery { setUp.isNeeded() } returns true
        assertThat(start().state.value).isEqualTo(StartupState.Ready(needsSetUp = true))
    }

    @Test
    fun `a database that can not be opened is reported, and nothing else runs`() {
        every { database.get() } throws IllegalStateException("file is not a database")
        assertThat(start().state.value).isEqualTo(StartupState.Failed)
        coVerify(exactly = 0) { owner.id() }
        coVerify(exactly = 0) { addDue(any()) }
        coVerify(exactly = 0) { scheduler.scheduleAll() }
    }

    @Test
    fun `chores run at the start and each time the app is shown again`() {
        val viewModel = start()
        coVerify(timeout = WAIT, exactly = 1) { addDue(any()) }
        viewModel.onAppShown()
        coVerify(timeout = WAIT, exactly = 2) { addDue(any()) }
    }

    @Test
    fun `automatic backups are scheduled once, and a failure there stops nothing`() {
        coEvery { scheduler.scheduleAll() } throws IllegalStateException("no work manager")
        val viewModel = start()
        viewModel.onAppShown()
        coVerify(timeout = WAIT, exactly = 2) { addDue(any()) }
        coVerify(exactly = 1) { scheduler.scheduleAll() }
    }

    @Test
    fun `screens are told when something was added`() {
        coEvery { addDue(any()) } returns Result.success(1)
        start()
        runBlocking { withTimeout(WAIT) { chores.finished.first { it == 1 } } }
    }

    @Test
    fun `without a rate for the default currency the service is not asked again right away`() {
        every { preferences.autoRates } returns flowOf(true)
        coEvery { updateRates(any()) } returns Result.failure(DomainException(DomainError.DEFAULT_CURRENCY_HAS_NO_ONLINE_RATE))
        start()
        coVerify(timeout = WAIT) { preferences.setRatesTriedAt(any()) }
        coVerify(exactly = 0) { preferences.setRatesUpdatedAt(any()) }
    }

    private companion object {
        const val WAIT = 5_000L
    }
}
