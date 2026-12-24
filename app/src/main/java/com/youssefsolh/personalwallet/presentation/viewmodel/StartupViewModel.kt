package com.youssefsolh.personalwallet.presentation.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.data.backup.AutoBackupScheduler
import com.youssefsolh.personalwallet.data.backup.AutoBackupSettings
import com.youssefsolh.personalwallet.data.local.DatabaseOpener
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.data.util.CsvExporter
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.domain.repository.AuthRepository
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.usecase.AddDueTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.CheckDataUseCase
import com.youssefsolh.personalwallet.domain.usecase.RateUpdateRule
import com.youssefsolh.personalwallet.domain.usecase.UpdateExchangeRatesUseCase
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.ui.common.isConnectionProblem
import com.youssefsolh.personalwallet.widget.BalanceWidgetUpdater
import dagger.Lazy
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

sealed interface StartupState {
    data object Loading : StartupState

    /** The database is open. [signedIn] decides whether the app starts on Home or on the sign-in screen. */
    data class Ready(val signedIn: Boolean) : StartupState

    /**
     * The database could not be opened, and nothing was changed. The reason is logged; the screen shows a fixed
     * explanation and offers [StartupViewModel.open] and [StartupViewModel.startEmpty].
     */
    data object Failed : StartupState
}

/**
 * Opens the encrypted database (key derivation and migrations) off the main thread
 * and restores the previous session before the first screen is shown.
 */
@HiltViewModel
class StartupViewModel @Inject constructor(
    private val database: Lazy<WalletDatabase>,
    private val authRepository: AuthRepository,
    private val addDueTransactionsUseCase: AddDueTransactionsUseCase,
    private val backupRepository: BackupRepository,
    private val updateExchangeRatesUseCase: UpdateExchangeRatesUseCase,
    private val userPreferences: UserPreferences,
    private val autoBackupScheduler: AutoBackupScheduler,
    private val csvExporter: CsvExporter,
    private val checkData: CheckDataUseCase,
    private val choreSignal: ChoreSignal,
    private val balanceWidgetUpdater: BalanceWidgetUpdater,
    private val databaseOpener: DatabaseOpener,
    private val attachmentRepository: AttachmentRepository
) : ViewModel() {

    private val _state = MutableStateFlow<StartupState>(StartupState.Loading)
    val state: StateFlow<StartupState> = _state.asStateFlow()

    /** Counts how often the app came to the front. */
    private val shown = MutableStateFlow(0)

    init {
        viewModelScope.launch {
            state.first { it is StartupState.Ready }
            combine(authRepository.getCurrentUser(), shown) { user, count -> user?.id to count }
                .collectLatest { (userId, _) ->
                    scheduleAutoBackup(userId)
                    runChores(isSignedIn = userId != null)
                }
        }
        open()
    }

    /** Opens the database, after a failure once more. That takes seconds when the Keystore does not answer. */
    fun open() = start(prepare = {})

    /** Goes on without the data that can't be opened. It is set aside, not deleted. */
    fun startEmpty() = start(prepare = databaseOpener::setAside)

    private fun start(prepare: () -> Unit) {
        viewModelScope.launch {
            _state.value = StartupState.Loading
            _state.value = try {
                withContext(Dispatchers.IO) {
                    prepare()
                    // Runs the migrations as well
                    database.get().openHelper.writableDatabase
                }
                val user = authRepository.restoreSession()
                StartupState.Ready(signedIn = user != null)
            } catch (e: Exception) {
                Log.e(TAG, "Startup failed", e)
                StartupState.Failed
            }
        }
    }

    private var backupScheduledFor: String? = null

    /** Each account decides for itself about automatic backups, and nobody signed in means none. */
    private suspend fun scheduleAutoBackup(userId: String?) {
        if (userId != null && userId == backupScheduledFor) return
        resultOf {
            autoBackupScheduler.apply(userId?.let { userPreferences.autoBackup(it).first() } ?: AutoBackupSettings())
            backupScheduledFor = userId
        }.onFailure { Log.w(TAG, "Scheduling automatic backups failed", it) }
    }

    /**
     * Small chores each time the app comes to the front and right after signing in or out. For
     * whoever is signed in: adding recurring transactions that are due, the monthly check of the
     * data and, if the user wants it, the daily rates. Always: clearing away data and files that are no longer needed,
     * because their owner may never sign in here again. A failure is logged and tried again
     * next time.
     */
    private suspend fun runChores(isSignedIn: Boolean) {
        val now = System.currentTimeMillis()
        if (isSignedIn) addDueTransactions(now)

        resultOf { backupRepository.deleteExpiredReplacedData(now) }
            .onFailure { Log.w(TAG, "Deleting replaced data failed", it) }
        resultOf { csvExporter.deleteOld() }
            .onFailure { Log.w(TAG, "Deleting old exports failed", it) }
        // After the data that restores replaced, whose photos go with it
        resultOf { attachmentRepository.clearAway(now) }
            .onFailure { Log.w(TAG, "Clearing away photos failed", it) }

        if (!isSignedIn) return
        checkData(now)
            .onFailure { Log.w(TAG, "Checking the data failed", it) }
        // Last, because it can take as long as the network does
        resultOf { updateRates(now) }
            .onFailure { Log.w(TAG, "Updating exchange rates failed", it) }
    }

    private suspend fun addDueTransactions(now: Long) {
        val added = addDueTransactionsUseCase(now)
            .onFailure { Log.w(TAG, "Adding recurring transactions failed", it) }
        // A failure may come after some were added
        if (added.getOrDefault(1) > 0) announceChanges()
    }

    private suspend fun updateRates(now: Long) {
        val lastTry = userPreferences.ratesTriedAt.first()
        if (!RateUpdateRule.isDue(userPreferences.autoRates.first(), lastTry, now)) return
        try {
            // Noted before there is an answer. One that ends the app must not do so at every start of the day
            userPreferences.setRatesTriedAt(now)
            val outcome = updateExchangeRatesUseCase(now).getOrThrow()
            userPreferences.setRatesUpdatedAt(now, outcome.skipped)
            announceChanges()
        } catch (e: Exception) {
            // There was no connection, or the app was left before the answer came: ask again next time.
            // After any other failure asking again today would change nothing
            if (e is CancellationException || e.isConnectionProblem()) {
                withContext(NonCancellable) { userPreferences.setRatesTriedAt(lastTry) }
            }
            throw e
        }
    }

    private fun announceChanges() {
        choreSignal.onFinished()
        balanceWidgetUpdater.updateSoon()
    }

    private var isFirstShow = true

    /** True the first time it is asked in the life of the app's process. */
    fun takeFirstShow(): Boolean = isFirstShow.also { isFirstShow = false }

    fun onAppShown() {
        shown.update { it + 1 }
    }

    private companion object {
        const val TAG = "StartupViewModel"
    }
}
