package com.youssefsolh.personalwallet.domain.exporting

import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.domain.repository.BudgetRepository
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.BelongingRepository
import com.youssefsolh.personalwallet.domain.repository.CircleRepository
import com.youssefsolh.personalwallet.domain.repository.DebitCardRepository
import com.youssefsolh.personalwallet.domain.repository.LoanRepository
import com.youssefsolh.personalwallet.domain.repository.PersonDebtRepository
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import javax.inject.Inject
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first

/**
 * Writes what the user has as tables: transactions, wallets, savings goals, budgets, recurring
 * transactions, debts, savings circles, loans, belongings, categories and currencies, and a text that explains them.
 *
 * Deleted records are not in them, nor is what a restore has replaced, nor what an earlier version
 * left of another account. The names of deleted wallets and categories are, where the history has them.
 */
class ExportEverythingUseCase @Inject constructor(
    private val exportRepository: ExportRepository,
    private val categoryRepository: CategoryRepository,
    private val currencyRepository: CurrencyRepository,
    private val budgetRepository: BudgetRepository,
    private val recurringRepository: RecurringTransactionRepository,
    private val debtRepository: PersonDebtRepository,
    private val attachmentRepository: AttachmentRepository,
    private val debitCardRepository: DebitCardRepository,
    private val circleRepository: CircleRepository,
    private val loanRepository: LoanRepository,
    private val belongingRepository: BelongingRepository,
    private val transactionRunner: TransactionRunner
) {
    /** [onStep] is told from time to time how much is done, from 0 to 1. */
    suspend operator fun invoke(
        choice: ExportChoice,
        words: ExportWords,
        style: CsvStyle,
        target: ExportTarget,
        now: Long = System.currentTimeMillis(),
        onStep: (Float) -> Unit = {}
    ): ExportSummary {
        val rows = LinkedHashMap<ExportTable, Int>()
        lateinit var progress: Progress
        // One look at the database: a transfer that was saved in the middle would be in the history of
        // a wallet and not in its balance
        val tables = transactionRunner.runInTransaction {
            val data = readData(choice.withPhotos)
            progress = Progress(exportRepository.countTransactions(choice.start), data.photos.size, onStep)
            ExportTables(data, choice, words).also { writeTables(it, choice, words, target, rows, progress) }
        }
        val photos = tables.photoNames?.named.orEmpty()
        val missing = writePhotos(photos, words.photoFolder, target, progress)

        val summary = ExportSummary(now, choice, style, tables.chosenNames, rows, photos.size - missing, missing)
        target.addText(words.explanationName, words.explanation(summary))
        onStep(1f)
        return summary
    }

    private val ExportChoice.start: Long get() = period?.start ?: Long.MIN_VALUE

    private suspend fun readData(withPhotos: Boolean): ExportData {
        val debts = debtRepository.getAll().first()
        val transactionsOfDebts = debts.flatMap { debt -> debt.payments.map { it.transactionId } + debt.debt.transactionId }.filterNotNull()
        val circles = circleRepository.observeAll().first()
        val loans = loanRepository.observeAll().first()
        val transactionsOfOthers = circles.flatMap { circle -> circle.payments.map { it.transactionId } } +
            loans.flatMap { loan -> loan.payments.flatMap { listOf(it.transactionId, it.interestTransactionId) } + loan.loan.receivedTransactionId }
        return ExportData(
            wallets = exportRepository.getWalletsEvenIfDeleted(),
            categories = categoryRepository.getAllCategoriesIncludingDeleted().first(),
            currencies = currencyRepository.getAllCurrencies().first(),
            budgets = budgetRepository.getBudgets().first(),
            recurring = recurringRepository.getAll().first(),
            debts = debts,
            walletOfTransaction = exportRepository.getWalletsOf(transactionsOfDebts + transactionsOfOthers.filterNotNull()),
            photos = if (withPhotos) exportRepository.getPhotos() else emptyList(),
            debitCards = debitCardRepository.getAllIncludingDeleted().first(),
            circles = circles,
            loans = loans,
            belongings = belongingRepository.observeAll().first()
        )
    }

    private suspend fun writeTables(
        tables: ExportTables,
        choice: ExportChoice,
        words: ExportWords,
        target: ExportTarget,
        rows: MutableMap<ExportTable, Int>,
        progress: Progress
    ) {
        var count = 0
        target.addTable(words.of(ExportTable.TRANSACTIONS), tables.transactions.columns.map(words::of)) { addRow ->
            var last: Transaction? = null
            // A hundred thousand transactions do not fit into the memory of a small phone, so there are only a few at a time
            do {
                currentCoroutineContext().ensureActive()
                val page = exportRepository.getTransactions(choice.start, last, PAGE)
                val filled = tables.rowsOf(page)
                filled.forEach(addRow)
                count += filled.size
                last = page.lastOrNull()
                progress.onTransactions(page.size)
            } while (page.size == PAGE)
        }
        rows[ExportTable.TRANSACTIONS] = count
        for (table in tables.others()) {
            target.addTable(words.of(table.table), table.columns.map(words::of)) { addRow -> table.rows.forEach(addRow) }
            rows[table.table] = table.rows.size
        }
    }

    /**
     * Returns how many of them could not be opened, because one is damaged or not on this phone after
     * a restore from a backup without photos. They are left out, and do no other harm.
     */
    private suspend fun writePhotos(photos: Map<String, Attachment>, folder: String, target: ExportTarget, progress: Progress): Int {
        var missing = 0
        for ((name, photo) in photos) {
            currentCoroutineContext().ensureActive()
            val picture = attachmentRepository.read(photo).getOrNull()
            if (picture == null) missing++ else target.addPicture(folder, name, picture)
            progress.onPhoto()
        }
        return missing
    }

    /** A photo takes much longer than a transaction. */
    private class Progress(transactions: Int, photos: Int, private val onStep: (Float) -> Unit) {
        private val all = (transactions.toLong() + photos * STEPS_PER_PHOTO).coerceAtLeast(1)
        private var done = 0L

        fun onTransactions(count: Int) = move(count.toLong())
        fun onPhoto() = move(STEPS_PER_PHOTO)

        private fun move(steps: Long) {
            done += steps
            // Some photos may belong to transactions of another time, and then there is less to do
            onStep((done.toFloat() / all).coerceAtMost(1f))
        }
    }

    companion object {
        const val PAGE = 500
        private const val STEPS_PER_PHOTO = 300L
    }
}
