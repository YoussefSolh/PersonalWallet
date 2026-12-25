package com.youssefsolh.personalwallet.measured

import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.util.Printer
import android.widget.TextView
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.youssefsolh.personalwallet.data.backup.BackupFiles
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.data.reminders.ReminderRuns
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.repository.DataMaintenance
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.usecase.AddDueTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.CheckBalancesUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteTransactionUseCase
import com.youssefsolh.personalwallet.presentation.importing.ImportStep
import com.youssefsolh.personalwallet.presentation.importing.ImportViewModel
import com.youssefsolh.personalwallet.testdata.Places
import com.youssefsolh.personalwallet.testdata.TenYears
import com.youssefsolh.personalwallet.testdata.insertInto
import com.youssefsolh.personalwallet.testdata.toCsv
import com.youssefsolh.personalwallet.widget.BalanceWidgetLoader
import dagger.Lazy
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.io.File
import java.math.BigDecimal
import javax.inject.Inject

/**
 * Fills the app with the data of ten years and times every place that reads or writes much, with everything as it is in
 * a release: the shrunk code, the encrypted database, the phone. It is only in the builds that are measured.
 *
 * scripts/measure.py starts it and reads the lines it writes to the log. The baseline profile and the
 * benchmarks of the start only let it fill the app.
 */
@AndroidEntryPoint
class MeasureActivity : AppCompatActivity() {

    @Inject lateinit var database: Lazy<WalletDatabase>
    @Inject lateinit var owner: DataOwner
    @Inject lateinit var wallets: WalletRepository
    @Inject lateinit var backups: BackupRepository
    @Inject lateinit var backupFiles: BackupFiles
    @Inject lateinit var maintenance: DataMaintenance
    @Inject lateinit var photos: AttachmentRepository
    @Inject lateinit var checkBalances: CheckBalancesUseCase
    @Inject lateinit var addDue: AddDueTransactionsUseCase
    @Inject lateinit var addTransaction: AddTransactionUseCase
    @Inject lateinit var deleteTransaction: DeleteTransactionUseCase
    @Inject lateinit var widget: BalanceWidgetLoader
    @Inject lateinit var reminders: ReminderRuns

    private val importing: ImportViewModel by viewModels()
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        status = TextView(this).apply { text = getString(android.R.string.untitled) }
        setContentView(status)
        val rounds = intent.getIntExtra("rounds", 0)
        lifecycleScope.launch {
            try {
                val data = withContext(Dispatchers.Default) { TenYears(System.currentTimeMillis()) }
                fill(data)
                if (rounds > 0) Measuring(data, rounds).all()
                tell("done")
            } catch (e: Throwable) {
                Log.e(TAG, "failed", e)
                tell("failed: $e")
            }
        }
    }

    /** What the benchmarks wait for, on the screen, and scripts/measure.py in the log. */
    private fun tell(text: String) {
        Log.i(TAG, text)
        status.text = text
    }

    /** The first time only. A new app that was not set up yet has no wallets. */
    private suspend fun fill(data: TenYears) {
        val owner = owner.id()
        if (wallets.getAllWallets().first().isEmpty()) data.insertInto(database.get(), owner)
    }

    private fun report(name: String, times: List<Long>, main: Long) {
        val sorted = times.sorted()
        Log.i(TAG, "place|$name|${sorted[sorted.size / 2]}|${sorted.first()}|${sorted.last()}|$main")
    }

    private inner class Measuring(private val data: TenYears, private val rounds: Int) {
        private val places = Places(this@MeasureActivity, data)

        suspend fun all() {
            openAnother("a key", "x'${"1".repeat(64)}'".toByteArray())
            openAnother("a password, as in old versions of the app", ByteArray(32) { 1 })
            places.all.forEach { place -> measure(place.name) { places.visit(place) } }
            measure("Adding an entry and deleting it again") { addAndDelete() }
            measure("Widget") { widget.load() }
            measure("Daily work: what is due") { addDue(System.currentTimeMillis()).getOrThrow() }
            measure("Daily work: reminders") { reminders.daily(System.currentTimeMillis()) }
            measure("At the start: clearing away replaced data") { backups.deleteExpiredReplacedData(System.currentTimeMillis()) }
            measure("At the start: clearing away photos") { photos.clearAway(System.currentTimeMillis()) }
            measure("Monthly check: the file") { check(maintenance.tidyUp(System.currentTimeMillis())) }
            measure("Monthly check: the balances") { check(withContext(Dispatchers.Default) { checkBalances() }.getOrThrow().isEmpty()) }

            val file = file("measured.json")
            measure("Backup: reading the data") { backups.createBackup().getOrThrow() }
            val backup = backups.createBackup().getOrThrow()
            measure("Backup: writing the file") {
                backupFiles.write(addressOf(file), backup.copy(attachments = emptyList())).getOrThrow()
            }
            measure("Restore: reading the file") { backupFiles.read(addressOf(file)).getOrThrow() }
            file.delete()
            measure("Restore: writing the data", times = 1) { backups.restoreBackup(backup).getOrThrow() }
            measure("Restore: undoing it", times = 1) { backups.undoRestore().getOrThrow() }
            importAndUndo()
        }

        private suspend fun openAnother(kind: String, secret: ByteArray) {
            val name = "measured_${secret.size}"
            measure("Opening a database with $kind") {
                withContext(Dispatchers.IO) {
                    val database = WalletDatabase.buildDatabase(this@MeasureActivity, SupportOpenHelperFactory(secret.copyOf()), name)
                    database.openHelper.writableDatabase
                    database.close()
                }
            }
            deleteDatabase(name)
        }

        private fun file(name: String) = File(File(cacheDir, "exports").apply { mkdirs() }, name)

        /** As a file picker gives it, because the app does not take a path. */
        private fun addressOf(file: File): Uri = FileProvider.getUriForFile(this@MeasureActivity, "$packageName.fileprovider", file)

        private suspend fun addAndDelete() {
            val account = wallets.getAllWallets().first().first()
            val entry = Transaction(
                id = "measured", amount = BigDecimal("4.50"), type = TransactionType.EXPENSE, description = "Measured",
                categoryId = "expense_food", fromWalletId = account.id, toWalletId = null
            )
            addTransaction(entry).getOrThrow()
            deleteTransaction(entry).getOrThrow()
            withContext(Dispatchers.IO) { database.get().openHelper.writableDatabase.execSQL("DELETE FROM transactions WHERE id = 'measured'") }
        }

        /** Through the screen's own view model, which reads the file step by step. */
        private suspend fun importAndUndo() {
            val file = file("measured.csv")
            withContext(Dispatchers.IO) { file.writeText(data.toCsv()) }
            measure("Import: reading the file and planning", times = 1) {
                importing.openFile(addressOf(file))
                importing.uiState.first { it.step == ImportStep.PREVIEW && it.work == null || it.failure != null }.also { check(it.failure == null) }
            }
            measure("Import: writing the entries", times = 1) {
                importing.save()
                importing.uiState.first { it.step == ImportStep.DONE }
            }
            measure("Import: undoing it", times = 1) {
                importing.undoLastImport()
                importing.uiState.first { it.lastImport == null && it.work == null }
            }
            file.delete()
        }

        /** Once to warm up, and then [times] times. */
        private suspend fun measure(name: String, times: Int = rounds, block: suspend () -> Unit) {
            Log.i(TAG, "begins: $name")
            // Something that never comes should be told with its name, and not end with the patience of the script
            withTimeoutOrNull(LONGEST_MS) { measureInTime(name, times, block) } ?: error("$name takes too long")
        }

        private suspend fun measureInTime(name: String, times: Int, block: suspend () -> Unit) {
            if (times > 1) block()
            val main = MainThread()
            val took = List(times) {
                // What the one before has set off should not count here
                delay(PAUSE_MS)
                Looper.getMainLooper().setMessageLogging(main)
                val began = SystemClock.elapsedRealtime()
                block()
                (SystemClock.elapsedRealtime() - began).also { Looper.getMainLooper().setMessageLogging(null) }
            }
            report(name, took, main.longest)
        }
    }

    /** Notices for how long the main thread was busy at a time, which is how long the screen stood still. */
    private class MainThread : Printer {
        var longest = 0L
        private var began = 0L

        override fun println(line: String) {
            if (line.startsWith(">>>>>")) {
                began = SystemClock.elapsedRealtime()
            } else if (began != 0L) {
                longest = maxOf(longest, SystemClock.elapsedRealtime() - began)
            }
        }
    }

    private companion object {
        const val TAG = "Measured"
        const val PAUSE_MS = 150L
        const val LONGEST_MS = 180_000L
    }
}
