package com.youssefsolh.personalwallet.data.repository

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.data.local.BackupTimeStore
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.testutil.AppWithoutScreens
import io.mockk.mockk
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal

/**
 * Android can end the app at any moment. What it was writing in the database is then written as a
 * whole or not at all, but the settings are a file of their own. Between the two, nothing gets lost.
 */
@RunWith(RobolectricTestRunner::class)
class CutOffTest {

    @get:Rule
    val folder = TemporaryFolder()

    private class Ended : Error("The process has ended")

    /** The app that ends after it has written [steps] times. From then on it writes nothing at all. */
    private class EndingApp(private val app: AppWithoutScreens, private val steps: Int) {
        var written = 0
            private set

        private suspend fun <R> step(write: suspend () -> R): R {
            if (written >= steps) throw Ended()
            return write().also { written++ }
        }

        private val times = object : BackupTimeStore by app.preferences {
            override suspend fun setRestoreTime(userId: String, time: Long?) = step { app.preferences.setRestoreTime(userId, time) }
            override suspend fun setRestoreTimes(times: Map<String, Long?>, remindersBefore: Map<String, String?>) =
                step { app.preferences.setRestoreTimes(times, remindersBefore) }
            override suspend fun releaseAutoBackup() = step { app.preferences.releaseAutoBackup() }
        }
        private val runner = object : TransactionRunner {
            override suspend fun <R> runInTransaction(block: suspend () -> R): R = step { app.runner.runInTransaction(block) }
        }
        val backups: BackupRepository = with(app.database) {
            BackupRepositoryImpl(
                walletDao(), transactionDao(), categoryDao(), currencyDao(), budgetDao(), recurringTransactionDao(), personDebtDao(),
                attachmentDao(), debitCardDao(), savingsCircleDao(), loanDao(), belongingDao(), app.userData, mockk(), mockk(), app.owner, runner, times, app.reminders
            )
        }
    }

    private suspend fun AppWithoutScreens.spend(description: String) = addTransaction(
        Transaction(
            id = description, amount = BigDecimal.ONE, type = TransactionType.EXPENSE, description = description, categoryId = "expense_food",
            fromWalletId = wallets.getAllWallets().first().first().id, toWalletId = null
        )
    ).getOrThrow()

    /** What somebody would tell it by: what is written about its only transaction. */
    private suspend fun AppWithoutScreens.content(): String = transactions.getAllTransactions().first().single().description

    private suspend fun backupWith(description: String): BackupData =
        AppWithoutScreens(folder.newFolder(), "other_phone").use { app ->
            app.start(description)
            app.backups.createBackup().getOrThrow()
        }

    private suspend fun AppWithoutScreens.start(description: String) {
        addCurrency(Currency("USD", "US Dollar", "$")).getOrThrow()
        createWallet("Cash", BigDecimal.TEN, "USD")
        spend(description)
    }

    /** Undoes as long as that is offered. Returns what was there after each time, by the time of the restore that was named. */
    private suspend fun AppWithoutScreens.undoEverything(): Map<Long, String> = buildMap {
        while (true) {
            val time = backups.observeUndoableRestore().first() ?: break
            if (backups.undoRestore().isSuccess) put(time, content())
        }
    }

    private suspend fun AppWithoutScreens.restore(backup: BackupData): Long {
        backups.restoreBackup(backup).getOrThrow()
        delay(5)
        return backups.observeUndoableRestore().first()!!
    }

    /**
     * Lets the app end after each step of [work]. [prepare] is what happens before, and [check] is
     * told what is in the app that was started again.
     */
    private suspend fun endingAnywhere(
        prepare: suspend (AppWithoutScreens) -> Unit,
        work: suspend (BackupRepository) -> Unit,
        check: suspend (AppWithoutScreens, String) -> Unit
    ) {
        var steps = 0
        while (true) {
            AppWithoutScreens(folder.newFolder(), "app$steps").use { app ->
                prepare(app)
                val ending = EndingApp(app, steps)
                val isDone = runCatching { work(ending.backups) }.isSuccess && ending.written < steps
                check(app, "Ended after ${ending.written} steps")
                if (isDone) return
            }
            steps++
        }
    }

    @Test
    fun `a restore that ends anywhere is done or not done, and an undo takes back the one that is named`() = runBlocking {
        val (first, second) = backupWith("first backup") to backupWith("second backup")
        var restoredAt = 0L
        endingAnywhere(
            prepare = { app ->
                app.start("my own")
                restoredAt = app.restore(first)
            },
            work = { it.restoreBackup(second).getOrThrow() },
            check = { app, where ->
                val isDone = app.content() == "second backup"
                val undone = app.undoEverything()
                val expected = if (isDone) listOf("first backup", "my own") else listOf("my own")
                assertWithMessage(where).that(undone.values).containsExactlyElementsIn(expected).inOrder()
                assertWithMessage(where).that(undone[restoredAt]).isEqualTo("my own")
            }
        )
    }

    @Test
    fun `an undo that ends anywhere takes back one restore and not two`() = runBlocking {
        val (first, second) = backupWith("first backup") to backupWith("second backup")
        var restoredAt = 0L
        endingAnywhere(
            prepare = { app ->
                app.start("my own")
                restoredAt = app.restore(first)
                app.restore(second)
            },
            work = { it.undoRestore().getOrThrow() },
            check = { app, where ->
                val isDone = app.content() == "first backup"
                val undone = app.undoEverything()
                val expected = if (isDone) listOf("my own") else listOf("first backup", "my own")
                assertWithMessage(where).that(undone.values).containsExactlyElementsIn(expected).inOrder()
                assertWithMessage(where).that(undone[restoredAt]).isEqualTo("my own")
            }
        )
    }

    @Test
    fun `what a restore has replaced is cleared away in the end, and then no longer offered`() = runBlocking {
        val (backup, next) = backupWith("a backup") to backupWith("next backup")
        val later = System.currentTimeMillis() + 8L * 24 * 60 * 60 * 1000
        endingAnywhere(
            prepare = { app ->
                app.start("my own")
                app.restore(backup)
            },
            work = { it.deleteExpiredReplacedData(later) },
            check = { app, where ->
                // As on the next day
                app.backups.deleteExpiredReplacedData(later)
                assertWithMessage(where).that(app.userData.lastChanges().keys).containsExactly(app.owner.id())
                assertWithMessage(where).that(app.backups.observeUndoableRestore().first()).isNull()
                app.restore(next)
                app.backups.undoRestore().getOrThrow()
                assertWithMessage(where).that(app.content()).isEqualTo("a backup")
            }
        )
    }
}
