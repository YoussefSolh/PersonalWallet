package com.youssefsolh.personalwallet.presentation.viewmodel

import android.util.Log
import com.youssefsolh.personalwallet.data.backup.AutoBackupScheduler
import com.youssefsolh.personalwallet.data.local.DatabaseOpener
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.data.util.CsvExporter
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.repository.DailyWorkStore
import com.youssefsolh.personalwallet.domain.usecase.AddDueTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.CheckDataUseCase
import com.youssefsolh.personalwallet.domain.usecase.RateUpdateRule
import com.youssefsolh.personalwallet.domain.usecase.UpdateExchangeRatesUseCase
import com.youssefsolh.personalwallet.domain.util.FirstContent
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.ui.common.isConnectionProblem
import com.youssefsolh.personalwallet.widget.BalanceWidgetUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Small chores that go with opening the app: adding recurring transactions that are due, clearing away data and files
 * that are no longer needed, the monthly check of the data, and, if the user wants it, the daily rates. A failure is
 * logged and tried again next time.
 *
 * Nobody waits for any of it, but the database does one thing at a time. So most of it only begins once the first
 * screen has what it shows, see [FirstContent].
 */
class StartupChores @Inject constructor(
    private val addDueTransactionsUseCase: AddDueTransactionsUseCase,
    private val backupRepository: BackupRepository,
    private val updateExchangeRatesUseCase: UpdateExchangeRatesUseCase,
    private val userPreferences: UserPreferences,
    private val autoBackupScheduler: AutoBackupScheduler,
    private val csvExporter: CsvExporter,
    private val checkData: CheckDataUseCase,
    private val choreSignal: ChoreSignal,
    private val balanceWidgetUpdater: BalanceWidgetUpdater,
    private val attachmentRepository: AttachmentRepository,
    private val databaseOpener: DatabaseOpener,
    private val firstContent: FirstContent,
    private val dailyWork: DailyWorkStore
) {
    private var areBackupsScheduled = false

    /** Each time the app comes to the front. */
    suspend fun run() {
        val now = System.currentTimeMillis()
        // What is due today belongs on the first screen, and mostly there is nothing
        addDueTransactions(now)
        firstContent.await()

        if (!areBackupsScheduled) {
            // Once after the start is enough: Android may have forgotten them, after "Force stop" for example
            resultOf { autoBackupScheduler.scheduleAll() }
                .onFailure { Log.w(TAG, "Scheduling automatic backups failed", it) }
            // Not before. When the app is shown again meanwhile, this run ends here and the next one does it
            areBackupsScheduled = true
        }
        resultOf { withContext(Dispatchers.IO) { databaseOpener.replacePassword() } }
            .onFailure { Log.w(TAG, "Making the next start quicker failed", it) }
        resultOf { userPreferences.forgetOldNotes() }
            .onFailure { Log.w(TAG, "Removing old notes failed", it) }
        // With a clock that has jumped ahead everything would seem to be old
        if (resultOf { dailyWork.times.first().mayClearAway(now) }.getOrDefault(false)) clearAway(now)

        // Last, because it can take as long as the network does
        resultOf { updateRates(now) }
            .onFailure { Log.w(TAG, "Updating exchange rates failed", it) }
    }

    private suspend fun clearAway(now: Long) {
        resultOf { backupRepository.deleteExpiredReplacedData(now) }
            .onFailure { Log.w(TAG, "Deleting replaced data failed", it) }
        resultOf { csvExporter.deleteOld() }
            .onFailure { Log.w(TAG, "Deleting old exports failed", it) }
        checkData(now)
            .onFailure { Log.w(TAG, "Checking the data failed", it) }
        // After the data that restores replaced and what the user deleted long ago, whose photos go with them
        resultOf { attachmentRepository.clearAway(now) }
            .onFailure { Log.w(TAG, "Clearing away photos failed", it) }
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

    private companion object {
        const val TAG = "StartupChores"
    }
}
