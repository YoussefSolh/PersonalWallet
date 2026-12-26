package com.youssefsolh.personalwallet.domain.pdf

import com.youssefsolh.personalwallet.domain.exporting.CategoryNames
import com.youssefsolh.personalwallet.domain.exporting.ExportRepository
import com.youssefsolh.personalwallet.domain.exporting.ExportWord
import com.youssefsolh.personalwallet.domain.exporting.ExportWords
import com.youssefsolh.personalwallet.domain.exporting.WalletNames
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionAmount
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.isPaidByOthers
import com.youssefsolh.personalwallet.domain.model.isSplit
import com.youssefsolh.personalwallet.domain.model.isTransferFee
import com.youssefsolh.personalwallet.domain.model.shares
import com.youssefsolh.personalwallet.domain.model.userDescription
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.usecase.GetPeriodsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetReportComparisonUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetReportUseCase
import com.youssefsolh.personalwallet.domain.util.changesByWallet
import com.youssefsolh.personalwallet.domain.util.everyday
import com.youssefsolh.personalwallet.domain.util.isCard
import com.youssefsolh.personalwallet.domain.util.isGoal
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import java.math.BigDecimal
import javax.inject.Inject

/**
 * Tells what goes into the report on paper: the totals as the app's reports have them, every wallet
 * with its balance before and after, and if the user wants it all transactions, one after the other.
 */
class WritePdfReportUseCase @Inject constructor(
    private val getReport: GetReportUseCase,
    private val getComparison: GetReportComparisonUseCase,
    private val getPeriods: GetPeriodsUseCase,
    private val exportRepository: ExportRepository,
    private val transactionRepository: TransactionRepository,
    private val categoryRepository: CategoryRepository,
    private val currencyRepository: CurrencyRepository,
    private val transactionRunner: TransactionRunner
) {
    /** [onStep] is told from time to time how much is done, from 0 to 1. */
    suspend operator fun invoke(
        choice: PdfChoice,
        words: ExportWords,
        target: PdfReportTarget,
        now: Long = System.currentTimeMillis(),
        onStep: (Float) -> Unit = {}
    ) {
        // One look at the database, so that what is listed is what was added up
        transactionRunner.runInTransaction {
            val names = Names(
                exportRepository.getWalletsEvenIfDeleted(),
                categoryRepository.getAllCategoriesIncludingDeleted().first(),
                currencyRepository.getAllCurrencies().first(),
                words
            )
            val summary = summarize(choice, names, now)
            target.begin(summary)
            if (choice.withTransactions) list(choice, names, target, summary.transactionCount, onStep)
        }
        onStep(1f)
    }

    private suspend fun summarize(choice: PdfChoice, names: Names, now: Long): PdfSummary {
        val (start, end) = choice.period
        val since = transactionRepository.amounts(TransactionFilter(start = start)).first()
        val (inPeriod, later) = since.partition { it.timestamp <= end }
        val shown = names.wallets.filter { !it.isDeleted && choice.isAbout(it.id) }
        return PdfSummary(
            choice = choice,
            madeAt = now,
            report = getReport(start, end, firstDayOfWeek = getPeriods().firstDayOfWeek, walletIds = choice.walletIds).getOrThrow(),
            // Nice to have: without it the report is still complete
            previous = getComparison(start, end, choice.unit, now, choice.walletIds).getOrNull(),
            wallets = walletsIn(choice, shown, inPeriod, later, names),
            chosenNames = if (choice.walletIds == null) emptyList() else shown.map { names.ofWallet(it.id) },
            transactionCount = inPeriod.count { choice.isAbout(it.fromWalletId, it.toWalletId) }
        )
    }

    /**
     * The balance of today is known, and so is what changed since the period began. Counted back
     * from there, the numbers always add up, as they do in the export of tables.
     */
    private fun walletsIn(
        choice: PdfChoice,
        wallets: List<Wallet>,
        inPeriod: List<TransactionAmount>,
        later: List<TransactionAmount>,
        names: Names
    ): List<PdfWallet> {
        val moneyIn = HashMap<String, BigDecimal>()
        val moneyOut = HashMap<String, BigDecimal>()
        for (transaction in inPeriod) {
            for ((walletId, change) in listOf(transaction).changesByWallet()) {
                if (change.signum() < 0) moneyOut.add(walletId, change.negate()) else moneyIn.add(walletId, change)
            }
        }
        val laterChanges = later.changesByWallet()
        return (wallets.everyday() + wallets.filter { it.isGoal }).mapNotNull { wallet ->
            val came = moneyIn[wallet.id] ?: BigDecimal.ZERO
            val left = moneyOut[wallet.id] ?: BigDecimal.ZERO
            val closing = wallet.balance - (laterChanges[wallet.id] ?: BigDecimal.ZERO)
            val opening = closing - came + left
            val isUntouched = wallet.id !in moneyIn && wallet.id !in moneyOut
            val isFromLater = wallet.createdAt > choice.period.end && opening.compareTo(wallet.openingBalance) == 0
            // A wallet that was empty all the time, or that did not exist yet, says nothing about the period
            if (isUntouched && (isFromLater || closing.signum() == 0)) return@mapNotNull null
            PdfWallet(names.ofWallet(wallet.id), names.unitOf(wallet.currency), opening, came, left, closing, wallet.isCard)
        }
    }

    private fun MutableMap<String, BigDecimal>.add(walletId: String, amount: BigDecimal) {
        this[walletId] = (this[walletId] ?: BigDecimal.ZERO) + amount
    }

    private suspend fun list(choice: PdfChoice, names: Names, target: PdfReportTarget, count: Int, onStep: (Float) -> Unit) {
        var last: Transaction? = null
        var done = 0
        do {
            currentCoroutineContext().ensureActive()
            val page = exportRepository.getTransactions(choice.period.start, last, PAGE)
            val shown = page.filter { it.timestamp <= choice.period.end && choice.isAbout(it.fromWalletId, it.toWalletId) }
            if (shown.isNotEmpty()) target.add(shown.map { names.rowOf(it, choice) })
            done += shown.size
            onStep(done.toFloat() / count.coerceAtLeast(1))
            last = page.lastOrNull()
        } while (page.size == PAGE && page.last().timestamp <= choice.period.end)
    }

    /** What things are called on the paper. */
    private class Names(val wallets: List<Wallet>, categories: List<Category>, currencies: List<Currency>, private val words: ExportWords) {
        private val byId = wallets.associateBy { it.id }
        private val units = currencies.associate { it.code to it.unit }
        private val walletNames = WalletNames(wallets, words.of(ExportWord.DELETED_WALLET))
        private val categoryNames = CategoryNames(categories, words)

        fun ofWallet(id: String): String = walletNames.of(id)
        fun unitOf(currency: String): MoneyUnit = units[currency] ?: MoneyUnit.ofCode(currency)

        fun rowOf(transaction: Transaction, choice: PdfChoice) = PdfTransaction(
            time = transaction.timestamp,
            description = transaction.userDescription.ifEmpty {
                if (transaction.isTransferFee) words.of(ExportWord.TRANSFER_FEE) else ""
            },
            categories = if (transaction.isSplit) {
                transaction.shares.map { PdfShare(categoryOf(it.categoryId), it.description, it.amount) }
            } else {
                listOf(PdfShare(kindOf(transaction)))
            },
            changes = changesOf(transaction, choice)
        )

        /** A transfer that is to be paid back says so instead. */
        private fun kindOf(transaction: Transaction): String = when {
            transaction.type != TransactionType.TRANSFER || !transaction.isDebt -> categoryOf(transaction.categoryId)
            transaction.debtSettled -> words.of(ExportWord.SETTLED_TRANSFER_DEBT)
            else -> words.of(ExportWord.OPEN_TRANSFER_DEBT)
        }

        private fun categoryOf(id: String): String = categoryNames.sub(id).ifEmpty { categoryNames.main(id) }

        /** Only in the wallets the report is about: the others are nobody's business. */
        private fun changesOf(transaction: Transaction, choice: PdfChoice): List<PdfChange> =
            if (transaction.isPaidByOthers) {
                listOf(PdfChange(wallet = "", transaction.amount.negate(), unitOf(transaction.originalCurrency)))
            } else {
                changesOfWallets(transaction, choice)
            }

        private fun changesOfWallets(transaction: Transaction, choice: PdfChoice): List<PdfChange> =
            // The order is that of the money: first where it left, then where it arrived
            listOf(transaction).changesByWallet().filterKeys(choice::isAbout).map { (walletId, change) ->
                PdfChange(ofWallet(walletId), change, unitOf(currencyOf(transaction, walletId)))
            }

        /** As everywhere in the app, what left a deleted wallet is in the currency it was written down in. */
        private fun currencyOf(transaction: Transaction, walletId: String): String {
            val wallet = byId[walletId]
            val isWhereItArrived = transaction.type == TransactionType.TRANSFER && walletId == transaction.toWalletId
            return if (wallet == null || wallet.isDeleted && !isWhereItArrived) transaction.originalCurrency else wallet.currency
        }
    }

    companion object {
        const val PAGE = 500
    }
}

/** Whether the report has anything to do with this wallet. */
private fun PdfChoice.isAbout(walletId: String): Boolean = walletIds == null || walletId in walletIds

/** The same for a transaction. One that somebody else has paid is in no wallet, and only a report about everything has it. */
private fun PdfChoice.isAbout(from: String?, to: String?): Boolean = walletIds == null || listOfNotNull(from, to).any { it in walletIds }
