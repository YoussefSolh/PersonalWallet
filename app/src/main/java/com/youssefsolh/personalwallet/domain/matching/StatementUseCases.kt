package com.youssefsolh.personalwallet.domain.matching

import com.youssefsolh.personalwallet.domain.importing.BuiltInCategoryNames
import com.youssefsolh.personalwallet.domain.importing.FileContent
import com.youssefsolh.personalwallet.domain.importing.FileEntry
import com.youssefsolh.personalwallet.domain.importing.FileWallet
import com.youssefsolh.personalwallet.domain.importing.ImportException
import com.youssefsolh.personalwallet.domain.importing.ImportFailure
import com.youssefsolh.personalwallet.domain.importing.ImportRepository
import com.youssefsolh.personalwallet.domain.importing.fold
import com.youssefsolh.personalwallet.domain.importing.forEachChange
import com.youssefsolh.personalwallet.domain.loans.paymentsInTwo
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.ListedTransaction
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.isTransferFee
import com.youssefsolh.personalwallet.domain.model.userDescription
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.EntryHistory
import com.youssefsolh.personalwallet.domain.repository.LoanRepository
import com.youssefsolh.personalwallet.domain.repository.PersonDebtRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.sharing.asBankLines
import com.youssefsolh.personalwallet.domain.sharing.isBillOfMine
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.ListTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.SavedEntry
import com.youssefsolh.personalwallet.domain.usecase.UndoSavedEntryUseCase
import com.youssefsolh.personalwallet.domain.usecase.UpdateTransactionUseCase
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.changesByWallet
import com.youssefsolh.personalwallet.domain.util.forTransfers
import com.youssefsolh.personalwallet.domain.util.resultOf
import java.math.BigDecimal
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first

/** A statement next to the wallet it is about, with everything that the page shows. */
class Statement(
    val wallet: Wallet,
    /** The lines as the file has them, by their place in it. */
    val entries: Map<Int, FileEntry>,
    val match: StatementMatch,
    /** The transactions of the wallet around the time of the statement, by their ids. */
    val rows: Map<String, ListedTransaction>,
    /** What each line would become. */
    val suggestions: Map<Int, LineTarget>,
    /** Lines that name another wallet of the user, with its id. They may be transfers. */
    val namedWallets: Map<Int, String>,
    /** Where a transaction of another wallet is, for [Doubt.OtherWallet]: the wallet and the time. */
    val elsewhere: Map<String, Pair<Wallet, Long>>,
    /** Wallets that a line can be a transfer with. */
    val transferWallets: List<Wallet>,
    val categories: List<Category>,
    val firstDay: Long,
    val lastDay: Long,
    /** What was in the wallet at the end of the last day, as it is now. */
    val balanceAtEnd: BigDecimal,
    /** The newest balance in the file. */
    val statedBalance: BigDecimal?,
    /** What was spent seems to have no minus in this file, and what came in one. */
    val seemsReversed: Boolean,
    /** The last day with a line that the bank has booked, and never one that is still to come. */
    private val lastBookedDay: Long?,
    /** The day the wallet began. */
    val startDay: Long? = null
) {
    /** Until when [wallet] would be checked with this statement, or null when it is checked that far already. */
    fun newCheckedDay(wallet: Wallet = this.wallet): Long? = lastBookedDay?.takeIf { day -> wallet.checkedUntil.let { it == null || it < day } }
}

/** The accounts of a file, with the number of their lines. */
fun FileContent.accounts(): Map<FileWallet, Int> {
    val counts = LinkedHashMap<FileWallet, Int>()
    entries.forEach { entry -> entry.forEachChange { account, _ -> counts[account] = (counts[account] ?: 0) + 1 } }
    return counts
}

/** Puts a statement next to a wallet. Nothing is changed by it, and nothing of the statement is kept. */
class MatchStatementUseCase @Inject constructor(
    private val walletRepository: WalletRepository,
    private val categoryRepository: CategoryRepository,
    private val currencyRepository: CurrencyRepository,
    private val transactionRepository: TransactionRepository,
    private val importRepository: ImportRepository,
    private val history: EntryHistory,
    private val listTransactions: ListTransactionsUseCase,
    private val categoryNames: BuiltInCategoryNames,
    private val groups: BankGroups,
    private val openPayments: OpenPayments
) {
    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    /** Tells each time that something about the transactions of the wallet, or about what is planned, has changed. */
    suspend fun changes(walletId: String): Flow<Any> =
        combine(transactionRepository.amounts(TransactionFilter(walletId = walletId)), openPayments.observe()) { amounts, planned -> amounts to planned }
            .distinctUntilChanged().drop(1)

    /** The lines of [account] in the file. Null when the wallet is gone, or when the file has nothing about that account. */
    suspend operator fun invoke(walletId: String, content: FileContent, account: FileWallet): Statement? {
        // Whoever leaves the page waits for nothing any more, and neither should the phone go on
        val caller = currentCoroutineContext()
        val onStep = { caller.ensureActive() }
        val wallets = walletRepository.getAllWallets().first()
        val wallet = wallets.firstOrNull { it.id == walletId } ?: return null
        val entries = LinkedHashMap<Int, FileEntry>()
        val lines = ArrayList<BankLine>()
        content.entries.forEachIndexed { index, entry ->
            entry.forEachChange { file, change ->
                if (file == account && index !in entries) {
                    entries[index] = entry
                    lines += BankLine(index, LocalDays.number(entry.time), change, entry.description, entry.isPending)
                }
            }
        }
        if (lines.isEmpty()) return null
        val firstDay = lines.minOf { it.day }
        val lastDay = lines.maxOf { it.day }
        val start = LocalDays.start(firstDay - StatementMatcher.DAYS_AROUND)
        val end = LocalDays.end(lastDay + StatementMatcher.DAYS_AROUND)

        val rows = listTransactions(TransactionFilter(walletId = walletId, start = start, end = end)).first().rows
        // A bill shared with friends is one row, and several transactions
        val single = rows.flatMap { listOf(it) + it.sharing?.lentRows.orEmpty() }
        val categories = categoryRepository.getAllCategoriesIncludingDeleted().first()
        val namesOf = CategoryNames(categories, categoryNames.get())
        val rules = openPayments.bookedBy(wallet, single.map { it.item.transaction }, start)
        val own = single.map { row -> row.toOwnEntry(wallet, rules[row.id]?.let { BookedBy(it.id, namesOf(it.categoryId)) }) }
        val togetherAtBank = groups.of(single.map { it.item.transaction })
        val sameCurrency = wallets.filter { it.id != walletId && it.currency == wallet.currency }.associateBy { it.id }
        val places = HashMap<String, Pair<Wallet, Long>>()
        val ownIds = single.mapTo(HashSet()) { it.id }
        val elsewhere = ArrayList<OwnEntry>()
        val turnedChanges = lines.mapTo(HashSet()) { it.change.negate().stripTrailingZeros() }
        for (entry in importRepository.getEntriesBetween(start, end)) {
            if (entry.id in ownIds) continue
            onStep()
            entry.forEachChange { otherId, change ->
                val other = sameCurrency[otherId] ?: return@forEachChange
                places[entry.id] = other to entry.time
                elsewhere += OwnEntry(
                    entry.id, LocalDays.number(entry.time), change, entry.description,
                    canBeHalf = entry.type != TransactionType.TRANSFER && change.stripTrailingZeros() in turnedChanges && canBecomeTransfer(entry.id)
                )
            }
        }
        val currencies = currencyRepository.getAllCurrencies().first()
        val foreign = (currencies.map { it.code } + MAIN_CURRENCIES).toSet() - wallet.currency
        // What it began with was entered on the day it was created. Transactions from before that day came with an import
        val beginning = transactionRepository.amounts(TransactionFilter(walletId = walletId)).first()
        val startDay = LocalDays.number(minOf(wallet.createdAt, beginning.minOfOrNull { it.timestamp } ?: Long.MAX_VALUE))
        val planned = openPayments.of(wallet, lastDay + StatementMatcher.DAYS_AROUND, namesOf::invoke)
        val match = StatementMatcher(
            lines, own, togetherAtBank, elsewhere, startDay, foreign, planned, wallet.checkedUntil, openPayments.cardBills(wallet, lastDay), onStep
        ).match()

        // Everything that may still turn out to be missing
        val open = match.missing.map { it.line } + match.unclear.flatMap { it.lines }
        val past = if (open.isEmpty()) emptyList() else TYPES.flatMap { history.descriptions(it) }
        val suggested = StatementCategories(categories, categoryNames, past, open, onStep)
        val transferWallets = wallets.forTransfers().filter { it.id in sameCurrency }
        val afterwards = beginning.filter { LocalDays.number(it.timestamp) > lastDay }.changesByWallet()[walletId] ?: BigDecimal.ZERO
        return Statement(
            wallet = wallet,
            entries = entries,
            match = match,
            rows = rows.associateBy { it.id },
            suggestions = open.associate { line ->
                // Whoever marks such a line means the likely answer, and an ordinary entry next to it would count twice
                val doubt = match.doubts[line.index]
                val answer = doubt?.answer?.takeUnless { doubt is Doubt.Planned && !doubt.isLikely }
                line.index to (answer ?: LineTarget.Category(suggested.of(line, entries.getValue(line.index).category)))
            },
            namedWallets = namedWallets(open, transferWallets, onStep),
            elsewhere = places,
            transferWallets = transferWallets,
            categories = categories.filter { !it.isDeleted && it.id !in SystemCategories.ids },
            firstDay = firstDay,
            lastDay = lastDay,
            balanceAtEnd = wallet.balance - afterwards,
            statedBalance = content.balances[account],
            seemsReversed = StatementMatcher.areSignsReversed(lines, own, togetherAtBank, onStep),
            lastBookedDay = LocalDays.number(now()).let { today -> lines.filter { !it.isPending && it.day <= today }.maxOfOrNull { it.day } },
            startDay = startDay
        )
    }

    /** Not when it has parts, which say what it was for, or when a debt, a loan or anything else has booked it. */
    private suspend fun canBecomeTransfer(id: String): Boolean = transactionRepository.getTransactionById(id)?.let {
        it.parts.isEmpty() && it.sharedTotal == null && it.relatedTransactionId == null && it.categoryId !in SystemCategories.ids && !transactionRepository.isInterestOfLoan(id)
    } == true

    private fun ListedTransaction.toOwnEntry(wallet: Wallet, bookedBy: BookedBy?) = OwnEntry(
        id = id,
        day = LocalDays.number(item.transaction.timestamp),
        change = if (item.isIncoming) item.amountInWallet else item.amountInWallet.negate(),
        text = item.transaction.userDescription.ifEmpty { item.otherWalletName.orEmpty() },
        // What was sent in another currency arrived at a rate that the app has assumed
        isConverted = item.transaction.type == TransactionType.TRANSFER && item.isIncoming && item.transaction.originalCurrency != wallet.currency,
        isFixed = item.transaction.let {
            it.parts.isNotEmpty() || it.sharedTotal != null || it.isDebt || it.relatedTransactionId != null || it.categoryId in SystemCategories.ids - SystemCategories.plainTransferIds ||
                it.type == TransactionType.TRANSFER && !item.isIncoming
        },
        isTicked = item.transaction.isChecked && item.transaction.type != TransactionType.TRANSFER,
        bookedBy = bookedBy
    )

    private fun namedWallets(lines: List<BankLine>, wallets: List<Wallet>, onStep: () -> Unit): Map<Int, String> {
        val evidence = TextEvidence(emptyList())
        val names = wallets.filter { it.name.fold().length >= 4 }.map { it.id to evidence.Own(it.name) }
        if (names.isEmpty()) return emptyMap()
        return lines.mapNotNull { line ->
            onStep()
            val bank = TextEvidence.Bank(line)
            names.firstOrNull { it.second.isIn(bank) }?.let { line.index to it.first }
        }.toMap()
    }

    private companion object {
        val TYPES = listOf(TransactionType.EXPENSE, TransactionType.INCOME)

        /** What people meet on a journey, also when they have not added it to the app. */
        val MAIN_CURRENCIES = listOf(
            "USD", "EUR", "GBP", "CHF", "JPY", "CNY", "INR", "AED", "SAR", "EGP", "RUB", "BRL", "MXN", "IDR", "THB", "SGD", "HKD", "KRW", "AUD", "CAD",
            "SEK", "NOK", "DKK", "PLN", "CZK", "HUF", "BDT", "PKR", "MYR", "TRY"
        )
    }
}

/** Which transactions are one line at the bank, although the app keeps them apart. */
class BankGroups @Inject constructor(
    private val debts: PersonDebtRepository,
    private val loans: LoanRepository
) {
    /** Only those that are among the [transactions], which are all of one wallet. */
    suspend fun of(transactions: List<Transaction>): List<EntryGroup> {
        val ids = transactions.mapTo(HashSet()) { it.id }
        val groups = ArrayList<EntryGroup>()
        // Somebody has paid for all, and the friends owe their parts
        val bills = transactions.filter { it.isBillOfMine }
        if (bills.isNotEmpty()) transactions.asBankLines(bills.flatMap { debts.getOfExpense(it.id) }).mapTo(groups) { EntryGroup(it.ids) }
        loans.observeAll().first().paymentsInTwo().mapTo(groups) { EntryGroup(listOf(it.transactionId, it.interestTransactionId)) }
        transactions.filter { it.isTransferFee }.mapTo(groups) { fee ->
            // Some banks take it with the transfer, and others in a line of its own
            EntryGroup(listOf(checkNotNull(fee.relatedTransactionId), fee.id), mayBeApart = true)
        }
        return groups.map { group -> EntryGroup(group.ids.filter { it in ids }.distinct(), group.mayBeApart) }.filter { it.ids.size > 1 }
    }
}

/** What saving a statement has changed, for taking it back. It outlives the page. */
class SavedStatement(
    val walletId: String,
    val addedIds: List<String>,
    /** What was not marked as found before. */
    val tickedIds: List<String>,
    /** Entries that have taken over something of the bank: its amount, or this wallet as the other side of a transfer. */
    val corrected: List<SavedEntry>,
    /** Planned payments that were answered, in this order. */
    val answered: List<AnsweredPayment> = emptyList(),
    /** How many lines were added in one way or another. */
    val addedCount: Int = addedIds.size,
    /** Until when the wallet is checked now, if that has changed, and until when it was. */
    val checkedUntil: Long? = null,
    val checkedBefore: Long? = null
)

/** Adds what is missing, marks what was found, and takes over the amounts of the bank: all of it, or nothing. */
class SaveStatementUseCase @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val walletRepository: WalletRepository,
    private val addTransaction: AddTransactionUseCase,
    private val updateTransaction: UpdateTransactionUseCase,
    private val openPayments: OpenPayments,
    private val transactionRunner: TransactionRunner
) {
    /**
     * With [isChecked] the wallet remembers until when it was checked. [onStep] is told how much is done, from 0 to 1, and
     * may throw to stop.
     */
    suspend operator fun invoke(statement: Statement, settled: SettledStatement, isChecked: Boolean, onStep: (Float) -> Unit = {}): Result<SavedStatement> = resultOf {
        transactionRunner.runInTransaction {
            val walletId = statement.wallet.id
            // Read again: something may have changed since the statement was matched
            val kept = (settled.found.flatMap { it.unit.entries } + settled.corrections.flatMap { it.unit.entries })
            val stored = if (kept.isEmpty()) emptyMap() else transactionRepository.search(
                TransactionFilter(walletId = walletId, start = LocalDays.start(kept.minOf { it.day }), end = LocalDays.end(kept.maxOf { it.day }))
            ).first().associateBy { it.id }
            if (kept.any { stored[it.id]?.let { now -> now.changeIn(walletId).compareTo(it.change) == 0 } != true }) {
                throw ImportException(ImportFailure.CHOICE_OUTDATED)
            }

            val corrected = settled.corrections.map { it to correct(stored.getValue(it.unit.ids.single()), it.line, walletId) }
            // What the bank has not booked yet can still disappear
            val found = settled.found.filter { !it.line.isPending }.flatMap { it.unit.ids } + corrected.filter { !it.first.line.isPending }.map { it.second.id }
            val ticked = found.filter { stored[it]?.isChecked == false || corrected.any { (_, before) -> before.id == it } }.distinct()
            val steps = settled.additions.size
            val added = ArrayList<String>()
            val answered = ArrayList<AnsweredPayment>()
            val answeredIds = ArrayList<String>()
            val halves = ArrayList<Transaction>()
            // The dates of a bill are answered one after the other, the earliest first
            settled.additions.sortedWith(compareBy({ (it.target as? LineTarget.RuleDate)?.index ?: 0 }, { it.line.day })).forEachIndexed { index, addition ->
                if (index % 20 == 0) onStep(index.toFloat() / steps)
                val entry = statement.entries.getValue(addition.line.index)
                when (val target = addition.target) {
                    is LineTarget.Planned -> {
                        val (ids, payment) = openPayments.answer(target, addition.line, walletId, entry.time, System.currentTimeMillis())
                        if (!addition.line.isPending) answeredIds += ids
                        answered += payment
                    }
                    is LineTarget.OtherHalf -> halves += makeTransfer(target.entryId, addition.line, entry.time, statement)
                    is LineTarget.Category, is LineTarget.Transfer ->
                        added += transactionOf(addition, entry, statement).also { addTransaction(it).getOrThrow() }.id
                }
            }
            val halvesToTick = settled.additions.filter { !it.line.isPending }.mapNotNull { (it.target as? LineTarget.OtherHalf)?.entryId }
            transactionRepository.setChecked(answeredIds + halvesToTick, isChecked = true)
            transactionRepository.setChecked(ticked, isChecked = true)
            // Read after the additions, which have changed its balance
            val wallet = walletRepository.getWalletById(walletId) ?: throw ImportException(ImportFailure.CHOICE_OUTDATED)
            val checkedUntil = statement.newCheckedDay(wallet).takeIf { isChecked }
            if (checkedUntil != null) walletRepository.updateWallet(wallet.copy(checkedUntil = checkedUntil, updatedAt = System.currentTimeMillis()))
            SavedStatement(
                walletId = walletId,
                addedIds = added,
                tickedIds = ticked - corrected.map { it.second.id }.toSet(),
                corrected = (corrected.map { it.second } + halves).map { before -> SavedEntry(checkNotNull(transactionRepository.getTransactionById(before.id)), previous = before) },
                answered = answered,
                addedCount = steps,
                checkedUntil = checkedUntil,
                checkedBefore = wallet.checkedUntil
            )
        }
    }

    /** Returns it as it was before. */
    private suspend fun correct(stored: Transaction, line: BankLine, walletId: String): Transaction {
        val amount = line.change.abs()
        val hasArrived = stored.type == TransactionType.TRANSFER && stored.toWalletId == walletId
        updateTransaction(stored, if (hasArrived) stored else stored.copy(amount = amount), received = amount.takeIf { hasArrived }).getOrThrow()
        return stored
    }

    /** Turns what the other wallet has into the transfer that it was half of. Returns it as it was before. */
    private suspend fun makeTransfer(entryId: String, line: BankLine, time: Long, statement: Statement): Transaction {
        val walletId = statement.wallet.id
        val stored = transactionRepository.getTransactionById(entryId) ?: throw ImportException(ImportFailure.CHOICE_OUTDATED)
        val otherId = if (stored.type == TransactionType.INCOME) stored.toWalletId else stored.fromWalletId
        // Changed meanwhile: then it is no longer the other half
        if (otherId == null || stored.type == TransactionType.TRANSFER || stored.changeIn(otherId).compareTo(line.change.negate()) != 0) {
            throw ImportException(ImportFailure.CHOICE_OUTDATED)
        }
        val transfer = stored.copy(
            type = TransactionType.TRANSFER,
            categoryId = SystemCategories.TRANSFER,
            fromWalletId = if (stored.type == TransactionType.INCOME) walletId else otherId,
            toWalletId = if (stored.type == TransactionType.INCOME) otherId else walletId,
            debitCardId = null,
            // It must not make this wallet older than it is: what the bank had before would seem to be missing then
            timestamp = if (statement.startDay != null && LocalDays.number(stored.timestamp) < statement.startDay) time else stored.timestamp
        )
        updateTransaction(stored, transfer).getOrThrow()
        return stored
    }

    private fun transactionOf(addition: Addition, entry: FileEntry, statement: Statement): Transaction {
        val isIn = addition.line.change.signum() > 0
        val walletId = statement.wallet.id
        val other = (addition.target as? LineTarget.Transfer)?.walletId
        val now = System.currentTimeMillis()
        return Transaction(
            id = UUID.randomUUID().toString(),
            amount = addition.line.change.abs(),
            type = when {
                other != null -> TransactionType.TRANSFER
                isIn -> TransactionType.INCOME
                else -> TransactionType.EXPENSE
            },
            description = entry.description,
            categoryId = (addition.target as? LineTarget.Category)?.categoryId ?: SystemCategories.TRANSFER,
            fromWalletId = if (isIn) other else walletId,
            toWalletId = if (isIn) walletId else other,
            timestamp = entry.time,
            createdAt = now,
            updatedAt = now,
            isChecked = !addition.line.isPending
        )
    }

    private fun Transaction.changeIn(walletId: String): BigDecimal = listOf(this).changesByWallet()[walletId] ?: BigDecimal.ZERO
}

/** Takes back all that [SaveStatementUseCase] has done, or nothing when an amount that was taken over has changed again since. */
class UndoStatementUseCase @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val walletRepository: WalletRepository,
    private val deleteTransaction: DeleteTransactionUseCase,
    private val undoSavedEntry: UndoSavedEntryUseCase,
    private val openPayments: OpenPayments,
    private val transactionRunner: TransactionRunner
) {
    suspend operator fun invoke(saved: SavedStatement): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            val now = System.currentTimeMillis()
            // The last date of a bill first, or an earlier one could not be asked for again
            saved.answered.asReversed().forEach { openPayments.undo(it, now) }
            for (id in saved.addedIds) transactionRepository.getTransactionById(id)?.let { deleteTransaction(it).getOrThrow() }
            transactionRepository.setChecked(saved.tickedIds, isChecked = false)
            saved.corrected.forEach { undoSavedEntry(it).getOrThrow() }
            val wallet = walletRepository.getWalletById(saved.walletId)
            if (wallet != null && saved.checkedUntil != null && wallet.checkedUntil == saved.checkedUntil) {
                walletRepository.updateWallet(wallet.copy(checkedUntil = saved.checkedBefore, updatedAt = System.currentTimeMillis()))
            }
        }
    }
}
