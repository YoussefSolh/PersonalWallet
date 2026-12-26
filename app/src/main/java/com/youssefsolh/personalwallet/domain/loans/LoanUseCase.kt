package com.youssefsolh.personalwallet.domain.loans

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.Loan
import com.youssefsolh.personalwallet.domain.model.LoanPayment
import com.youssefsolh.personalwallet.domain.model.LoanWithPayments
import com.youssefsolh.personalwallet.domain.model.PlannedPayment
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.LoanRepository
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeletedTransaction
import com.youssefsolh.personalwallet.domain.usecase.RuleOwner
import com.youssefsolh.personalwallet.domain.usecase.UndoDeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.requireStorable
import com.youssefsolh.personalwallet.domain.util.resultOf
import java.math.BigDecimal
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import com.youssefsolh.personalwallet.domain.util.toNearestDate

/** What the form of a loan is about. */
data class LoanDetails(
    val name: String,
    val lender: String = "",
    val note: String = "",
    val currency: String,
    /** What is left today. Only for a new loan: later it follows from the payments, see [LoanUseCase.correct]. */
    val owed: BigDecimal,
    val borrowed: BigDecimal? = null,
    val terms: LoanTerms,
    val nextDueDay: Long,
    /** What it is paid from. Without one nothing is booked, and the app does not remind of it. */
    val walletId: String? = null
)

/** What changed about a loan, with all it takes to undo that. */
data class LoanChange(
    val loanId: String,
    /** Null when there was none before. */
    val before: LoanWithPayments?,
    val ruleBefore: RecurringTransaction?,
    /** Null when it was deleted. */
    val after: LoanWithPayments?,
    val ruleAfter: RecurringTransaction?,
    val added: List<Transaction> = emptyList(),
    val removed: List<DeletedTransaction> = emptyList()
)

/**
 * Loans and what is paid for them.
 *
 * Paying back is no spending: what is owed gets smaller by just as much. Only the interest is spent. So a payment from a wallet
 * is two transactions, one that reports and budgets leave out, and an ordinary expense. Together they are what
 * the wallet has lost. The loan and its transactions always change together.
 *
 * A loan with a wallet has a recurring transaction that asks before it adds anything. So reminders, the list of what is
 * due and every look ahead know its payments. After each change it is told how much is due next, and for how long.
 */
class LoanUseCase @Inject constructor(
    private val loans: LoanRepository,
    private val recurringRepository: RecurringTransactionRepository,
    private val walletRepository: WalletRepository,
    private val currencyRepository: CurrencyRepository,
    private val transactionRepository: TransactionRepository,
    private val addTransaction: AddTransactionUseCase,
    private val deleteTransaction: DeleteTransactionUseCase,
    private val undoDeleteTransaction: UndoDeleteTransactionUseCase,
    private val transactionRunner: TransactionRunner
) : RuleOwner {

    /** With [isReceived] the money of a new loan comes into its wallet today. That is no income. */
    suspend fun create(details: LoanDetails, now: Long, isReceived: Boolean = false): Result<LoanChange> = resultOf {
        require(details.owed.signum() > 0) { "Nothing is owed" }
        transactionRunner.runInTransaction {
            val today = LocalDays.number(now)
            val loan = Loan(
                id = UUID.randomUUID().toString(),
                name = details.name,
                currency = details.currency,
                owedAtStart = details.owed.requireStorable(),
                startedOn = today,
                firstDueDay = details.nextDueDay,
                kind = details.terms.kind,
                payment = details.terms.payment,
                createdAt = now,
                updatedAt = now
            )
            val received = if (isReceived && details.walletId != null) {
                listOf(book(loan, details.walletId, details.owed, now, now, SystemCategories.LOAN_RECEIVED, TransactionType.INCOME))
            } else {
                emptyList()
            }
            loans.insert(
                loan.with(details.terms, numberDone = 0).copy(
                    lender = details.lender, note = details.note, borrowed = details.borrowed, walletId = details.walletId,
                    receivedTransactionId = received.firstOrNull()?.id
                )
            )
            syncRule(loan.id, now, nextIndex = 0)
            change(loan.id, null, null, received)
        }
    }

    /**
     * Everything but what is owed and the currency. [opened] is how the loan stood when the form was filled in. A payment may
     * have been answered from a notification since then, so only what the user has changed is taken over, and the
     * number of payments that are left is one from that time.
     */
    suspend fun edit(loanId: String, details: LoanDetails, now: Long, opened: LoanStanding? = null): Result<LoanChange> = changing(loanId, now) { before, rule ->
        val decimals = decimalsOf(before.loan.currency)
        val standing = LoanStanding.of(before, rule, decimals)
        val form = opened ?: standing
        fun <T> changed(typed: T, shown: T, stored: T): T = if (typed == shown) stored else typed
        val loan = before.loan
        val named = loan.copy(
            name = changed(details.name, form.loan.name, loan.name),
            lender = changed(details.lender, form.loan.lender, loan.lender),
            note = changed(details.note, form.loan.note, loan.note),
            borrowed = changed(details.borrowed?.stripTrailingZeros(), form.loan.borrowed?.stripTrailingZeros(), loan.borrowed),
            walletId = changed(details.walletId, form.loan.walletId, loan.walletId)
        )
        val withTerms = if (details.terms.isSameAs(form.terms)) named else named.with(details.terms, form.item.numberDone)
        val nextDay = changed(details.nextDueDay, form.nextDueDay, standing.nextDueDay)
        // Without a recurring transaction only the payments count the dates
        val counted = if (withTerms.walletId == null) LoanStanding.of(before, null, decimals).nextIndex else standing.nextIndex
        val goesOn = nextDay == standing.nextDueDay && counted <= standing.nextIndex
        if (!goesOn) {
            // A date that was left out can be asked for after all
            before.payments.filter { it.isCorrection && it.dueDay != null && it.dueDay >= nextDay }.forEach { loans.deletePayment(it) }
        }
        loans.update(if (goesOn) withTerms else withTerms.copy(firstDueDay = nextDay))
        Step(nextIndex = if (goesOn) standing.nextIndex else 0)
    }

    /**
     * Writes down that no payment came for [dueDay], so that the dates go on after it. A new first date would do that too,
     * but it forgets the day of the month: a loan due on the 31st would stay on the 28th for good.
     */
    private suspend fun leaveOut(dueDay: Long, loanId: String, now: Long) = loans.insertPayment(
        LoanPayment(UUID.randomUUID().toString(), loanId, dueDay, dueDay, principal = BigDecimal.ZERO, isCorrection = true, createdAt = now)
    )

    /** [numberDone] payments were made when somebody counted how many are left. */
    private fun Loan.with(terms: LoanTerms, numberDone: Int) = copy(
        kind = terms.kind,
        ratePerYear = terms.ratePerYear,
        isRateEstimated = terms.isRateEstimated,
        payment = terms.payment.requireStorable(),
        numberOfPayments = terms.paymentsLeft?.plus(numberDone)
    )

    /**
     * The payment that is due on [dueDay], as the form for it was opened. Null, and nothing happens, when that date has been
     * dealt with since, from a notification for example.
     */
    suspend fun payDue(loanId: String, dueDay: Long, split: PaymentSplit, day: Long, walletId: String?, now: Long): Result<LoanChange?> = resultOf {
        transactionRunner.runInTransaction {
            val item = find(loanId)
            val standing = LoanStanding.of(item, ruleOf(item.loan), decimalsOf(item.loan.currency))
            if (standing.isPaidOff || standing.nextDueDay != dueDay) null else pay(loanId, split, day, walletId, now).getOrThrow()
        }
    }

    /** The payment that is due next, with what the bank has made of it. [walletId] may be another one this time. */
    suspend fun pay(loanId: String, split: PaymentSplit, day: Long, walletId: String?, now: Long): Result<LoanChange> = changing(loanId, now) { item, rule ->
        val standing = LoanStanding.of(item, rule, decimalsOf(item.loan.currency))
        val dueDay = LoanPlanner.dueDay(item.loan.firstDueDay, standing.nextIndex)
        Step(standing.nextIndex + 1, added = addPayment(item, split, extra = BigDecimal.ZERO, dueDay, momentOf(day, now), walletId, now))
    }

    /** Something on top of the plan. All of it makes the debt smaller. */
    suspend fun payExtra(loanId: String, amount: BigDecimal, day: Long, walletId: String?, now: Long): Result<LoanChange> = changing(loanId, now) { item, rule ->
        val standing = LoanStanding.of(item, rule, decimalsOf(item.loan.currency))
        val nothing = PaymentSplit(BigDecimal.ZERO, BigDecimal.ZERO)
        Step(standing.nextIndex, added = addPayment(item, nothing, amount, dueDay = null, momentOf(day, now), walletId, now))
    }

    /** What the bank says is left on [day]. No money moves. Zero is the end of the loan. */
    suspend fun correct(loanId: String, owed: BigDecimal, day: Long, now: Long): Result<LoanChange> = changing(loanId, now) { item, rule ->
        require(owed.signum() >= 0) { "Nobody owes less than nothing" }
        val difference = item.owed - owed.requireStorable()
        if (difference.signum() != 0) {
            loans.insertPayment(
                LoanPayment(UUID.randomUUID().toString(), loanId, day, principal = difference, isCorrection = true, createdAt = now)
            )
        }
        Step(LoanStanding.of(item, rule, decimalsOf(item.loan.currency)).nextIndex)
    }

    /** Takes a payment or a correction away, with its transactions. The last date that was answered is asked for again. */
    suspend fun removePayment(loanId: String, paymentId: String, now: Long): Result<LoanChange> = changing(loanId, now) { item, rule ->
        val payment = item.payments.firstOrNull { it.id == paymentId } ?: throw DomainException(DomainError.DEBT_NOT_FOUND, "It is gone already")
        val removed = remove(payment)
        val left = item.copy(payments = item.payments - payment)
        Step(indexWithout(item, rule, payment) ?: LoanStanding.of(left, null, decimalsOf(item.loan.currency)).nextIndex, removed = removed)
    }

    /** The loan with its transactions. Whoever has only paid it off keeps it, as a memory. */
    suspend fun delete(loanId: String, now: Long): Result<LoanChange> = resultOf {
        transactionRunner.runInTransaction {
            val before = find(loanId)
            val rule = ruleOf(before.loan)
            val ids = before.payments.flatMap { listOfNotNull(it.transactionId, it.interestTransactionId) } + listOfNotNull(before.loan.receivedTransactionId)
            val removed = ids.mapNotNull { unbook(it) }
            rule?.let { recurringRepository.delete(it.id) }
            loans.update(before.loan.copy(isDeleted = true, updatedAt = now))
            LoanChange(loanId, before, rule, after = null, ruleAfter = null, removed = removed)
        }
    }

    /** Puts everything back as it was, unless something has changed about the loan since. */
    suspend fun undo(change: LoanChange, now: Long): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            val current = loans.getById(change.loanId)
            val rule = change.ruleAfter?.let { recurringRepository.getById(it.id) }
            val isUntouched = current?.loan?.updatedAt == change.after?.loan?.updatedAt &&
                current?.payments?.map { it.id } == change.after?.payments?.map { it.id } && rule?.nextIndex == change.ruleAfter?.nextIndex
            if (!isUntouched) throw DomainException(DomainError.UNDO_NOT_POSSIBLE, "The loan has changed since")

            change.added.forEach { unbook(it.id) }
            change.removed.forEach { undoDeleteTransaction(it).getOrThrow() }
            val kept = change.before?.payments.orEmpty()
            current?.payments.orEmpty().filter { payment -> kept.none { it.id == payment.id } }.forEach { loans.deletePayment(it) }
            if (change.before == null) {
                current?.let { loans.update(it.loan.copy(isDeleted = true, updatedAt = now)) }
            } else {
                loans.update(change.before.loan.copy(updatedAt = now))
                // Those of a loan that was deleted have stayed with it
                if (current != null) kept.filterNot { payment -> current.payments.any { it.id == payment.id } }.forEach { loans.insertPayment(it) }
            }
            putBack(change.ruleBefore, now, rule)
        }
    }

    private suspend fun putBack(before: RecurringTransaction?, now: Long, current: RecurringTransaction?) {
        if (current != null && current.id != before?.id) recurringRepository.delete(current.id)
        if (before == null) return
        if (current?.id == before.id) recurringRepository.update(before.copy(updatedAt = now)) else recurringRepository.insert(before.copy(updatedAt = now))
    }

    // What an answer to its recurring transaction does

    override fun owns(rule: RecurringTransaction): Boolean = rule.categoryId == SystemCategories.LOAN_REPAID

    override suspend fun book(rule: RecurringTransaction, amount: BigDecimal, date: Long, now: Long): Transaction {
        val item = loans.findByRule(rule.id) ?: throw DomainException(DomainError.DEBT_NOT_FOUND, "The loan of this payment is gone")
        val split = LoanPlanner.split(amount, item.owed, item.loan.ratePerYear, decimalsOf(item.loan.currency))
        val dueDay = LoanPlanner.dueDay(item.loan.firstDueDay, rule.nextIndex)
        return addPayment(item, split, BigDecimal.ZERO, dueDay, date, item.loan.walletId, now).first().copy(amount = amount)
    }

    override suspend fun takeBack(added: Transaction): Boolean {
        val item = loans.findByTransaction(added.id) ?: return false
        val payment = item.payments.firstOrNull { added.id == it.transactionId || added.id == it.interestTransactionId } ?: return false
        remove(payment)
        syncRule(item.loan.id, System.currentTimeMillis())
        return true
    }

    override suspend fun onMoved(rule: RecurringTransaction, now: Long) {
        loans.findByRule(rule.id)?.let { syncRule(it.loan.id, now) }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun withPlans(rules: Flow<List<RecurringTransaction>>): Flow<List<RecurringTransaction>> = rules.flatMapLatest { all ->
        // Most people have no loan, and then nothing is read
        if (all.none(::owns)) {
            flowOf(all)
        } else {
            combine(loans.observeAll(), currencyRepository.getAllCurrencies()) { items, currencies ->
                val byRule = items.associateBy { it.loan.recurringId }
                val decimals = currencies.associate { it.code to it.decimals }
                all.map { rule ->
                    val item = byRule[rule.id]?.takeIf { owns(rule) } ?: return@map rule
                    val standing = LoanStanding.of(item, rule, decimals[item.loan.currency] ?: CurrencyDecimals.of(item.loan.currency))
                    rule.copy(plan = standing.plan?.steps?.map { PlannedPayment(it.total, it.interest) })
                }
            }
        }
    }

    // How it is done

    private class Step(val nextIndex: Int, val added: List<Transaction> = emptyList(), val removed: List<DeletedTransaction> = emptyList())

    private suspend fun changing(
        loanId: String, now: Long, act: suspend (LoanWithPayments, RecurringTransaction?) -> Step
    ): Result<LoanChange> = resultOf {
        transactionRunner.runInTransaction {
            val before = find(loanId)
            val rule = ruleOf(before.loan)
            val step = act(before, rule)
            syncRule(loanId, now, step.nextIndex)
            val marked = find(loanId).loan
            // So that an undo can tell whether anything came after this
            loans.update(marked.copy(updatedAt = maxOf(now, before.loan.updatedAt + 1)))
            change(loanId, before, rule, step.added, step.removed)
        }
    }

    private suspend fun change(
        loanId: String, before: LoanWithPayments?, rule: RecurringTransaction?, added: List<Transaction>, removed: List<DeletedTransaction> = emptyList()
    ): LoanChange {
        val after = find(loanId)
        return LoanChange(loanId, before, rule, after, ruleOf(after.loan), added, removed)
    }

    private suspend fun addPayment(
        item: LoanWithPayments, split: PaymentSplit, extra: BigDecimal, dueDay: Long?, moment: Long, walletId: String?, now: Long
    ): List<Transaction> {
        val loan = item.loan
        val paidOff = split.principal + extra
        require(split.principal.signum() >= 0 && split.interest.signum() >= 0 && extra.signum() >= 0 && (paidOff + split.interest).signum() > 0) { "A payment needs an amount" }
        if (paidOff > item.owed) throw DomainException(DomainError.PAYMENT_TOO_LARGE, "More than what is left of the loan")
        val principal = walletId?.takeIf { paidOff.signum() > 0 }?.let { book(loan, it, paidOff, moment, now, SystemCategories.LOAN_REPAID) }
        // So it comes right below the other half in every list
        val interest = walletId?.takeIf { split.interest.signum() > 0 }?.let { book(loan, it, split.interest, moment, now - 1, DefaultCategories.LOANS) }
        loans.insertPayment(
            LoanPayment(
                id = UUID.randomUUID().toString(),
                loanId = loan.id,
                day = LocalDays.number(moment),
                dueDay = dueDay,
                principal = split.principal,
                interest = split.interest,
                extra = extra,
                transactionId = principal?.id,
                interestTransactionId = interest?.id,
                createdAt = now
            )
        )
        return listOfNotNull(principal, interest)
    }

    private suspend fun book(
        loan: Loan, walletId: String, amount: BigDecimal, moment: Long, createdAt: Long, category: String, type: TransactionType = TransactionType.EXPENSE
    ): Transaction {
        val wallet = walletRepository.getWalletById(walletId) ?: throw DomainException(DomainError.WALLET_NOT_FOUND, "This wallet no longer exists")
        if (wallet.currency != loan.currency) throw DomainException(DomainError.WALLET_CURRENCY_DIFFERS, "The loan is in ${loan.currency}")
        val transaction = Transaction(
            id = UUID.randomUUID().toString(),
            amount = amount,
            type = type,
            description = loan.name,
            categoryId = category,
            fromWalletId = walletId.takeIf { type == TransactionType.EXPENSE },
            toWalletId = walletId.takeIf { type == TransactionType.INCOME },
            timestamp = moment,
            createdAt = createdAt
        )
        addTransaction(transaction).getOrThrow()
        return transaction
    }

    /** Returns the number of the next date, once the [payment] is gone. */
    private fun indexWithout(item: LoanWithPayments, rule: RecurringTransaction?, payment: LoanPayment): Int? {
        if (rule == null) return null
        val wasLast = payment.dueDay != null && rule.nextIndex > 0 && LoanPlanner.dueDay(item.loan.firstDueDay, rule.nextIndex - 1) == payment.dueDay
        return if (wasLast) rule.nextIndex - 1 else rule.nextIndex
    }

    private suspend fun remove(payment: LoanPayment): List<DeletedTransaction> {
        val removed = listOfNotNull(payment.transactionId, payment.interestTransactionId).mapNotNull { unbook(it) }
        loans.deletePayment(payment)
        return removed
    }

    private suspend fun unbook(transactionId: String): DeletedTransaction? {
        // Gone when its wallet was deleted; then there is no balance to correct either
        val transaction = transactionRepository.getTransactionById(transactionId) ?: return null
        return deleteTransaction(transaction, fromDebt = true).getOrThrow()
    }

    /** Tells the recurring transaction what is due next and for how long. It comes and goes with the wallet of the loan. */
    private suspend fun syncRule(loanId: String, now: Long, nextIndex: Int? = null) {
        val item = find(loanId)
        val loan = item.loan
        val rule = ruleOf(loan)
        if (loan.walletId == null) {
            if (rule != null) {
                // From now on only the payments count the dates, so those that were left out are written down among them
                val counted = LoanStanding.of(item, null, decimalsOf(loan.currency)).nextIndex
                (counted until (nextIndex ?: rule.nextIndex)).forEach { leaveOut(LoanPlanner.dueDay(loan.firstDueDay, it), loanId, now) }
                recurringRepository.delete(rule.id)
            }
            if (loan.recurringId != null) loans.update(loan.copy(recurringId = null))
            return
        }
        // One whose wallet was deleted goes on counting the dates until the user has chosen another
        if (rule == null && walletRepository.getWalletById(loan.walletId) == null) return
        val decimals = decimalsOf(loan.currency)
        val index = nextIndex ?: rule?.nextIndex ?: LoanStanding.of(item, null, decimals).nextIndex
        val standing = LoanStanding(item, index, decimals)
        val next = RecurringTransaction(
            id = rule?.id ?: UUID.randomUUID().toString(),
            amount = standing.next?.total ?: rule?.amount ?: loan.payment,
            type = TransactionType.EXPENSE,
            description = loan.name,
            categoryId = SystemCategories.LOAN_REPAID,
            fromWalletId = loan.walletId,
            toWalletId = null,
            frequency = RecurrenceFrequency.MONTHLY,
            startDate = momentOf(loan.firstDueDay),
            nextIndex = index,
            createdAt = rule?.createdAt ?: now,
            updatedAt = now,
            endDate = when {
                // The day before the date that would have come next
                standing.isPaidOff -> momentOf(LoanPlanner.dueDay(loan.firstDueDay, index) - 1)
                else -> standing.plan?.lastDay?.let { momentOf(it) }
            }?.toNearestDate(),
            asksFirst = true
        )
        if (rule == null) {
            recurringRepository.insert(next)
            loans.update(loan.copy(recurringId = next.id))
        } else {
            recurringRepository.update(next)
        }
    }

    private suspend fun find(loanId: String): LoanWithPayments =
        loans.getById(loanId) ?: throw DomainException(DomainError.DEBT_NOT_FOUND, "This loan no longer exists")

    private suspend fun ruleOf(loan: Loan): RecurringTransaction? = loan.recurringId?.let { recurringRepository.getById(it) }

    private suspend fun decimalsOf(currency: String): Int = currencyRepository.getCurrencyByCode(currency)?.decimals ?: CurrencyDecimals.of(currency)

    /** Noon, so that it is the same day after a small journey as well. */
    private fun momentOf(day: Long): Long = LocalDays.start(day) + LocalDays.DAY_MILLIS / 2

    private fun momentOf(day: Long, now: Long): Long = if (day == LocalDays.number(now)) now else momentOf(day)
}
